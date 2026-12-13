#include "SignalEngine.h"
#include <string.h>

SignalEngine Signals;

void SignalEngine::begin(FullConfig* cfg) {
    _cfg = cfg;
    _sniffQueue = xQueueCreate(96, sizeof(SnifferPacket));
    _usbBleQueue = xQueueCreate(32, sizeof(SnifferPacket));
    memset(_canSniffSlots, 0, sizeof(_canSniffSlots));
    _fpsTimerMs = millis();
}

bool SignalEngine::evalRule(const SignalRule& rule, uint32_t id, const uint8_t* buf, uint8_t len) const {
    if (!rule.enabled || rule.frameId != id || rule.byteIdx >= len) return false;
    uint8_t masked = buf[rule.byteIdx] & rule.mask;
    bool matched = (masked == (rule.matchVal & rule.mask));
    return rule.invert ? !matched : matched;
}

void SignalEngine::pushSnifferPacket(uint8_t busType, uint32_t id, const uint8_t* buf, uint8_t len) {
    if (!_sniffQueue) return;
    SnifferPacket pkt;
    memset(&pkt, 0, sizeof(pkt));
    pkt.busType = busType;
    pkt.frameId = id;
    pkt.dlc = (len > 20) ? 20 : len;
    memcpy(pkt.data, buf, pkt.dlc);
    // Non-blocking enqueue so CAN/BLE tasks never stall
    xQueueSend(_sniffQueue, &pkt, 0);
}

bool SignalEngine::popSnifferPacket(SnifferPacket& outPkt) {
    if (!_sniffQueue) return false;
    return xQueueReceive(_sniffQueue, &outPkt, 0) == pdTRUE;
}

static inline uint8_t tvsChecksum(const uint8_t* f) {
    uint16_t sum = 0;
    for (int i = 0; i <= 17; ++i) sum += f[i];
    return (uint8_t)((255U - (sum & 0xFFU)) & 0xFFU);
}

