#pragma once

#include "AppConfig.h"
#include <freertos/FreeRTOS.h>
#include <freertos/queue.h>

#pragma pack(push, 1)
struct SnifferPacket {
    uint8_t  busType; // 1 = BLE Cluster (descrambled), 2 = CAN Pal
    uint32_t frameId; // BLE dataId or CAN arbitration ID
    uint8_t  dlc;     // Payload length (up to 20)
    uint8_t  data[20];
};
#pragma pack(pop)

struct EffectiveSignals {
    bool     brake;
    bool     leftTurn;
    bool     rightTurn;
    bool     hazard;
    bool     sideStandDown;
    bool     killSwitch;
    bool     rideSafeLocked;
    bool     clusterConnected;
    bool     canActive;
    uint8_t  activeSource;
    uint8_t  speedKph;
    uint16_t rpm;
    uint8_t  batteryDv;
};

class SignalEngine {
public:
    void begin(FullConfig* cfg);

    // Called from Core 0 (BLE Cluster notify or Phone Bike Bridge)
    void ingestBleFrame(const uint8_t* raw20, size_t len, bool fromPhoneBridge = false);

    // Called from Core 1 (TWAI CAN RX task)
    void ingestCanFrame(uint32_t id, const uint8_t* data, uint8_t dlc);

    // Called periodically from Core 1 (e.g., 60Hz) to update FPS & timeouts
    void tick(uint32_t nowMs);

    void setClusterConnected(bool connected);
    void setClusterDiag(uint8_t stage, bool passkeyNeeded = false);
    void setBridgeActive(bool active);
    void setSecurityStatus(uint8_t mode, uint8_t stealth, uint8_t authed, const uint8_t* nonce8);
    void setTestPixelMode(bool enabled);
    bool isTestPixelMode() const { return _testPixelMode != 0; }
    uint8_t getClusterDiagStage() const { return _clusterDiagStage; }
    void setTestOverride(uint8_t mask);
    void setSnifferMode(uint8_t mode);
    uint8_t getSnifferMode() const { return _snifferMode; }
    void setUsbBleDump(bool enabled);
    bool isUsbBleDump() const { return _usbBleDump; }
    void processUsbBle();
    void printBleStats();

    bool popSnifferPacket(SnifferPacket& outPkt);
    EffectiveSignals getEffectiveSignals(uint32_t nowMs);
    StatusTelemetryPacket buildStatusPacket(uint32_t nowMs);

private:
    bool evalRule(const SignalRule& rule, uint32_t id, const uint8_t* buf, uint8_t len) const;
    void pushSnifferPacket(uint8_t busType, uint32_t id, const uint8_t* buf, uint8_t len);

    FullConfig*   _cfg = nullptr;
    VehicleState  _state;
    portMUX_TYPE  _mux = portMUX_INITIALIZER_UNLOCKED;

    volatile uint8_t _snifferMode = SNIFF_OFF;
    QueueHandle_t    _sniffQueue = nullptr;
    volatile bool    _usbBleDump = false;
    QueueHandle_t    _usbBleQueue = nullptr;

    struct CanSniffSlot {
        bool     used;
        uint32_t frameId;
        uint8_t  dlc;
        uint8_t  data[8];
        uint8_t  lastDiffByteMask;
        uint32_t lastPushMs;
    };
    static constexpr uint8_t MAX_CAN_SNIFF_IDS = 48;
    CanSniffSlot     _canSniffSlots[MAX_CAN_SNIFF_IDS]{};
    volatile uint32_t _sniffEpoch = 0;
    uint32_t         _canSniffLocalEpoch = 0;

    volatile uint8_t _clusterDiagStage  = 0;
    volatile uint8_t _bikePasskeyNeeded = 0;
    volatile bool    _phoneBridgeActive = false;
    uint32_t         _lastBridgeMs      = 0;

    uint8_t          _secMode           = SEC_OPEN;
    uint8_t          _secStealth        = 0;
    uint8_t          _secAuthed         = 1;
    uint8_t          _secNonce[8]{};
    volatile uint8_t _testPixelMode    = 0;

    uint32_t _fpsTimerMs   = 0;
    uint16_t _canRxCounter = 0;
    uint16_t _bleRxCounter = 0;
};

extern SignalEngine Signals;
