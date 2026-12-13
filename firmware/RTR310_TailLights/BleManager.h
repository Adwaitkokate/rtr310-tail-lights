#pragma once

#include "AppConfig.h"
#include <NimBLEDevice.h>

class BleManager {
public:
    void begin(FullConfig* cfg);
    void notifySync();
    void requestClusterReconnect();
    void requestImmediateClusterScan();
    void queuePasskeyInject(uint32_t pin);
    bool isAppConnected() const { return _appConnected; }
    bool isOtaActive() const { return _otaActive; }

private:
    static void taskEntry(void* arg);
    void loopTask();

    void initServer();
    void configureAdvertising(bool restartAdv = true);
    void handleCommand(const uint8_t* data, size_t len);
    bool verifyAuth(uint8_t authType, const uint8_t* digest16) const;
    void handleOtaPacket(const uint8_t* data, size_t len);
    void sendOtaAck(uint8_t cmd, uint8_t status, uint8_t progress);
    void sendSyncChunks();

    void handleClusterClient(uint32_t nowMs);
    bool connectToCluster();
    bool completeClusterSubscribeAndGreet();
    void sendKeepalive(uint8_t mode);
    void sendGreetingFrame(uint8_t mode);
    void handleChallengeFrame(const uint8_t* frame, size_t len);
    bool writeClusterFrame(const uint8_t* frame, size_t len);

    FullConfig* _cfg = nullptr;
    TaskHandle_t _taskHandle = nullptr;

    // Peripheral (Android App)
    NimBLEServer*         _pServer       = nullptr;
    NimBLECharacteristic* _pCmdChar      = nullptr;
    NimBLECharacteristic* _pStatusChar   = nullptr;
    NimBLECharacteristic* _pSniffChar    = nullptr;
    NimBLECharacteristic* _pOtaChar      = nullptr;
    NimBLECharacteristic* _pSyncChar     = nullptr;
    volatile bool         _appConnected  = false;
    volatile bool         _syncRequested = false;
    uint16_t              _appConnHandle = BLE_HS_CONN_HANDLE_NONE;
    uint32_t              _appConnMs     = 0;
    volatile bool         _sessionAuthed = true;
    volatile bool         _authDisconnectReq = false;
    uint8_t               _sessionNonce[8]{};
    uint8_t               _authFailCount = 0;
    uint32_t              _bootHoldStartMs = 0;
    SecurityConfig        _secCfg{};

    // Central (RTR 310 Cluster)
    NimBLEClient*               _pClusterClient = nullptr;
    NimBLERemoteCharacteristic* _pClusterWrite  = nullptr;
    NimBLERemoteCharacteristic* _pClusterNotify = nullptr;
    volatile bool               _clusterFound   = false;
    volatile bool               _clusterDropReq = false;
    volatile bool               _immediateScanReq = false;
    volatile bool               _needPostAuthSetup = false;
    volatile bool               _submitPasskeyReq  = false;
    uint32_t                    _submittedPasskey  = 0;
    NimBLEAddress               _clusterAddr{};
    uint32_t                    _lastScanMs      = 0;
    uint32_t                    _lastKeepaliveMs = 0;
    uint32_t                    _clusterConnMs   = 0;
    volatile bool               _hasPasskeyPending = false;
    bool                        _securityTriedForConn = false;
    uint8_t                     _keepaliveMode     = 0;
    uint8_t                     _keepaliveSentCnt  = 0;
    bool                        _clusterWriteNoRespFirst = false;
    bool                        _useXorKeepalive   = false;

    // OTA State
    bool     _otaActive      = false;
    uint32_t _otaTotalSize   = 0;
    uint32_t _otaExpectedCrc = 0;
    uint32_t _otaWritten     = 0;
    uint32_t _otaRunningCrc  = 0;
    uint8_t  _otaLastPct     = 0;

    friend class AppServerCallbacks;
    friend class CmdCallbacks;
    friend class OtaCallbacks;
    friend class ClusterScanCallbacks;
    friend class ClusterClientCallbacks;
};

extern BleManager BleMgr;