void SignalEngine::ingestBleFrame(const uint8_t* raw20, size_t len, bool fromPhoneBridge) {
    if (!_cfg || !raw20 || len < 19) return;
    if (raw20[0] != 0x5A && raw20[0] != 0x5B && raw20[0] != 0x9B && raw20[0] != 0x9A) return;
    if (len >= 20 && raw20[19] != 0xFF) return;

    uint8_t plain[20] = {0};
    uint8_t descr[20] = {0};
    size_t cpy = len > 20 ? 20 : len;
    memcpy(plain, raw20, cpy);
    memcpy(descr, raw20, cpy);
    for (size_t i = 2; i < 19 && i < cpy; ++i) {
        descr[i] ^= 0xEA;
    }

    bool plainChkOk = (plain[18] == tvsChecksum(plain));
    bool descrChkOk = (descr[18] == tvsChecksum(descr));

    // Support both XOR-0xEA wire masking (default TVS) and plaintext clusters / bridge frames
    uint8_t frame[20];
    if (plainChkOk && !descrChkOk) {
        memcpy(frame, plain, 20);
    } else if (!descrChkOk && plain[18] == 0x00 && raw20[18] != 0xEA) {
        memcpy(frame, plain, 20);
    } else {
        memcpy(frame, descr, 20);
    }

    uint8_t dataId = frame[1];
    uint32_t now = millis();
    if (_snifferMode == SNIFF_BLE_RAW) {
        pushSnifferPacket(1, dataId, frame, 20);
    }
    if (_usbBleDump && _usbBleQueue) {
        SnifferPacket usbPkt{};
        usbPkt.busType = 1;
        usbPkt.frameId = dataId;
        usbPkt.dlc = 20;
        memcpy(usbPkt.data, frame, 20);
        xQueueSend(_usbBleQueue, &usbPkt, 0);
    }

    const SignalConfig& sc = _cfg->signals;
    portENTER_CRITICAL(&_mux);
    _state.lastBleFrameMs  = now;
    _state.bleStreamActive = true;
    _state.clusterConnected = true;
    _bleRxCounter++;
    if (fromPhoneBridge) {
        _phoneBridgeActive = true;
        _lastBridgeMs      = now;
        _clusterDiagStage  = 9;
    } else {
        _clusterDiagStage  = 6;
        _bikePasskeyNeeded = 0;
    }

    // Only parse vehicle telemetry/switches from 0x5A frames (ignore 0x9B/0x5B control echoes)
    if (frame[0] != 0x5A) {
        portEXIT_CRITICAL(&_mux);
        return;
    }

    if (dataId == 0x10) {
        _state.speedKph    = frame[2];
        _state.throttlePct = frame[10];
        _state.rpm         = ((uint16_t)frame[16] << 8) | frame[17];
    } else if (dataId == 0x11) {
        if (frame[6] > 0) _state.batteryDv = (uint16_t)frame[6] * 10U;
    } else if (dataId == 0x18) {
        if (frame[11] > 0) _state.batteryDv = frame[11];
    }

    // In SRC_AUTO, BLE fills in any signal whose CAN rule isn't active/enabled (e.g., Left/Right/Hazard from TFT BLE while CAN drives 100 Hz Brakes)
    const bool bleOnly = (sc.sourceMode == SRC_BLE_CLUSTER);
    const bool autoMode = (sc.sourceMode == SRC_AUTO);
    if (bleOnly || autoMode) {
        const SignalRule& rFront = sc.rules[SIG_BLE_FRONT_BRAKE];
        const SignalRule& rRear  = sc.rules[SIG_BLE_REAR_BRAKE];
        const SignalRule& rLeft  = sc.rules[SIG_BLE_LEFT_IND];
        const SignalRule& rRight = sc.rules[SIG_BLE_RIGHT_IND];
        const SignalRule& rHaz   = sc.rules[SIG_BLE_HAZARD];
        const SignalRule& rStand = sc.rules[SIG_BLE_SIDE_STAND];
        const SignalRule& rKill  = sc.rules[SIG_BLE_KILL_SW];

        if (!rFront.enabled) {
            _state.frontBrake = false;
        } else if (rFront.frameId == dataId) {
            _state.frontBrake = evalRule(rFront, dataId, frame, 20);
        }
        if (!rRear.enabled) {
            _state.rearBrake = false;
        } else if (rRear.frameId == dataId) {
            _state.rearBrake = evalRule(rRear, dataId, frame, 20);
        }
        if (!rLeft.enabled) {
            _state.leftIndRaw = false;
        } else if (rLeft.frameId == dataId) {
            bool active = evalRule(rLeft, dataId, frame, 20);
            _state.leftIndRaw = active;
            if (active) _state.lastLeftOnMs = now;
        }
        if (!rRight.enabled) {
            _state.rightIndRaw = false;
        } else if (rRight.frameId == dataId) {
            bool active = evalRule(rRight, dataId, frame, 20);
            _state.rightIndRaw = active;
            if (active) _state.lastRightOnMs = now;
        }
        if (!rHaz.enabled) {
            _state.hazardRaw = false;
        } else if (rHaz.frameId == dataId) {
            bool active = evalRule(rHaz, dataId, frame, 20);
            _state.hazardRaw = active;
            if (active) _state.lastHazardOnMs = now;
        }
        if (!rStand.enabled) {
            _state.sideStandDown = false;
        } else if (rStand.frameId == dataId) {
            _state.sideStandDown = evalRule(rStand, dataId, frame, 20);
        }
        if (!rKill.enabled) {
            _state.killSwitchActive = false;
        } else if (rKill.frameId == dataId) {
            _state.killSwitchActive = evalRule(rKill, dataId, frame, 20);
        }
    }
    portEXIT_CRITICAL(&_mux);
}

