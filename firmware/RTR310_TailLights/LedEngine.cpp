#include "LedEngine.h"
#include "BleManager.h"
#include "StorageManager.h"
#include <math.h>
#include <string.h>

LedEngine Leds;

static inline CRGB fromRgb32(uint32_t c) {
    return CRGB((c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF);
}

void LedEngine::begin(FullConfig* cfg) {
    _cfg = cfg;
    FastLED.addLeds<WS2812B, PIN_LED_LH, GRB>(_rawLH, LEDS_PER_SIDE);
    FastLED.addLeds<WS2812B, PIN_LED_RH, GRB>(_rawRH, LEDS_PER_SIDE);
    bool bootTestMode = Storage.loadTestMode();
    Signals.setTestPixelMode(bootTestMode);
    if (bootTestMode) {
        FastLED.addLeds<WS2812B, PIN_STATUS_LED, GRB>(&_testPixel, 1);
        _testLedAdded = true;
    } else {
        pinMode(PIN_STATUS_LED, OUTPUT);
        digitalWrite(PIN_STATUS_LED, LOW);
    }
    FastLED.setCorrection(TypicalLEDStrip);
    _lastPowerMa = cfg->lighting.maxCurrentMa > 200 ? cfg->lighting.maxCurrentMa : 1800;
    FastLED.setMaxPowerInVoltsAndMilliamps(5, _lastPowerMa);
    FastLED.setBrightness(cfg->lighting.brightness);
    _welcomeStartMs = millis();

    if (!_taskHandle) {
        xTaskCreatePinnedToCore(taskEntry, "TaskLedEngine", 6144, this, 3, &_taskHandle, 1);
    }
}

void LedEngine::notifyConfigChanged() {
    if (!_cfg) return;
    portENTER_CRITICAL(&_cfgMux);
    uint16_t ma = _cfg->lighting.maxCurrentMa > 200 ? _cfg->lighting.maxCurrentMa : 1800;
    if (ma != _lastPowerMa) {
        _lastPowerMa = ma;
        FastLED.setMaxPowerInVoltsAndMilliamps(5, _lastPowerMa);
    }
    portEXIT_CRITICAL(&_cfgMux);
}

void LedEngine::triggerWelcome() {
    _welcomeStartMs = millis();
}

void LedEngine::triggerConnectionCue(ConnectionCueType type) {
    portENTER_CRITICAL(&_cfgMux);
    _connCueType    = type;
    _connCueStartMs = millis();
    _connCueActive  = true;
    portEXIT_CRITICAL(&_cfgMux);
}

void LedEngine::taskEntry(void* arg) {
    static_cast<LedEngine*>(arg)->loopTask();
}

void LedEngine::loopTask() {
    TickType_t lastWake = xTaskGetTickCount();
    const TickType_t frameTicks = pdMS_TO_TICKS(16); // ~60 FPS

    for (;;) {
        uint32_t now = millis();
        Signals.tick(now);

        FullConfig cfgSnap;
        portENTER_CRITICAL(&_cfgMux);
        cfgSnap = *_cfg;
        portEXIT_CRITICAL(&_cfgMux);

        EffectiveSignals sig = Signals.getEffectiveSignals(now);

        // Detect Bike Link connections (RTR 310 Cluster BLE or CAN bus lock) -> flash green cue on LED strips!
        if (sig.clusterConnected && !_prevClusterConn) {
            triggerConnectionCue(CONN_CUE_BIKE_LINK);
        }
        _prevClusterConn = sig.clusterConnected;

        if (!sig.canActive) {
            if (_prevCanActive) _lastCanDownMs = now;
            _prevCanActive = false;
        } else {
            if (!_prevCanActive && (_lastCanDownMs == 0 || (now - _lastCanDownMs) > 5000U)) {
                triggerConnectionCue(CONN_CUE_BIKE_LINK);
            }
            _prevCanActive = true;
        }

        // Edge-detect brake onset for F1 strobe & slam animations
        if (sig.brake && !_prevBrake) {
            _brakeStartMs = now;
        }
        _prevBrake = sig.brake;

        fill_solid(_workLH, LEDS_PER_SIDE, CRGB::Black);
        fill_solid(_workRH, LEDS_PER_SIDE, CRGB::Black);

        bool anySafetySignal = sig.brake || sig.leftTurn || sig.rightTurn || sig.hazard;
        uint32_t welcomeElapsed = now - _welcomeStartMs;

        bool cueActive = false;
        ConnectionCueType cueType = CONN_CUE_APP_LINK;
        uint32_t cueStart = 0;
        portENTER_CRITICAL(&_cfgMux);
        cueActive = _connCueActive;
        cueType   = _connCueType;
        cueStart  = _connCueStartMs;
        portEXIT_CRITICAL(&_cfgMux);

        uint32_t cueElapsed = now - cueStart;
        uint32_t cueDur = (cueType == CONN_CUE_DISCONNECTED) ? 440U : 1050U;
        if (cueActive && cueElapsed >= cueDur) {
            portENTER_CRITICAL(&_cfgMux);
            _connCueActive = false;
            portEXIT_CRITICAL(&_cfgMux);
            cueActive = false;
        }

        if (!anySafetySignal && cueActive) {
            renderConnectionCue(cueElapsed, cueType);
        } else if (!anySafetySignal && cfgSnap.lighting.powerOn && cfgSnap.events.welcomeStyle != WELCOME_OFF && welcomeElapsed < 1600) {
            renderWelcome(welcomeElapsed);
        } else if (cfgSnap.lighting.powerOn || anySafetySignal) {
            if (cfgSnap.lighting.powerOn) {
                renderSegments(now);
            }
            if (sig.rideSafeLocked && !anySafetySignal) {
                applyRideSafe(cfgSnap.events.rideSafeMode);
            }
        }

        // Automotive Safety Priority Layer
        if (sig.hazard) {
            if (sig.brake && cfgSnap.events.brakeTurnSplit == 0) {
                applyBrakeOverlay(now, true, true);
            }
            applyHazardOverlay(now);
        } else {
            if (sig.brake) {
                bool brakeLH = !(sig.leftTurn && cfgSnap.events.brakeTurnSplit);
                bool brakeRH = !(sig.rightTurn && cfgSnap.events.brakeTurnSplit);
                applyBrakeOverlay(now, brakeLH, brakeRH);
            }
            if (sig.leftTurn || sig.rightTurn) {
                applyTurnOverlay(now, sig.leftTurn, sig.rightTurn);
            }
        }

        // Brightness: force full requested safety brightness when braking/turning or connection cue
        uint8_t outBrightness = cfgSnap.lighting.brightness;
        if (cueActive && !anySafetySignal && outBrightness < 190) {
            outBrightness = 190;
        }
        if (sig.brake) {
            outBrightness = max(outBrightness, cfgSnap.events.brakeBrightness);
        }
        if (sig.leftTurn || sig.rightTurn || sig.hazard) {
            outBrightness = max(outBrightness, cfgSnap.events.turnBrightness);
        }
        if (!cfgSnap.lighting.powerOn && anySafetySignal) {
            outBrightness = max(cfgSnap.events.brakeBrightness, cfgSnap.events.turnBrightness);
        }

        bool testMode = Signals.isTestPixelMode();
        if (testMode && !_testLedAdded) {
            FastLED.addLeds<WS2812B, PIN_STATUS_LED, GRB>(&_testPixel, 1);
            _testLedAdded = true;
        }
        if (testMode) {
            _testPixel = computeTestModeColor(
                now,
                sig,
                BleMgr.isAppConnected(),
                BleMgr.isOtaActive(),
                Signals.getClusterDiagStage(),
                cueActive,
                cueType
            );
            if (!cfgSnap.lighting.powerOn && !anySafetySignal && outBrightness < 180) {
                outBrightness = 180;
            }
        } else if (_testLedAdded) {
            _testPixel = CRGB::Black;
        }

        FastLED.setBrightness(outBrightness);
        commitHardware();
        FastLED.show();
        if (!testMode && !_testLedAdded) {
            updateStatusLed(now, BleMgr.isAppConnected(), sig.clusterConnected, BleMgr.isOtaActive());
        }

        vTaskDelayUntil(&lastWake, frameTicks);
    }
}

void LedEngine::commitHardware() {
    bool flipLH = _cfg->lighting.flipLH != 0;
    bool flipRH = _cfg->lighting.flipRH != 0;
    for (uint8_t i = 0; i < LEDS_PER_SIDE; ++i) {
        uint8_t idxL = flipLH ? (LEDS_PER_SIDE - 1 - i) : i;
        uint8_t idxR = flipRH ? (LEDS_PER_SIDE - 1 - i) : i;
        _rawLH[i] = _workLH[idxL];
        _rawRH[i] = _workRH[idxR];
    }
}

CRGBPalette16 LedEngine::buildPalette(const SegmentConfig& seg) const {
    CRGB c1 = fromRgb32(seg.color1);
    CRGB c2 = fromRgb32(seg.color2);
    CRGB c3 = fromRgb32(seg.color3);

    switch (seg.paletteId) {
        case PAL_RAINBOW:     return RainbowColors_p;
        case PAL_PARTY:       return PartyColors_p;
        case PAL_OCEAN:       return OceanColors_p;
        case PAL_LAVA:        return LavaColors_p;
        case PAL_FOREST:      return ForestColors_p;
        case PAL_HEAT:        return HeatColors_p;
        case PAL_CYBERPUNK:   return CRGBPalette16(CRGB(0xFF007F), CRGB(0x7928CA), CRGB(0x00E5FF), CRGB(0x140028));
        case PAL_SUNSET:      return CRGBPalette16(CRGB(0xFF2A00), CRGB(0xFF8C00), CRGB(0xFF0080), CRGB(0x4B0082));
        case PAL_RTR_RACING:  return CRGBPalette16(CRGB(0xFF0000), CRGB(0xFF4500), CRGB(0xFFFFFF), CRGB(0x280000));
        case PAL_EMERALD:     return CRGBPalette16(CRGB(0x00FF87), CRGB(0x00B894), CRGB(0x00CEC9), CRGB(0x002B24));
        case PAL_NEON_VIOLET: return CRGBPalette16(CRGB(0x9D00FF), CRGB(0xFF00E5), CRGB(0x4B0082), CRGB(0x160029));
        case PAL_AMBER_GOLD:  return CRGBPalette16(CRGB(0xFF5500), CRGB(0xFF9900), CRGB(0xFFD000), CRGB(0x331100));
        case PAL_ICE_BLUE:    return CRGBPalette16(CRGB(0xE0FFFF), CRGB(0x00D4FF), CRGB(0x0055FF), CRGB(0x001133));
        case PAL_AURORA:      return CRGBPalette16(CRGB(0x00FF9D), CRGB(0x00B8FF), CRGB(0x8F00FF), CRGB(0x003322));
        case PAL_SAKURA:      return CRGBPalette16(CRGB(0xFFB7C5), CRGB(0xFF5E99), CRGB(0xFFFFFF), CRGB(0x4A0E2E));
        case PAL_CUSTOM:
        default:              return CRGBPalette16(c1, c2, c3, c1);
    }
}

void LedEngine::renderWelcome(uint32_t elapsedMs) {
    uint8_t style = _cfg->events.welcomeStyle;
    if (style == WELCOME_KNIGHT || style == WELCOME_RTR_WAKEUP) {
        // Sweep bottom->top->bottom in RTR Red + Cyan/White core
        float p = elapsedMs / 1600.0f;
        float pos = (p < 0.5f) ? (p * 2.0f) : ((1.0f - p) * 2.0f);
        int center = (int)(pos * (LEDS_PER_SIDE - 1));
        CRGB accent = (style == WELCOME_RTR_WAKEUP) ? CRGB(255, 20, 10) : CRGB(0, 229, 255);
        for (int i = 0; i < LEDS_PER_SIDE; ++i) {
            int d = abs(i - center);
            if (d == 0) {
                _workLH[i] = _workRH[i] = CRGB::White;
            } else if (d <= 3) {
                CRGB col = accent;
                col.nscale8(255 - d * 70);
                _workLH[i] = _workRH[i] = col;
            }
        }
    } else if (style == WELCOME_RAINBOW) {
        uint8_t hue = (uint8_t)((elapsedMs * 255) / 1600);
        uint8_t fade = elapsedMs > 1200 ? (uint8_t)(255 - ((elapsedMs - 1200) * 255) / 400) : 255;
        for (int i = 0; i < LEDS_PER_SIDE; ++i) {
            CRGB c = CHSV(hue + i * 14, 255, fade);
            _workLH[i] = _workRH[i] = c;
        }
    }
}

void LedEngine::renderSegments(uint32_t nowMs) {
    uint8_t count = _cfg->lighting.segmentCount;
    if (count == 0) count = 1;
    if (count > MAX_SEGMENTS) count = MAX_SEGMENTS;

    for (uint8_t i = 0; i < count; ++i) {
        const SegmentConfig& seg = _cfg->lighting.segments[i];
        if (!seg.enabled) continue;
        if (seg.stripTarget == STRIP_BOTH_MIRROR || seg.stripTarget == STRIP_LH_ONLY) {
            renderSegmentOnBuffer(seg, _workLH, nowMs, i);
        }
        if (seg.stripTarget == STRIP_BOTH_MIRROR || seg.stripTarget == STRIP_RH_ONLY) {
            renderSegmentOnBuffer(seg, _workRH, nowMs, i);
        }
    }
}

void LedEngine::renderSegmentOnBuffer(const SegmentConfig& seg, CRGB* buf, uint32_t nowMs, uint8_t segIdx) {
    uint8_t start = seg.start >= LEDS_PER_SIDE ? 0 : seg.start;
    uint8_t stop  = seg.stop > LEDS_PER_SIDE ? LEDS_PER_SIDE : seg.stop;
    if (stop <= start) return;

    uint8_t len = stop - start;
    CRGBPalette16 pal = buildPalette(seg);
    CRGB c1 = fromRgb32(seg.color1);
    CRGB c2 = fromRgb32(seg.color2);
    uint16_t spd = max<uint16_t>(8, seg.speed);
    uint32_t t = (nowMs * spd) >> 7; // speed-scaled time
    uint8_t* heat = (buf == _workLH) ? _heatLH[segIdx] : _heatRH[segIdx];

    // Map logical index k (0..len-1) according to direction
    auto mapIdx = [&](uint8_t k) -> uint8_t {
        if (seg.direction == 1) return start + (len - 1 - k);
        return start + k;
    };

    auto setPix = [&](uint8_t k, CRGB col) {
        col.nscale8(seg.brightness);
        if (seg.direction == 2) {
            uint8_t half = (len + 1) / 2;
            uint8_t m = k % half;
            buf[start + m] = col;
            buf[start + len - 1 - m] = col;
        } else {
            buf[mapIdx(k)] = col;
        }
    };

    switch (seg.effectId) {
        case FX_SOLID: {
            for (uint8_t k = 0; k < len; ++k) setPix(k, c1);
            break;
        }
        case FX_BREATHE: {
            uint8_t b = beatsin8(max<uint8_t>(6, seg.speed >> 3), 25, 255);
            CRGB col = ColorFromPalette(pal, (t >> 3) & 0xFF, b);
            if (seg.paletteId == PAL_CUSTOM) { col = c1; col.nscale8(b); }
            for (uint8_t k = 0; k < len; ++k) setPix(k, col);
            break;
        }
        case FX_COLOR_WIPE: {
            uint16_t step = (t >> 3) % (len * 2);
            for (uint8_t k = 0; k < len; ++k) {
                CRGB col = (step < len) ? (k <= step ? c1 : c2) : (k <= (step - len) ? c2 : c1);
                setPix(k, col);
            }
            break;
        }
        case FX_DUAL_WIPE: {
            uint8_t pos = (t >> 3) % len;
            for (uint8_t k = 0; k < len; ++k) {
                CRGB col = (k <= pos) ? c1 : CRGB::Black;
                if (len - 1 - k <= pos) col += c2;
                setPix(k, col);
            }
            break;
        }
        case FX_CHASE:
        case FX_CHASE_RAINBOW: {
            uint8_t width = max<uint8_t>(1, 1 + (seg.intensity >> 6));
            uint8_t head = (t >> 3) % len;
            for (uint8_t k = 0; k < len; ++k) {
                uint8_t dist = (head + len - k) % len;
                if (dist < width) {
                    CRGB col = (seg.effectId == FX_CHASE_RAINBOW)
                        ? CHSV((uint8_t)((t >> 2) + k * 15), 255, 255)
                        : ColorFromPalette(pal, k * (255 / len));
                    setPix(k, col);
                } else {
                    CRGB bg = c2;
                    bg.nscale8(35);
                    setPix(k, bg);
                }
            }
            break;
        }
        case FX_THEATER_CHASE: {
            uint8_t phase = (t >> 4) % 3;
            for (uint8_t k = 0; k < len; ++k) {
                CRGB col = ((k % 3) == phase) ? ColorFromPalette(pal, (k * 16 + (t >> 2)) & 0xFF) : CRGB::Black;
                setPix(k, col);
            }
            break;
        }
        case FX_RAINBOW: {
            uint8_t hue = (t >> 2) & 0xFF;
            for (uint8_t k = 0; k < len; ++k) setPix(k, CHSV(hue, 255, 255));
            break;
        }
        case FX_RAINBOW_CYCLE: {
            uint8_t spread = max<uint8_t>(4, seg.intensity >> 3);
            for (uint8_t k = 0; k < len; ++k) {
                setPix(k, CHSV((uint8_t)((t >> 2) + k * spread), 255, 255));
            }
            break;
        }
        case FX_SCANNER:
        case FX_DUAL_SCANNER: {
            uint8_t pos1 = beatsin8(max<uint8_t>(10, seg.speed >> 2), 0, len - 1);
            uint8_t pos2 = len - 1 - pos1;
            for (uint8_t k = 0; k < len; ++k) {
                uint8_t d1 = abs((int)k - (int)pos1);
                uint8_t b = d1 < 4 ? (255 - d1 * 64) : 0;
                if (seg.effectId == FX_DUAL_SCANNER) {
                    uint8_t d2 = abs((int)k - (int)pos2);
                    if (d2 < 4) b = max<uint8_t>(b, 255 - d2 * 64);
                }
                CRGB col = (seg.paletteId == PAL_CUSTOM) ? c1 : ColorFromPalette(pal, k * 14);
                col.nscale8(b);
                setPix(k, col);
            }
            break;
        }
        case FX_METEOR:
        case FX_METEOR_SMOOTH: {
            uint8_t tail = max<uint8_t>(3, 3 + (seg.intensity >> 5));
            uint8_t head = (t >> 3) % (len + tail);
            for (uint8_t k = 0; k < len; ++k) {
                int16_t d = (int16_t)head - (int16_t)k;
                if (d >= 0 && d < tail) {
                    uint8_t v = 255 - (uint8_t)((d * 255) / tail);
                    CRGB col = ColorFromPalette(pal, (k * 12 + (t >> 2)) & 0xFF, v);
                    setPix(k, col);
                } else {
                    setPix(k, CRGB::Black);
                }
            }
            break;
        }
        case FX_FIRE_2012:
        case FX_FIRE_FLICKER: {
            uint8_t cooling = 55 + ((255 - seg.intensity) >> 3);
            uint8_t sparking = 90 + (seg.intensity >> 2);
            for (uint8_t k = 0; k < len; ++k) {
                heat[k] = qsub8(heat[k], random8(0, ((cooling * 10) / len) + 2));
            }
            for (int k = len - 1; k >= 2; --k) {
                heat[k] = (heat[k - 1] + heat[k - 2] + heat[k - 2]) / 3;
            }
            if (random8() < sparking) {
                uint8_t y = random8(min<uint8_t>(3, len));
                heat[y] = qadd8(heat[y], random8(160, 255));
            }
            for (uint8_t k = 0; k < len; ++k) {
                CRGB col = (seg.effectId == FX_FIRE_2012)
                    ? HeatColor(heat[k])
                    : ColorFromPalette(pal, scale8(heat[k], 240));
                setPix(k, col);
            }
            break;
        }
        case FX_TWINKLE:
        case FX_TWINKLE_FOX:
        case FX_SPARKLE:
        case FX_GLITTER: {
            uint8_t prob = 20 + (seg.intensity >> 2);
            for (uint8_t k = 0; k < len; ++k) {
                if (seg.effectId == FX_TWINKLE_FOX) {
                    uint8_t w = sin8((t >> 2) + k * 47);
                    CRGB col = ColorFromPalette(pal, k * 23 + (t >> 4), w > 140 ? (w - 140) * 2 : 0);
                    setPix(k, col);
                } else {
                    CRGB prev = buf[mapIdx(k)];
                    prev.fadeToBlackBy(35);
                    if (random8() < prob) {
                        prev = (seg.effectId == FX_SPARKLE || seg.effectId == FX_GLITTER)
                            ? CRGB::White
                            : ColorFromPalette(pal, random8());
                    }
                    if (seg.effectId == FX_GLITTER && prev.getLuma() < 20) {
                        prev = c1;
                        prev.nscale8(80);
                    }
                    setPix(k, prev);
                }
            }
            break;
        }
        case FX_DISSOLVE: {
            for (uint8_t k = 0; k < len; ++k) {
                CRGB col = (random8() < seg.intensity) ? ColorFromPalette(pal, random8()) : CRGB::Black;
                setPix(k, col);
            }
            break;
        }
        case FX_STROBE: {
            bool on = ((t >> 3) % 4) == 0;
            CRGB col = on ? c1 : CRGB::Black;
            for (uint8_t k = 0; k < len; ++k) setPix(k, col);
            break;
        }
        case FX_POLICE_BEACON: {
            uint8_t phase = (t >> 4) % 4;
            bool leftSide = (buf == _workLH);
            CRGB col = CRGB::Black;
            if ((phase < 2 && leftSide) || (phase >= 2 && !leftSide)) {
                col = (phase % 2 == 0) ? (leftSide ? CRGB::Red : CRGB::Blue) : CRGB::Black;
            }
            for (uint8_t k = 0; k < len; ++k) setPix(k, col);
            break;
        }
        case FX_PLASMA: {
            uint8_t scale = max<uint8_t>(6, seg.intensity >> 3);
            for (uint8_t k = 0; k < len; ++k) {
                uint8_t idx = sin8((k * scale) + (t >> 2)) + cos8((k * (scale / 2 + 4)) - (t >> 3));
                setPix(k, ColorFromPalette(pal, idx, 255, LINEARBLEND));
            }
            break;
        }
        case FX_PALETTE_FLOW: {
            uint8_t step = max<uint8_t>(6, seg.intensity >> 4);
            for (uint8_t k = 0; k < len; ++k) {
                uint8_t idx = (uint8_t)(k * step - (t >> 2));
                setPix(k, ColorFromPalette(pal, idx, 255, LINEARBLEND));
            }
            break;
        }
        case FX_GRADIENT_WAVE: {
            for (uint8_t k = 0; k < len; ++k) {
                uint8_t w = sin8((k * 24) - (t >> 2));
                CRGB crest = blend(c2, c1, w);
                crest.nscale8(90 + scale8(w, 165));
                setPix(k, crest);
            }
            break;
        }
        case FX_AURORA: {
            for (uint8_t k = 0; k < len; ++k) {
                uint8_t c = sin8((k * 19) + (t >> 3));
                uint8_t r = sin8((k * 11) - (t >> 2));
                CRGB col = blend(CRGB(0x00FF9D), CRGB(0x8F00FF), r);
                col = blend(col, CRGB(0x00D4FF), c);
                col.nscale8(90 + scale8(c, 165));
                setPix(k, col);
            }
            break;
        }
        case FX_PACIFICA: {
            for (uint8_t k = 0; k < len; ++k) {
                uint8_t swell = (sin8((k * 16) - (t >> 2)) >> 1) + (sin8((k * 27) + (t >> 3)) >> 1);
                CRGB col = (swell > 200)
                    ? blend(CRGB(0x00B4D8), CRGB(0xE0FFFF), (swell - 200) * 4)
                    : blend(CRGB(0x001438), CRGB(0x0077B6), swell);
                setPix(k, col);
            }
            break;
        }
        case FX_CYBER_SWEEP: {
            uint8_t head = beatsin8(max<uint8_t>(14, seg.speed >> 2), 0, len - 1);
            for (uint8_t k = 0; k < len; ++k) {
                uint8_t d = abs((int)k - (int)head);
                if (d == 0) {
                    setPix(k, CRGB::White);
                } else if (d <= 3) {
                    CRGB c = ColorFromPalette(pal, (k * 16 + (t >> 3)) & 0xFF, 255 - d * 70);
                    setPix(k, c);
                } else {
                    CRGB bg = c1;
                    bg.nscale8(22);
                    setPix(k, bg);
                }
            }
            break;
        }
        case FX_SINE_WAVE: {
            for (uint8_t k = 0; k < len; ++k) {
                uint8_t v = sin8((k * 20) + (t >> 2));
                CRGB col = ColorFromPalette(pal, (k * 15) + (t >> 4), v);
                setPix(k, col);
            }
            break;
        }
        case FX_RIPPLE: {
            uint8_t center = len / 2;
            uint8_t radius = (t >> 3) % (center + 4);
            for (uint8_t k = 0; k < len; ++k) {
                uint8_t d = abs((int)k - (int)center);
                uint8_t b = (d == radius) ? 255 : (abs((int)d - (int)radius) == 1 ? 110 : 0);
                CRGB col = ColorFromPalette(pal, radius * 24);
                col.nscale8(b);
                setPix(k, col);
            }
            break;
        }
        case FX_COMET: {
            uint8_t head = (t >> 3) % len;
            for (uint8_t k = 0; k < len; ++k) {
                uint8_t dist = (head + len - k) % len;
                uint8_t v = (dist < 6) ? (255 - dist * 42) : 0;
                CRGB col = ColorFromPalette(pal, (t >> 3) & 0xFF, v);
                setPix(k, col);
            }
            break;
        }
        case FX_BOUNCING_BALLS: {
            uint8_t p1 = beatsin8(max<uint8_t>(12, seg.speed >> 2), 0, len - 1);
            uint8_t p2 = beatsin8(max<uint8_t>(16, (seg.speed >> 2) + 8), 0, len - 1);
            for (uint8_t k = 0; k < len; ++k) {
                CRGB col = CRGB::Black;
                if (k == p1) col += c1;
                if (k == p2) col += c2;
                setPix(k, col);
            }
            break;
        }
        case FX_CANDLE: {
            uint8_t flick = 140 + random8(115);
            CRGB col = CRGB(255, 110, 15);
            col.nscale8(flick);
            for (uint8_t k = 0; k < len; ++k) setPix(k, col);
            break;
        }
        case FX_CANDY_CANE: {
            uint8_t shift = (t >> 4) % 4;
            for (uint8_t k = 0; k < len; ++k) {
                CRGB col = (((k + shift) % 4) < 2) ? c1 : c2;
                setPix(k, col);
            }
            break;
        }
        case FX_LOADING: {
            uint8_t prog = (t >> 3) % (len + 1);
            for (uint8_t k = 0; k < len; ++k) {
                setPix(k, (k < prog) ? ColorFromPalette(pal, k * (255 / len)) : CRGB::Black);
            }
            break;
        }
        case FX_HEARTBEAT: {
            uint8_t phase = (t >> 3) % 24;
            uint8_t b = (phase < 3 || (phase >= 5 && phase < 8)) ? 255 : 25;
            CRGB col = c1;
            col.nscale8(b);
            for (uint8_t k = 0; k < len; ++k) setPix(k, col);
            break;
        }
        default: {
            for (uint8_t k = 0; k < len; ++k) setPix(k, ColorFromPalette(pal, k * 14 + (t >> 3)));
            break;
        }
    }
}

void LedEngine::applyRideSafe(uint8_t mode) {
    CRGB runningRed = (mode == 0) ? CRGB(95, 0, 0) : CRGB::Black;
    fill_solid(_workLH, LEDS_PER_SIDE, runningRed);
    fill_solid(_workRH, LEDS_PER_SIDE, runningRed);
}

void LedEngine::applyBrakeOverlay(uint32_t nowMs, bool applyLH, bool applyRH) {
    CRGB col = fromRgb32(_cfg->events.brakeColor);
    uint8_t style = _cfg->events.brakeStyle;
    uint32_t dt = nowMs - _brakeStartMs;

    if (style == BRAKE_F1_STROBE && dt < 360) {
        // 4 rapid bright strobes (~45ms on/off) before solid
        bool on = ((dt / 45) % 2) == 0;
        if (!on) col = CRGB(25, 0, 0);
    } else if (style == BRAKE_PULSE) {
        uint8_t b = beatsin8(75, 130, 255);
        col.nscale8(b);
    } else if (style == BRAKE_CENTER_SLAM && dt < 260) {
        int half = LEDS_PER_SIDE / 2;
        int span = (int)((dt * (half + 1)) / 260);
        for (int i = 0; i < LEDS_PER_SIDE; ++i) {
            CRGB c = (abs(i - half) <= span) ? col : CRGB(25, 0, 0);
            if (applyLH) _workLH[i] = c;
            if (applyRH) _workRH[i] = c;
        }
        return;
    }

    if (applyLH) fill_solid(_workLH, LEDS_PER_SIDE, col);
    if (applyRH) fill_solid(_workRH, LEDS_PER_SIDE, col);
}

void LedEngine::applyTurnOverlay(uint32_t nowMs, bool leftActive, bool rightActive) {
    CRGB amber = fromRgb32(_cfg->events.turnColor);
    uint8_t style = _cfg->events.turnStyle;
    uint16_t periodMs = map(_cfg->events.turnSpeed, 0, 255, 920, 340);
    uint32_t phaseMs = nowMs % periodMs;
    float p = (float)phaseMs / (float)periodMs;

    auto renderSide = [&](CRGB* strip) {
        fill_solid(strip, LEDS_PER_SIDE, CRGB::Black);
        if (style == TURN_SOLID) {
            if (p < 0.52f) fill_solid(strip, LEDS_PER_SIDE, amber);
        } else if (style == TURN_DUAL_CHASE) {
            // Two distinct 4-LED amber bullets separated by dark gaps racing continuously
            float head = p * (LEDS_PER_SIDE + 4);
            for (int i = 0; i < LEDS_PER_SIDE; ++i) {
                float d1 = fmodf(head - i + (LEDS_PER_SIDE + 4), (float)(LEDS_PER_SIDE + 4));
                float d2 = fmodf(head - i + (LEDS_PER_SIDE + 4) * 1.5f, (float)(LEDS_PER_SIDE + 4));
                float d = min(d1, d2);
                if (d >= 0.0f && d < 3.6f) {
                    CRGB c = amber;
                    c.nscale8((uint8_t)(255.0f * (1.0f - d / 3.6f)));
                    strip[i] = c;
                }
            }
        } else if (style == TURN_WIPE) {
            // 3-Bar Staged Wipe (Mustang/Porsche 3-block sequential: 0..5 -> 6..11 -> 12..16)
            if (p < 0.78f) {
                int barsLit = (p < 0.18f) ? 1 : (p < 0.36f ? 2 : 3);
                int maxIdx = (barsLit == 1) ? 5 : (barsLit == 2 ? 11 : 16);
                for (int i = 0; i <= maxIdx; ++i) {
                    if (i == 5 || i == 11) {
                        strip[i] = CRGB(amber.r / 4, amber.g / 4, 0); // subtle block gap
                    } else {
                        strip[i] = amber;
                    }
                }
            }
        } else {
            // TURN_SEQUENTIAL: smooth 0->16 curtain fill, then tail-first 0->16 sweep-off!
            if (p < 0.48f) {
                int head = (int)((p / 0.48f) * LEDS_PER_SIDE);
                for (int i = 0; i <= min(head, LEDS_PER_SIDE - 1); ++i) {
                    strip[i] = (i == head) ? CRGB(255, 190, 60) : amber;
                }
            } else if (p < 0.82f) {
                int tail = (int)(((p - 0.48f) / 0.34f) * LEDS_PER_SIDE);
                for (int i = tail; i < LEDS_PER_SIDE; ++i) {
                    strip[i] = amber;
                }
            }
        }
    };

    if (leftActive)  renderSide(_workLH);
    if (rightActive) renderSide(_workRH);
}

void LedEngine::applyHazardOverlay(uint32_t nowMs) {
    CRGB amber = fromRgb32(_cfg->events.turnColor);
    uint8_t style = _cfg->events.hazardStyle;
    uint16_t periodMs = map(_cfg->events.turnSpeed, 0, 255, 900, 320);
    uint32_t phaseMs = nowMs % periodMs;

    if (style == HAZARD_FLASH) {
        CRGB col = (phaseMs < (periodMs / 2)) ? amber : CRGB::Black;
        fill_solid(_workLH, LEDS_PER_SIDE, col);
        fill_solid(_workRH, LEDS_PER_SIDE, col);
    } else if (style == HAZARD_CENTER_OUT) {
        fill_solid(_workLH, LEDS_PER_SIDE, CRGB::Black);
        fill_solid(_workRH, LEDS_PER_SIDE, CRGB::Black);
        int half = LEDS_PER_SIDE / 2;
        int span = (int)((phaseMs * (half + 3)) / periodMs);
        if (phaseMs < periodMs * 4 / 5) {
            for (int i = 0; i < LEDS_PER_SIDE; ++i) {
                if (abs(i - half) <= span) {
                    _workLH[i] = _workRH[i] = amber;
                }
            }
        }
    } else {
        applyTurnOverlay(nowMs, true, true);
    }
}

void LedEngine::renderConnectionCue(uint32_t elapsedMs, ConnectionCueType type) {
    if (type == CONN_CUE_DISCONNECTED) {
        // Crisp downward amber-red wipe on disconnect (440 ms)
        float p = elapsedMs / 440.0f;
        int cutoff = (int)(p * LEDS_PER_SIDE);
        uint8_t fade = (uint8_t)(255.0f * (1.0f - p * 0.7f));
        CRGB col = CRGB(255, 85, 0);
        col.nscale8(fade);
        for (int i = cutoff; i < LEDS_PER_SIDE; ++i) {
            _workLH[i] = _workRH[i] = col;
        }
        return;
    }

    // Distinct full-strip signal on 17L + 17R WS2812B strips (1050 ms total):
    // App link = Cyan (#00E5FF); Bike Cluster/CAN link = Emerald Green (#00FF66)
    // Pure emerald green (0,255,0) for bike cluster/CAN link vs crisp Ice Cyan (0,210,255) for phone app link
    CRGB col = (type == CONN_CUE_BIKE_LINK) ? CRGB(0, 255, 0) : CRGB(0, 210, 255);

    if (elapsedMs < 110U) {
        // Clean blackout separator so the flash pops even if Rainbow/FX was already running
        return;
    } else if (elapsedMs < 240U || (elapsedMs >= 340U && elapsedMs < 470U)) {
        // Double confirmation flash across all 17L + 17R LEDs
        fill_solid(_workLH, LEDS_PER_SIDE, col);
        fill_solid(_workRH, LEDS_PER_SIDE, col);
    } else if (elapsedMs >= 470U && elapsedMs < 860U) {
        // Upward lock sweep (LED 16 -> LED 0) with crisp white leading pixel
        float p = (elapsedMs - 470U) / 390.0f;
        int headRev = (int)(p * (LEDS_PER_SIDE - 1));
        for (int i = 0; i < LEDS_PER_SIDE; ++i) {
            int rev = LEDS_PER_SIDE - 1 - i;
            if (rev == headRev) {
                _workLH[i] = _workRH[i] = CRGB::White;
            } else if (rev < headRev) {
                _workLH[i] = _workRH[i] = col;
            }
        }
    } else if (elapsedMs >= 860U) {
        // Smooth tail hold fade-out before resuming normal lights/off state
        uint8_t fade = (elapsedMs < 1050U) ? (uint8_t)(255 - ((elapsedMs - 860U) * 255U) / 190U) : 0;
        CRGB c = col;
        c.nscale8(fade);
        fill_solid(_workLH, LEDS_PER_SIDE, c);
        fill_solid(_workRH, LEDS_PER_SIDE, c);
    }
}

CRGB LedEngine::computeTestModeColor(
    uint32_t nowMs,
    const EffectiveSignals& sig,
    bool appConnected,
    bool otaActive,
    uint8_t diagStage,
    bool cueActive,
    ConnectionCueType cueType
) const {
    if (otaActive) {
        return ((nowMs % 160U) < 80U) ? CRGB(0, 140, 255) : CRGB::White;
    }

    // Safety & Bike Signal Priorities on Single GPIO 2 NeoPixel
    if (sig.hazard) {
        return ((nowMs % 360U) < 180U) ? CRGB(255, 110, 0) : CRGB::Black;
    }
    if (sig.brake && (sig.leftTurn || sig.rightTurn)) {
        return ((nowMs % 320U) < 160U) ? CRGB(255, 0, 0) : CRGB(255, 130, 0);
    }
    if (sig.brake) {
        return CRGB(255, 0, 0); // Solid bright Red
    }
    if (sig.leftTurn) {
        return ((nowMs % 660U) < 330U) ? CRGB(255, 130, 0) : CRGB::Black; // Single-beat Amber
    }
    if (sig.rightTurn) {
        uint32_t p = nowMs % 800U;
        bool on = (p < 130U) || (p >= 240U && p < 370U);
        return on ? CRGB(255, 145, 0) : CRGB::Black; // Double-pulse Amber
    }

    bool bikeLinked = sig.clusterConnected || sig.canActive;
    if (bikeLinked && sig.sideStandDown) {
        uint8_t v = beatsin8(34, 45, 220);
        return CRGB(v, (uint8_t)((v * 180U) / 255U), 0); // Breathing yellow-amber
    }
    if (bikeLinked && sig.killSwitch) {
        uint8_t v = beatsin8(40, 35, 220);
        return CRGB((uint8_t)((v * 200U) / 255U), 0, v); // Pulsing magenta
    }

    if (cueActive) {
        if (cueType == CONN_CUE_DISCONNECTED) return CRGB(255, 70, 0);
        return (cueType == CONN_CUE_BIKE_LINK) ? CRGB(0, 255, 0) : CRGB(0, 210, 255);
    }

    if (bikeLinked) {
        return CRGB(0, 210, 0); // Solid Emerald Green = Connected cleanly to TVSRTR310
    }

    if (diagStage == 7) {
        // Bike TFT dash prompting for 6-digit passkey
        return ((nowMs % 400U) < 200U) ? CRGB(255, 160, 0) : CRGB(220, 230, 255);
    }
    if (diagStage == 8) {
        // TVS GATT UUID not found
        uint32_t p = nowMs % 750U;
        return ((p < 120U) || (p >= 220U && p < 340U)) ? CRGB(255, 0, 70) : CRGB(0, 30, 60);
    }
    if (diagStage >= 1 && diagStage <= 5) {
        // Actively connecting / handshaking / keepalive probing TVSRTR310
        return ((nowMs % 380U) < 190U) ? CRGB(0, 210, 255) : CRGB(0, 20, 45);
    }

    if (appConnected) {
        uint32_t p = nowMs % 1400U;
        return (p < 1100U) ? CRGB(0, 145, 210) : CRGB(0, 45, 80); // Calm Cyan = App connected, scanning bike
    }

    // Standalone power-bank test scan pulse: calm Blue breathing
    uint8_t b = beatsin8(24, 18, 190);
    return CRGB(0, (uint8_t)(b / 4U), b);
}

void LedEngine::updateStatusLed(uint32_t nowMs, bool appConnected, bool clusterConnected, bool otaActive) {
    bool ledOn = false;
    if (otaActive) {
        // Fast strobe while BLE OTA firmware transfer is in progress
        ledOn = (nowMs % 140U) < 70U;
    } else if (appConnected) {
        // Solid ON when phone app is connected over BLE
        ledOn = true;
    } else if (clusterConnected) {
        // Double heartbeat when linked to RTR 310 cluster (app not connected)
        uint32_t phase = nowMs % 1000U;
        ledOn = (phase < 90U) || (phase >= 180U && phase < 270U);
    } else {
        // Single slow 1 Hz pulse while idle & BLE advertising
        ledOn = (nowMs % 1000U) < 85U;
    }
    digitalWrite(PIN_STATUS_LED, ledOn ? HIGH : LOW);
}
