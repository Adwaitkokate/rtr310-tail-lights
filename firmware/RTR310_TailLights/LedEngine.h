#pragma once

#include "AppConfig.h"
#include "SignalEngine.h"
#include <FastLED.h>

enum ConnectionCueType : uint8_t {
    CONN_CUE_DISCONNECTED = 0,
    CONN_CUE_APP_LINK     = 1, // Phone app connected over BLE (Cyan double flash + sweep)
    CONN_CUE_BIKE_LINK    = 2  // Bike Cluster BLE or CAN bus linked (Emerald green double flash + sweep)
};

class LedEngine {
public:
    void begin(FullConfig* cfg);
    void notifyConfigChanged();
    void triggerWelcome();
    void triggerConnectionCue(ConnectionCueType type);

private:
    static void taskEntry(void* arg);
    void loopTask();

    void renderWelcome(uint32_t elapsedMs);
    void renderConnectionCue(uint32_t elapsedMs, ConnectionCueType type);
    CRGB computeTestModeColor(uint32_t nowMs,
                              const EffectiveSignals& sig,
                              bool appConnected,
                              bool otaActive,
                              uint8_t diagStage,
                              bool cueActive,
                              ConnectionCueType cueType) const;
    void updateStatusLed(uint32_t nowMs, bool appConnected, bool clusterConnected, bool otaActive);
    void renderSegments(uint32_t nowMs);
    void renderSegmentOnBuffer(const SegmentConfig& seg, CRGB* buf, uint32_t nowMs, uint8_t segIdx);
    void applyRideSafe(uint8_t mode);
    void applyBrakeOverlay(uint32_t nowMs, bool applyLH, bool applyRH);
    void applyTurnOverlay(uint32_t nowMs, bool leftActive, bool rightActive);
    void applyHazardOverlay(uint32_t nowMs);
    CRGBPalette16 buildPalette(const SegmentConfig& seg) const;
    void commitHardware();

    FullConfig*  _cfg = nullptr;
    TaskHandle_t _taskHandle = nullptr;
    portMUX_TYPE _cfgMux = portMUX_INITIALIZER_UNLOCKED;

    CRGB _rawLH[LEDS_PER_SIDE];
    CRGB _rawRH[LEDS_PER_SIDE];
    CRGB _workLH[LEDS_PER_SIDE];
    CRGB _workRH[LEDS_PER_SIDE];
    CRGB _testPixel = CRGB::Black;
    bool _testLedAdded = false;

    // Effect state scratchpads per segment + side
    uint8_t  _heatLH[MAX_SEGMENTS][LEDS_PER_SIDE]{};
    uint8_t  _heatRH[MAX_SEGMENTS][LEDS_PER_SIDE]{};
    uint32_t _welcomeStartMs = 0;
    volatile bool              _connCueActive  = false;
    volatile ConnectionCueType _connCueType    = CONN_CUE_APP_LINK;
    volatile uint32_t          _connCueStartMs = 0;
    bool     _prevClusterConn = false;
    bool     _prevCanActive   = false;
    uint32_t _lastCanDownMs   = 0;
    bool     _prevBrake      = false;
    uint32_t _brakeStartMs   = 0;
    uint16_t _lastPowerMa    = 1800;
};

extern LedEngine Leds;