void SignalEngine::ingestCanFrame(uint32_t id, const uint8_t* data, uint8_t dlc) {
    if (!_cfg) return;
    uint32_t now = millis();

    if (_snifferMode == SNIFF_CAN_RAW) {
        if (_canSniffLocalEpoch != _sniffEpoch) {
            memset(_canSniffSlots, 0, sizeof(_canSniffSlots));
            _canSniffLocalEpoch = _sniffEpoch;
        }
        uint8_t copyLen = (dlc > 8) ? 8 : dlc;
        CanSniffSlot* target = nullptr;
        for (uint8_t i = 0; i < MAX_CAN_SNIFF_IDS; ++i) {
            if (_canSniffSlots[i].used && _canSniffSlots[i].frameId == id) {
                target = &_canSniffSlots[i];
                break;
            }
            if (!target && !_canSniffSlots[i].used) {
                target = &_canSniffSlots[i];
            }
        }
        bool shouldPush = true;
        if (target) {
            uint8_t diffMask = 0;
            for (uint8_t bi = 0; bi < copyLen; ++bi) {
                if (target->data[bi] != data[bi]) diffMask |= (1U << bi);
            }
            bool newIdOrDlc = !target->used || target->dlc != copyLen;
            bool newByteEdge = (diffMask & ~target->lastDiffByteMask) != 0;
            bool periodicOrPaced = (now - target->lastPushMs >= (diffMask ? 25U : 220U));
            if (newIdOrDlc || newByteEdge || periodicOrPaced) {
                target->used = true;
                target->frameId = id;
                target->dlc = copyLen;
                memset(target->data, 0, 8);
                memcpy(target->data, data, copyLen);
                target->lastDiffByteMask = diffMask;
                target->lastPushMs = now;
                shouldPush = true;
            } else {
                shouldPush = false;
            }
        }
        if (shouldPush) {
            pushSnifferPacket(2, id, data, dlc);
        }
    }

    const SignalConfig& sc = _cfg->signals;
    portENTER_CRITICAL(&_mux);
    _state.lastCanFrameMs = now;
    _state.canActive = true;
    _canRxCounter++;

    if (sc.sourceMode == SRC_CAN_PAL || sc.sourceMode == SRC_AUTO) {
        const SignalRule& rFront = sc.rules[SIG_CAN_FRONT_BRAKE];
        const SignalRule& rRear  = sc.rules[SIG_CAN_REAR_BRAKE];
        const SignalRule& rLeft  = sc.rules[SIG_CAN_LEFT_IND];
        const SignalRule& rRight = sc.rules[SIG_CAN_RIGHT_IND];
        const SignalRule& rHaz   = sc.rules[SIG_CAN_HAZARD];
        const SignalRule& rStand = sc.rules[SIG_CAN_SIDE_STAND];
        const SignalRule& rSpeed = sc.rules[SIG_CAN_SPEED];
        const SignalRule& rRpm   = sc.rules[SIG_CAN_RPM];

        if (rFront.enabled && rFront.frameId == id) {
            _state.frontBrake = evalRule(rFront, id, data, dlc);
        }
        if (rRear.enabled && rRear.frameId == id) {
            _state.rearBrake = evalRule(rRear, id, data, dlc);
        }
        if (rLeft.enabled && rLeft.frameId == id) {
            bool active = evalRule(rLeft, id, data, dlc);
            _state.leftIndRaw = active;
            if (active) _state.lastLeftOnMs = now;
        }
        if (rRight.enabled && rRight.frameId == id) {
            bool active = evalRule(rRight, id, data, dlc);
            _state.rightIndRaw = active;
            if (active) _state.lastRightOnMs = now;
        }
        if (rHaz.enabled && rHaz.frameId == id) {
            bool active = evalRule(rHaz, id, data, dlc);
            _state.hazardRaw = active;
            if (active) _state.lastHazardOnMs = now;
        }
        if (rStand.enabled && rStand.frameId == id) {
            _state.sideStandDown = evalRule(rStand, id, data, dlc);
        }
        if (rSpeed.enabled && rSpeed.frameId == id && rSpeed.byteIdx < dlc) {
            _state.speedKph = data[rSpeed.byteIdx];
        }
        if (rRpm.enabled && rRpm.frameId == id && (rRpm.byteIdx + 1) < dlc) {
            uint16_t raw = ((uint16_t)data[rRpm.byteIdx] << 8) | data[rRpm.byteIdx + 1];
            uint8_t div = (rRpm.mask > 0) ? rRpm.mask : 1;
            _state.rpm = raw / div;
        }
    }
    portEXIT_CRITICAL(&_mux);
}

void SignalEngine::tick(uint32_t nowMs) {
    portENTER_CRITICAL(&_mux);
    if (_state.bleStreamActive && (nowMs - _state.lastBleFrameMs > 4500)) {
        _state.bleStreamActive = false;
        if (_phoneBridgeActive && (nowMs - _lastBridgeMs > 5000)) {
            _phoneBridgeActive = false;
            _state.clusterConnected = false;
            _clusterDiagStage = 0;
        }
        // Clear stale BLE state when bike ignition turns off silently
        if (!_state.canActive) {
            _state.frontBrake = false;
            _state.rearBrake = false;
            _state.leftIndRaw = false;
            _state.rightIndRaw = false;
            _state.hazardRaw = false;
            _state.speedKph = 0;
            _state.rpm = 0;
        }
    }
    if (_state.canActive && (nowMs - _state.lastCanFrameMs > 2000)) {
        _state.canActive = false;
        if (!_state.bleStreamActive) {
            _state.frontBrake = false;
            _state.rearBrake = false;
            _state.leftIndRaw = false;
            _state.rightIndRaw = false;
            _state.hazardRaw = false;
            _state.speedKph = 0;
            _state.rpm = 0;
        }
    }
    // Auto-expire test override after 60s of inactivity
    if (_state.testOverrideMask != 0 && (nowMs - _state.testOverrideAtMs > 60000)) {
        _state.testOverrideMask = 0;
    }

    if (nowMs - _fpsTimerMs >= 1000) {
        _state.canFps = _canRxCounter;
        _state.bleFps = _bleRxCounter;
        _canRxCounter = 0;
        _bleRxCounter = 0;
        _fpsTimerMs = nowMs;
    }
    portEXIT_CRITICAL(&_mux);
}

void SignalEngine::setClusterConnected(bool connected) {
    portENTER_CRITICAL(&_mux);
    _state.clusterConnected = connected;
    if (!connected && !_phoneBridgeActive) {
        _state.bleStreamActive = false;
    }
    portEXIT_CRITICAL(&_mux);
}

void SignalEngine::setClusterDiag(uint8_t stage, bool passkeyNeeded) {
    portENTER_CRITICAL(&_mux);
    if (!_phoneBridgeActive) {
        _clusterDiagStage = stage;
    }
    _bikePasskeyNeeded = passkeyNeeded ? 1 : 0;
    portEXIT_CRITICAL(&_mux);
}

void SignalEngine::setBridgeActive(bool active) {
    portENTER_CRITICAL(&_mux);
    _phoneBridgeActive = active;
    if (active) {
        _lastBridgeMs = millis();
        _clusterDiagStage = 9;
        _state.clusterConnected = true;
    } else {
        _state.clusterConnected = false;
        _state.bleStreamActive  = false;
        _clusterDiagStage = 0;
    }
    portEXIT_CRITICAL(&_mux);
}

void SignalEngine::setSecurityStatus(uint8_t mode, uint8_t stealth, uint8_t authed, const uint8_t* nonce8) {
    portENTER_CRITICAL(&_mux);
    _secMode    = mode;
    _secStealth = stealth;
    _secAuthed  = authed;
    if (nonce8) memcpy(_secNonce, nonce8, 8);
    portEXIT_CRITICAL(&_mux);
}

void SignalEngine::setTestPixelMode(bool enabled) {
    _testPixelMode = enabled ? 1 : 0;
}

void SignalEngine::setTestOverride(uint8_t mask) {
    portENTER_CRITICAL(&_mux);
    _state.testOverrideMask = mask;
    _state.testOverrideAtMs = millis();
    portEXIT_CRITICAL(&_mux);
}

void SignalEngine::setSnifferMode(uint8_t mode) {
    _snifferMode = mode;
    _sniffEpoch++;
    if (_sniffQueue) {
        xQueueReset(_sniffQueue);
    }
}

void SignalEngine::setUsbBleDump(bool enabled) {
    _usbBleDump = enabled;
    if (_usbBleQueue) {
        xQueueReset(_usbBleQueue);
    }
    Serial.printf("[BLEUSB] enabled=%d\n", enabled ? 1 : 0);
}

void SignalEngine::processUsbBle() {
    if (!_usbBleDump || !_usbBleQueue) return;
    SnifferPacket pkt;
    uint8_t count = 0;
    while (count < 16 && xQueueReceive(_usbBleQueue, &pkt, 0) == pdTRUE) {
        Serial.printf("B,%lu,%02lX,", (unsigned long)millis(), (unsigned long)pkt.frameId);
        for (uint8_t i = 0; i < pkt.dlc; ++i) {
            Serial.printf("%02X", pkt.data[i]);
        }
        Serial.print('\n');
        count++;
    }
}

void SignalEngine::printBleStats() {
    StatusTelemetryPacket st = buildStatusPacket(millis());
    Serial.printf("BSTAT,diag=%u,conn=%u,bleFps=%u,src=%u,mode=%u,passkey=%u,flags=0x%02X\n",
                  st.clusterDiagStage,
                  st.clusterConnected,
                  st.bleFramesPerSec,
                  st.activeSource,
                  _cfg ? _cfg->signals.sourceMode : 0,
                  st.bikePasskeyNeeded,
                  st.stateFlags);
}

EffectiveSignals SignalEngine::getEffectiveSignals(uint32_t nowMs) {
    EffectiveSignals out{};
    if (!_cfg) return out;

    portENTER_CRITICAL(&_mux);
    VehicleState snap = _state;
    portEXIT_CRITICAL(&_mux);

    uint16_t holdMs = _cfg->events.indicatorHoldMs;
    bool leftLatch  = snap.leftIndRaw || (snap.lastLeftOnMs > 0 && (nowMs - snap.lastLeftOnMs) < holdMs);
    bool rightLatch = snap.rightIndRaw || (snap.lastRightOnMs > 0 && (nowMs - snap.lastRightOnMs) < holdMs);
    bool hazLatch   = snap.hazardRaw || (snap.lastHazardOnMs > 0 && (nowMs - snap.lastHazardOnMs) < holdMs);

    // Cancel opposite latch immediately if rider switched side
    if (snap.leftIndRaw && !snap.rightIndRaw) rightLatch = false;
    if (snap.rightIndRaw && !snap.leftIndRaw) leftLatch = false;
    if (hazLatch) {
        leftLatch = false;
        rightLatch = false;
    }

    bool testBrake = (snap.testOverrideMask & 0x01) != 0;
    bool testLeft  = (snap.testOverrideMask & 0x02) != 0;
    bool testRight = (snap.testOverrideMask & 0x04) != 0;
    bool testHaz   = (snap.testOverrideMask & 0x08) != 0;

    out.brake         = snap.frontBrake || snap.rearBrake || testBrake;
    out.hazard        = hazLatch || testHaz;
    out.leftTurn      = !out.hazard && (leftLatch || testLeft);
    out.rightTurn     = !out.hazard && (rightLatch || testRight);
    out.sideStandDown    = snap.sideStandDown;
    out.killSwitch       = snap.killSwitchActive;
    out.clusterConnected = snap.clusterConnected;
    out.canActive        = snap.canActive;
    out.speedKph         = snap.speedKph;
    out.rpm           = snap.rpm;
    out.batteryDv     = snap.batteryDv;

    if (_cfg->signals.sourceMode == SRC_DEMO || snap.testOverrideMask != 0) {
        out.activeSource = SRC_DEMO;
    } else if (_cfg->signals.sourceMode == SRC_CAN_PAL || (_cfg->signals.sourceMode == SRC_AUTO && snap.canActive)) {
        out.activeSource = snap.canActive ? SRC_CAN_PAL : 0;
    } else {
        out.activeSource = snap.bleStreamActive ? SRC_BLE_CLUSTER : 0;
    }

    bool moving = (snap.speedKph >= _cfg->events.rideSafeSpeedKph) || (snap.rpm > 2000 && !snap.sideStandDown);
    out.rideSafeLocked = (_cfg->events.rideSafeEnabled != 0) && moving;
    return out;
}

StatusTelemetryPacket SignalEngine::buildStatusPacket(uint32_t nowMs) {
    EffectiveSignals eff = getEffectiveSignals(nowMs);
    portENTER_CRITICAL(&_mux);
    VehicleState snap = _state;
    portEXIT_CRITICAL(&_mux);

    StatusTelemetryPacket pkt{};
    pkt.fwMajor = FW_VER_MAJOR;
    pkt.fwMinor = FW_VER_MINOR;
    pkt.fwPatch = FW_VER_PATCH;
    pkt.activeSource = eff.activeSource;
    pkt.clusterConnected = snap.clusterConnected ? 1 : 0;
    pkt.canActive = snap.canActive ? 1 : 0;

    uint8_t flags = 0;
    if (snap.frontBrake || (snap.testOverrideMask & 0x01)) flags |= 0x01;
    if (snap.rearBrake)  flags |= 0x02;
    if (eff.leftTurn)    flags |= 0x04;
    if (eff.rightTurn)   flags |= 0x08;
    if (eff.hazard)      flags |= 0x10;
    if (eff.sideStandDown) flags |= 0x20;
    if (eff.killSwitch)    flags |= 0x40;
    if (eff.rideSafeLocked) flags |= 0x80;
    pkt.stateFlags = flags;

    pkt.powerOn         = _cfg ? _cfg->lighting.powerOn : 1;
    pkt.brightness      = _cfg ? _cfg->lighting.brightness : 190;
    pkt.activePresetId  = _cfg ? _cfg->lighting.activePresetId : 0;
    pkt.speedKph        = snap.speedKph;
    pkt.rpm             = snap.rpm;
    pkt.throttlePct     = snap.throttlePct;
    pkt.batteryDv       = snap.batteryDv;
    pkt.canFramesPerSec = snap.canFps;
    pkt.bleFramesPerSec = snap.bleFps;
    pkt.freeHeapKb        = (uint16_t)(ESP.getFreeHeap() / 1024);
    pkt.snifferMode       = _snifferMode;
    pkt.clusterDiagStage  = _clusterDiagStage;
    pkt.bikePasskeyNeeded = _bikePasskeyNeeded;
    portENTER_CRITICAL(&_mux);
    pkt.securityMode   = _secMode;
    pkt.stealthEnabled = _secStealth;
    pkt.sessionAuthed  = _secAuthed;
    memcpy(pkt.sessionNonce, _secNonce, 8);
    pkt.testMode       = _testPixelMode;
    portEXIT_CRITICAL(&_mux);
    return pkt;
}
