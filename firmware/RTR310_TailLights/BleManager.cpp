#include "BleManager.h"
#include "StorageManager.h"
#include "SignalEngine.h"
#include "LedEngine.h"
#include "CanDriver.h"
#include <Update.h>
#include <mbedtls/aes.h>
#include <mbedtls/sha256.h>
#include <esp_random.h>
#include <string.h>

BleManager BleMgr;

static uint32_t crc32Update(uint32_t crc, const uint8_t* data, size_t len) {
    crc = ~crc;
    for (size_t i = 0; i < len; ++i) {
        crc ^= data[i];
        for (int b = 0; b < 8; ++b) {
            crc = (crc & 1) ? ((crc >> 1) ^ 0xEDB88320UL) : (crc >> 1);
        }
    }
    return ~crc;
}

// ============================================================================
// NimBLE Callbacks (v2.6.0 API)
// ============================================================================
class AppServerCallbacks : public NimBLEServerCallbacks {
    void onConnect(NimBLEServer* pServer, NimBLEConnInfo& connInfo) override {
        BleMgr._appConnected = true;
        BleMgr._appConnHandle = connInfo.getConnHandle();
        BleMgr._appConnMs = millis();
        BleMgr._authFailCount = 0;
        BleMgr._authDisconnectReq = false;
        esp_fill_random(BleMgr._sessionNonce, 8);
        BleMgr._sessionAuthed = (BleMgr._secCfg.lockMode == SEC_OPEN);
        Signals.setSecurityStatus(
            BleMgr._secCfg.lockMode,
            BleMgr._secCfg.stealthAdv,
            BleMgr._sessionAuthed ? 1 : 0,
            BleMgr._sessionNonce
        );
        if (BleMgr._sessionAuthed) {
            BleMgr._syncRequested = true;
            Leds.triggerConnectionCue(CONN_CUE_APP_LINK);
        }
        Serial.printf("[BLE] App connected (%s) authed=%d\n",
                      connInfo.getAddress().toString().c_str(),
                      BleMgr._sessionAuthed ? 1 : 0);
        pServer->updateConnParams(connInfo.getConnHandle(), 12, 24, 0, 200);
    }
    void onDisconnect(NimBLEServer* pServer, NimBLEConnInfo& connInfo, int reason) override {
        bool stillConn = (pServer->getConnectedCount() > 0);
        BleMgr._appConnected = stillConn;
        if (!stillConn) {
            BleMgr._appConnHandle = BLE_HS_CONN_HANDLE_NONE;
            if (BleMgr._sessionAuthed) {
                Leds.triggerConnectionCue(CONN_CUE_DISCONNECTED);
            }
            BleMgr._sessionAuthed = (BleMgr._secCfg.lockMode == SEC_OPEN);
            Serial.printf("[BLE] App disconnected (reason=%d)\n", reason);
            if (BleMgr._otaActive) {
                Update.abort();
                BleMgr._otaActive = false;
            }
        }
        NimBLEDevice::startAdvertising();
    }
};

class CmdCallbacks : public NimBLECharacteristicCallbacks {
    void onWrite(NimBLECharacteristic* pChar, NimBLEConnInfo& connInfo) override {
        NimBLEAttValue val = pChar->getValue();
        if (val.size() > 0) {
            BleMgr.handleCommand(val.data(), val.size());
        }
    }
};

class OtaCallbacks : public NimBLECharacteristicCallbacks {
    void onWrite(NimBLECharacteristic* pChar, NimBLEConnInfo& connInfo) override {
        NimBLEAttValue val = pChar->getValue();
        if (val.size() > 0) {
            BleMgr.handleOtaPacket(val.data(), val.size());
        }
    }
};

class ClusterScanCallbacks : public NimBLEScanCallbacks {
    void onResult(const NimBLEAdvertisedDevice* dev) override {
        if (BleMgr._clusterFound || !BleMgr._cfg) return;

        bool match = false;
        std::string nm = dev->haveName() ? dev->getName() : "";

        // Never mistake another ESP32 tail controller for the bike cluster
        if (nm.find("TailLED") != std::string::npos) {
            return;
        }

        if (BleMgr._cfg->signals.hasPinnedMac) {
            NimBLEAddress target(BleMgr._cfg->signals.clusterMac, BLE_ADDR_PUBLIC);
            NimBLEAddress targetRnd(BleMgr._cfg->signals.clusterMac, BLE_ADDR_RANDOM);
            if (dev->getAddress() == target || dev->getAddress() == targetRnd) {
                match = true;
            }
        } else {
            if (!nm.empty() && nm == DEFAULT_BIKE_BLE_NAME) {
                match = true;
            } else if (dev->isAdvertisingService(NimBLEUUID(TVS_SERVICE_UUID))) {
                match = true;
            } else if (!nm.empty() && (nm.rfind("TVS", 0) == 0 || nm.find("RTR310") != std::string::npos || nm.find("Apache") != std::string::npos)) {
                match = true;
            }
        }

        if (match) {
            BleMgr._clusterAddr  = dev->getAddress();
            BleMgr._clusterFound = true;
            Signals.setClusterDiag(1, false);
            Serial.printf("[BLE] Cluster matched: %s (%s)\n", nm.c_str(), BleMgr._clusterAddr.toString().c_str());
            NimBLEDevice::getScan()->stop();
        }
    }
};

class ClusterClientCallbacks : public NimBLEClientCallbacks {
    void onConnect(NimBLEClient* pClient) override {
        // Wait for verified TVS GATT service, subscription, and keepalive/RX before marking bike connected
        BleMgr._clusterConnMs = millis();
        Signals.setClusterDiag(2, false);
        Serial.println("[TVS BLE] L2CAP link up, verifying GATT & security...");
    }
    void onDisconnect(NimBLEClient* pClient, int reason) override {
        Signals.setClusterConnected(false);
        Signals.setClusterDiag(0, false);
        BleMgr._pClusterWrite  = nullptr;
        BleMgr._pClusterNotify = nullptr;
        BleMgr._hasPasskeyPending = false;
        Serial.printf("[TVS BLE] Disconnected (reason=%d)\n", reason);
    }
    void onPassKeyEntry(NimBLEConnInfo& connInfo) override {
        BleMgr._hasPasskeyPending = true;
        Signals.setClusterDiag(7, true);
        Serial.println("[TVS BLE] Cluster requested 6-digit passkey entry!");
    }
    void onConfirmPasskey(NimBLEConnInfo& connInfo, uint32_t pin) override {
        Serial.printf("[TVS BLE] Confirm numeric passkey: %06lu\n", (unsigned long)pin);
        NimBLEDevice::injectConfirmPasskey(connInfo, true);
    }
    void onAuthenticationComplete(NimBLEConnInfo& connInfo) override {
        BleMgr._hasPasskeyPending = false;
        if (connInfo.isEncrypted()) {
            Signals.setClusterDiag(3, false);
            BleMgr._needPostAuthSetup = true;
            Serial.println("[TVS BLE] Link encrypted & authenticated!");
        } else {
            Serial.println("[TVS BLE] Auth failed without encryption -> clearing bond.");
            NimBLEDevice::deleteBond(connInfo.getAddress());
        }
    }
};

static ClusterScanCallbacks   s_clusterScanCb;
static ClusterClientCallbacks s_clusterClientCb;

// ============================================================================
// Setup & Main BLE Loop (Core 0)
// ============================================================================
void BleManager::begin(FullConfig* cfg) {
    _cfg = cfg;
    Storage.loadSecurity(_secCfg);
    _sessionAuthed = (_secCfg.lockMode == SEC_OPEN);
    esp_fill_random(_sessionNonce, 8);
    Signals.setSecurityStatus(_secCfg.lockMode, _secCfg.stealthAdv, _sessionAuthed ? 1 : 0, _sessionNonce);
    pinMode(PIN_BOOT_BTN, INPUT_PULLUP);

    NimBLEDevice::init(_secCfg.stealthAdv ? "BLE-Node" : APP_DEVICE_NAME);
    NimBLEDevice::setMTU(256);
    NimBLEDevice::setPower(9);
    // Support BLE bonding & 6-digit passkey entry for TVS Apache RTR 310 cluster
    NimBLEDevice::setSecurityAuth(true, true, true);
    NimBLEDevice::setSecurityIOCap(BLE_HS_IO_KEYBOARD_DISPLAY);
    NimBLEDevice::setSecurityInitKey(BLE_SM_PAIR_KEY_DIST_ENC | BLE_SM_PAIR_KEY_DIST_ID);
    NimBLEDevice::setSecurityRespKey(BLE_SM_PAIR_KEY_DIST_ENC | BLE_SM_PAIR_KEY_DIST_ID);

    initServer();

    if (!_taskHandle) {
        xTaskCreatePinnedToCore(taskEntry, "TaskBleCore0", 6144, this, 2, &_taskHandle, 0);
    }
}

void BleManager::initServer() {
    _pServer = NimBLEDevice::createServer();
    _pServer->setCallbacks(new AppServerCallbacks());
    _pServer->advertiseOnDisconnect(true);

    NimBLEService* pSvc = _pServer->createService(APP_SERVICE_UUID);

    _pCmdChar = pSvc->createCharacteristic(
        APP_CHAR_CMD_UUID,
        NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_NR
    );
    _pCmdChar->setCallbacks(new CmdCallbacks());

    _pStatusChar = pSvc->createCharacteristic(
        APP_CHAR_STATUS_UUID,
        NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::NOTIFY
    );

    _pSniffChar = pSvc->createCharacteristic(
        APP_CHAR_SNIFF_UUID,
        NIMBLE_PROPERTY::NOTIFY
    );

    _pOtaChar = pSvc->createCharacteristic(
        APP_CHAR_OTA_UUID,
        NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_NR | NIMBLE_PROPERTY::NOTIFY
    );
    _pOtaChar->setCallbacks(new OtaCallbacks());

    _pSyncChar = pSvc->createCharacteristic(
        APP_CHAR_SYNC_UUID,
        NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::NOTIFY
    );

    pSvc->start();
    configureAdvertising(true);
}

void BleManager::configureAdvertising(bool restartAdv) {
    NimBLEDevice::setDeviceName(_secCfg.stealthAdv ? "BLE-Node" : APP_DEVICE_NAME);
    NimBLEAdvertising* pAdv = NimBLEDevice::getAdvertising();
    if (pAdv->isAdvertising()) pAdv->stop();
    pAdv->clearData();
    if (!_secCfg.stealthAdv) {
        pAdv->setName(APP_DEVICE_NAME); // Primary ADV: Flags(3B) + Name(16B) = 19B
    }
    pAdv->enableScanResponse(true);
    pAdv->addServiceUUID(APP_SERVICE_UUID); // Scan Resp: 128-bit UUID(18B)
    bool advOk = restartAdv ? pAdv->start() : true;
    Serial.printf("[BLE] Adv configured stealth=%d started=%d addr=%s\n",
                  _secCfg.stealthAdv ? 1 : 0,
                  advOk ? 1 : 0,
                  NimBLEDevice::getAddress().toString().c_str());
}

void BleManager::notifySync() {
    _syncRequested = true;
}

void BleManager::requestClusterReconnect() {
    _clusterDropReq   = true;
    _immediateScanReq = true;
}

void BleManager::requestImmediateClusterScan() {
    _clusterDropReq   = true;
    _immediateScanReq = true;
}

void BleManager::queuePasskeyInject(uint32_t pin) {
    _submittedPasskey = pin;
    _submitPasskeyReq = true;
}

void BleManager::taskEntry(void* arg) {
    static_cast<BleManager*>(arg)->loopTask();
}

void BleManager::loopTask() {
    uint32_t lastStatusMs = 0;

    for (;;) {
        uint32_t now = millis();

        if (!_appConnected && !_otaActive && !NimBLEDevice::getAdvertising()->isAdvertising()) {
            NimBLEDevice::getAdvertising()->start();
        }

        if (_appConnected) {
            if (_syncRequested && _sessionAuthed) {
                _syncRequested = false;
                sendSyncChunks();
            }

            if (!_otaActive && (now - lastStatusMs >= 150)) {
                lastStatusMs = now;
                StatusTelemetryPacket status = Signals.buildStatusPacket(now);
                _pStatusChar->setValue(reinterpret_cast<const uint8_t*>(&status), sizeof(status));
                _pStatusChar->notify();
            }

            // Enforce owner/PIN lock timeout & disconnect rejected peers cleanly
            uint32_t authTimeoutMs = (_secCfg.lockMode == SEC_PIN_LOCK) ? 15000UL : 4500UL;
            if (_authDisconnectReq || (!_sessionAuthed && (now - _appConnMs > authTimeoutMs))) {
                _authDisconnectReq = false;
                if (_pServer && _appConnHandle != BLE_HS_CONN_HANDLE_NONE) {
                    Serial.println("[SEC] Disconnecting unauthenticated client");
                    _pServer->disconnect(_appConnHandle);
                }
            }

            // Drain up to 16 deduplicated/changed sniffer packets per cycle when Signal Learner is open
            if (!_otaActive && _sessionAuthed && Signals.getSnifferMode() != SNIFF_OFF) {
                SnifferPacket pkt;
                uint8_t sent = 0;
                while (sent < 16 && Signals.popSnifferPacket(pkt)) {
                    _pSniffChar->setValue(reinterpret_cast<const uint8_t*>(&pkt), sizeof(pkt));
                    _pSniffChar->notify();
                    sent++;
                    vTaskDelay(pdMS_TO_TICKS(2));
                }
            }
        }

        // Physical BOOT button (GPIO 0) held for 4 seconds resets access lock to Open
        if (digitalRead(PIN_BOOT_BTN) == LOW) {
            if (_bootHoldStartMs == 0) {
                _bootHoldStartMs = now;
            } else if ((now - _bootHoldStartMs >= 4000UL) && (_secCfg.lockMode != SEC_OPEN || _secCfg.stealthAdv)) {
                Storage.resetSecurity(_secCfg);
                _sessionAuthed = true;
                Signals.setSecurityStatus(_secCfg.lockMode, _secCfg.stealthAdv, 1, _sessionNonce);
                configureAdvertising(!_appConnected);
                Leds.triggerConnectionCue(CONN_CUE_APP_LINK);
                Serial.println("[SEC] BOOT button held 4s -> security lock cleared to Open");
                _bootHoldStartMs = 0;
            }
        } else {
            _bootHoldStartMs = 0;
        }

        if (_submitPasskeyReq) {
            _submitPasskeyReq = false;
            if (_hasPasskeyPending && _pClusterClient && _pClusterClient->isConnected()) {
                uint32_t pin = _submittedPasskey;
                _hasPasskeyPending = false;
                bool ok = NimBLEDevice::injectPassKey(_pClusterClient->getConnInfo(), pin);
                Signals.setClusterDiag(3, false);
                Serial.printf("[TVS BLE] Injected passkey %06lu -> %s\n", (unsigned long)pin, ok ? "OK" : "FAIL");
            }
        }

        if (!_otaActive) {
            handleClusterClient(now);
        }

        vTaskDelay(pdMS_TO_TICKS(20));
    }
}

// ============================================================================
// Command Handling (Android App -> ESP32)
// ============================================================================
bool BleManager::verifyAuth(uint8_t authType, const uint8_t* digest16) const {
    if (!digest16) return false;
    const uint8_t* secret = nullptr;
    size_t secretLen = 0;
    if (authType == SEC_PIN_LOCK && _secCfg.lockMode == SEC_PIN_LOCK) {
        secret = reinterpret_cast<const uint8_t*>(_secCfg.pinCode);
        secretLen = 6;
    } else if (authType == SEC_OWNER_ONLY && _secCfg.lockMode == SEC_OWNER_ONLY) {
        secret = _secCfg.ownerKey;
        secretLen = 16;
    } else {
        return false;
    }

    uint8_t out[32] = {0};
    mbedtls_sha256_context ctx;
    mbedtls_sha256_init(&ctx);
    mbedtls_sha256_starts(&ctx, 0);
    mbedtls_sha256_update(&ctx, _sessionNonce, 8);
    mbedtls_sha256_update(&ctx, secret, secretLen);
    mbedtls_sha256_finish(&ctx, out);
    mbedtls_sha256_free(&ctx);

    uint8_t diff = 0;
    for (int i = 0; i < 16; ++i) {
        diff |= (out[i] ^ digest16[i]);
    }
    return diff == 0;
}

void BleManager::handleCommand(const uint8_t* data, size_t len) {
    if (!_cfg || len < 1) return;
    uint8_t op = data[0];

    if (op == CMD_AUTH) {
        if (len >= 18 && verifyAuth(data[1], data + 2)) {
            _sessionAuthed = true;
            _syncRequested = true;
            _authFailCount = 0;
            Signals.setSecurityStatus(_secCfg.lockMode, _secCfg.stealthAdv, 1, _sessionNonce);
            Leds.triggerConnectionCue(CONN_CUE_APP_LINK);
            Serial.println("[SEC] Session unlocked via CMD_AUTH");
        } else {
            _authFailCount++;
            Serial.printf("[SEC] CMD_AUTH failed (attempt %u)\n", _authFailCount);
            if (_secCfg.lockMode == SEC_OWNER_ONLY || _authFailCount >= 3) {
                _authDisconnectReq = true;
            }
        }
        return;
    }

    if (!_sessionAuthed) {
        return;
    }

    switch (op) {
        case CMD_SET_MASTER: {
            // [0]=op, [1]=powerOn, [2]=brightness, [3]=segmentCount, [4..5]=maxCurrentMa, [6]=flipLH, [7]=flipRH, [8]=activePresetId
            if (len < 9) break;
            _cfg->lighting.powerOn        = data[1] ? 1 : 0;
            _cfg->lighting.brightness     = data[2];
            _cfg->lighting.segmentCount   = constrain(data[3], 1, MAX_SEGMENTS);
            _cfg->lighting.maxCurrentMa   = (uint16_t)data[4] | ((uint16_t)data[5] << 8);
            _cfg->lighting.flipLH         = data[6] ? 1 : 0;
            _cfg->lighting.flipRH         = data[7] ? 1 : 0;
            _cfg->lighting.activePresetId = data[8];
            Leds.notifyConfigChanged();
            Storage.markLightingDirty();
            break;
        }
        case CMD_SET_SEGMENT: {
            // [0]=op, [1]=segIdx, [2..]=SegmentConfig (22 bytes)
            if (len < 2 + sizeof(SegmentConfig)) break;
            uint8_t idx = data[1];
            if (idx >= MAX_SEGMENTS) break;
            memcpy(&_cfg->lighting.segments[idx], data + 2, sizeof(SegmentConfig));
            _cfg->lighting.activePresetId = 255;
            Leds.notifyConfigChanged();
            Storage.markLightingDirty();
            break;
        }
        case CMD_SET_EVENTS: {
            // [0]=op, [1..]=EventConfig
            if (len < 1 + sizeof(EventConfig)) break;
            memcpy(&_cfg->events, data + 1, sizeof(EventConfig));
            Leds.notifyConfigChanged();
            Storage.markEventsDirty();
            break;
        }
        case CMD_SET_SIGNAL_CFG: {
            // [0]=op, [1]=sourceMode, [2]=canBaud, [3]=canSilent, [4]=hasPinnedMac, [5..10]=clusterMac
            if (len < 11) break;
            _cfg->signals.sourceMode   = data[1];
            _cfg->signals.canBaud      = data[2];
            _cfg->signals.canSilent    = data[3] ? 1 : 0;
            _cfg->signals.hasPinnedMac = data[4] ? 1 : 0;
            memcpy(_cfg->signals.clusterMac, data + 5, 6);
            Storage.markSignalsDirty();
            CanBus.reconfigure(_cfg->signals);
            _clusterDropReq = true;
            break;
        }
        case CMD_SET_SIGNAL_RULE: {
            // [0]=op, [1]=slot(0..14), [2..]=SignalRule
            if (len < 2 + sizeof(SignalRule)) break;
            uint8_t slot = data[1];
            if (slot >= SIG_SLOT_COUNT) break;
            memcpy(&_cfg->signals.rules[slot], data + 2, sizeof(SignalRule));
            Storage.markSignalsDirty();
            break;
        }
        case CMD_PRESET_ACTION: {
            // [0]=op, [1]=action (0=load, 1=save, 2=delete), [2]=slot, [3..]=optional name
            if (len < 3) break;
            uint8_t act  = data[1];
            uint8_t slot = data[2];
            if (slot >= MAX_PRESETS) break;
            if (act == 0) {
                MasterLightingConfig loaded;
                if (Storage.loadPreset(slot, loaded)) {
                    _cfg->lighting = loaded;
                    _cfg->lighting.activePresetId = slot;
                    Leds.notifyConfigChanged();
                    Storage.markLightingDirty();
                    _syncRequested = true;
                }
            } else if (act == 1) {
                char nameBuf[20] = {0};
                size_t nLen = min<size_t>(18, len - 3);
                if (nLen > 0) memcpy(nameBuf, data + 3, nLen);
                else snprintf(nameBuf, sizeof(nameBuf), "Preset %u", slot + 1);
                _cfg->lighting.activePresetId = slot;
                Storage.savePreset(slot, nameBuf, _cfg->lighting);
                Storage.markLightingDirty();
                _syncRequested = true;
            } else if (act == 2) {
                Storage.deletePreset(slot);
                _syncRequested = true;
            }
            break;
        }
        case CMD_TEST_OVERRIDE: {
            if (len < 2) break;
            Signals.setTestOverride(data[1]);
            break;
        }
        case CMD_SET_SNIFFER: {
            if (len < 2) break;
            Signals.setSnifferMode(data[1]);
            break;
        }
        case CMD_REQUEST_SYNC: {
            _syncRequested = true;
            break;
        }
        case CMD_SYSTEM_ACTION: {
            if (len < 2) break;
            if (data[1] == 1) {
                Leds.triggerWelcome();
            } else if (data[1] == 2) {
                Storage.resetDefaults(*_cfg);
                Leds.notifyConfigChanged();
                CanBus.reconfigure(_cfg->signals);
                _clusterDropReq = true;
                _syncRequested = true;
            } else if (data[1] == 3) {
                ESP.restart();
            } else if (data[1] == 4) {
                // Phone-to-ESP32 bike handover: drop bridge mode & scan bike cluster immediately
                Signals.setBridgeActive(false);
                BleMgr.requestImmediateClusterScan();
            } else if (data[1] == 5) {
                // Phone Bridge dedicated mode: drop direct cluster client & clear bonds so ESP32 never steals TVSRTR310 from phone
                NimBLEDevice::deleteAllBonds();
                _clusterFound = false;
                _needPostAuthSetup = false;
                _hasPasskeyPending = false;
                Signals.setBridgeActive(true);
                _clusterDropReq = true;
                Serial.println("[TVS BLE] Phone Bridge mode locked -> direct ESP32 bike scan paused");
            }
            break;
        }
        case CMD_BRIDGE_FRAME: {
            if (len >= 20) {
                Signals.ingestBleFrame(data + 1, (len - 1 > 20) ? 20 : (len - 1), true);
            }
            break;
        }
        case CMD_BIKE_PASSKEY: {
            if (len < 5) break;
            uint32_t pin = (uint32_t)data[1] |
                           ((uint32_t)data[2] << 8) |
                           ((uint32_t)data[3] << 16) |
                           ((uint32_t)data[4] << 24);
            BleMgr.queuePasskeyInject(pin);
            break;
        }
        case CMD_SET_SECURITY: {
            // [0]=0x0E, [1]=lockMode(0..2), [2]=stealth(0/1), [3..8]=6B PIN, [9..24]=16B ownerKey
            if (len < 25) break;
            uint8_t mode = data[1];
            if (mode > SEC_OWNER_ONLY) break;
            bool stealthChanged = (_secCfg.stealthAdv != (data[2] ? 1 : 0));
            _secCfg.lockMode   = mode;
            _secCfg.stealthAdv = data[2] ? 1 : 0;
            memcpy(_secCfg.pinCode, data + 3, 6);
            _secCfg.pinCode[6] = '\0';
            _secCfg.pinCode[7] = '\0';
            memcpy(_secCfg.ownerKey, data + 9, 16);
            Storage.saveSecurity(_secCfg);
            _sessionAuthed = true;
            Signals.setSecurityStatus(_secCfg.lockMode, _secCfg.stealthAdv, 1, _sessionNonce);
            if (stealthChanged) {
                configureAdvertising(false);
            }
            Serial.printf("[SEC] Updated security mode=%u stealth=%u\n", _secCfg.lockMode, _secCfg.stealthAdv);
            break;
        }
        case CMD_SET_TEST_MODE: {
            if (len < 2) break;
            bool en = (data[1] != 0);
            Storage.saveTestMode(en);
            Signals.setTestPixelMode(en);
            Serial.printf("[TEST] GPIO 2 single-NeoPixel Test Mode = %d\n", en ? 1 : 0);
            break;
        }
        default: break;
    }
}

void BleManager::sendSyncChunks() {
    if (!_appConnected || !_cfg || !_sessionAuthed) return;

    // Packet 0x10: Lighting header + segments 0..1 (~55 bytes)
    {
        uint8_t buf[1 + 8 + 2 * sizeof(SegmentConfig)];
        buf[0] = 0x10;
        buf[1] = _cfg->lighting.powerOn;
        buf[2] = _cfg->lighting.brightness;
        buf[3] = _cfg->lighting.activePresetId;
        buf[4] = _cfg->lighting.segmentCount;
        buf[5] = _cfg->lighting.maxCurrentMa & 0xFF;
        buf[6] = (_cfg->lighting.maxCurrentMa >> 8) & 0xFF;
        buf[7] = _cfg->lighting.flipLH;
        buf[8] = _cfg->lighting.flipRH;
        memcpy(buf + 9, &_cfg->lighting.segments[0], 2 * sizeof(SegmentConfig));
        _pSyncChar->setValue(buf, sizeof(buf));
        _pSyncChar->notify();
        vTaskDelay(pdMS_TO_TICKS(15));
    }

    // Packet 0x11: Segments 2..3
    {
        uint8_t buf[1 + 2 * sizeof(SegmentConfig)];
        buf[0] = 0x11;
        memcpy(buf + 1, &_cfg->lighting.segments[2], 2 * sizeof(SegmentConfig));
        _pSyncChar->setValue(buf, sizeof(buf));
        _pSyncChar->notify();
        vTaskDelay(pdMS_TO_TICKS(15));
    }

    // Packet 0x12: EventConfig
    {
        uint8_t buf[1 + sizeof(EventConfig)];
        buf[0] = 0x12;
        memcpy(buf + 1, &_cfg->events, sizeof(EventConfig));
        _pSyncChar->setValue(buf, sizeof(buf));
        _pSyncChar->notify();
        vTaskDelay(pdMS_TO_TICKS(15));
    }

    // Packet 0x13: SignalConfig header + rules 0..7
    {
        uint8_t buf[1 + 10 + 8 * sizeof(SignalRule)];
        buf[0] = 0x13;
        buf[1] = _cfg->signals.sourceMode;
        buf[2] = _cfg->signals.canBaud;
        buf[3] = _cfg->signals.canSilent;
        buf[4] = _cfg->signals.hasPinnedMac;
        memcpy(buf + 5, _cfg->signals.clusterMac, 6);
        memcpy(buf + 11, &_cfg->signals.rules[0], 8 * sizeof(SignalRule));
        _pSyncChar->setValue(buf, sizeof(buf));
        _pSyncChar->notify();
        vTaskDelay(pdMS_TO_TICKS(15));
    }

    // Packet 0x14: Rules 8..14 + Preset Mask
    {
        uint8_t buf[1 + 7 * sizeof(SignalRule) + 2];
        buf[0] = 0x14;
        memcpy(buf + 1, &_cfg->signals.rules[8], 7 * sizeof(SignalRule));
        uint16_t pMask = Storage.getPresetMask();
        buf[1 + 7 * sizeof(SignalRule)]     = pMask & 0xFF;
        buf[1 + 7 * sizeof(SignalRule) + 1] = (pMask >> 8) & 0xFF;
        _pSyncChar->setValue(buf, sizeof(buf));
        _pSyncChar->notify();
    }
}

// ============================================================================
// BLE OTA Firmware Updater (APP_CHAR_OTA_UUID)
// ============================================================================
void BleManager::sendOtaAck(uint8_t cmd, uint8_t status, uint8_t progress) {
    uint8_t ack[3] = {cmd, status, progress};
    _pOtaChar->setValue(ack, sizeof(ack));
    _pOtaChar->notify();
}

void BleManager::handleOtaPacket(const uint8_t* data, size_t len) {
    if (len < 1) return;
    uint8_t cmd = data[0];
    if (!_sessionAuthed) {
        sendOtaAck(cmd, 9, 0);
        return;
    }

    if (cmd == 0x01) { // OTA_BEGIN: [1..4]=totalSize LE, [5..8]=crc32 LE
        if (len < 9) { sendOtaAck(0x01, 1, 0); return; }
        if (_otaActive) Update.abort();

        _otaTotalSize   = (uint32_t)data[1] | ((uint32_t)data[2] << 8) | ((uint32_t)data[3] << 16) | ((uint32_t)data[4] << 24);
        _otaExpectedCrc = (uint32_t)data[5] | ((uint32_t)data[6] << 8) | ((uint32_t)data[7] << 16) | ((uint32_t)data[8] << 24);
        _otaWritten     = 0;
        _otaRunningCrc  = 0;
        _otaLastPct     = 0;

        // Disconnect cluster client during OTA so BLE throughput is maxed
        if (_pClusterClient && _pClusterClient->isConnected()) {
            _pClusterClient->disconnect();
        }

        if (_otaTotalSize == 0 || !Update.begin(_otaTotalSize)) {
            _otaActive = false;
            sendOtaAck(0x01, 2, 0);
            return;
        }
        _otaActive = true;
        sendOtaAck(0x01, 0, 0);

    } else if (cmd == 0x02) { // OTA_DATA: [1..end]=raw firmware bytes
        if (!_otaActive || len < 2) return;
        const uint8_t* chunk = data + 1;
        size_t chunkLen = len - 1;
        size_t written = Update.write(const_cast<uint8_t*>(chunk), chunkLen);
        if (written != chunkLen) {
            Update.abort();
            _otaActive = false;
            sendOtaAck(0x02, 1, _otaLastPct);
            return;
        }
        _otaRunningCrc = crc32Update(_otaRunningCrc, chunk, chunkLen);
        _otaWritten += chunkLen;

        uint8_t pct = (uint8_t)min<uint32_t>(100, (_otaWritten * 100ULL) / _otaTotalSize);
        if (pct >= _otaLastPct + 2 || _otaWritten >= _otaTotalSize) {
            _otaLastPct = pct;
            sendOtaAck(0x02, 0, pct);
        }

    } else if (cmd == 0x03) { // OTA_END
        if (!_otaActive) { sendOtaAck(0x03, 1, 0); return; }
        bool crcOk = (_otaExpectedCrc == 0) || (_otaRunningCrc == _otaExpectedCrc);
        if (!crcOk || !Update.end(true)) {
            Update.abort();
            _otaActive = false;
            sendOtaAck(0x03, 2, _otaLastPct);
            return;
        }
        _otaActive = false;
        sendOtaAck(0x03, 0, 100);
        vTaskDelay(pdMS_TO_TICKS(500));
        ESP.restart();

    } else if (cmd == 0x04) { // OTA_ABORT
        if (_otaActive) {
            Update.abort();
            _otaActive = false;
        }
        sendOtaAck(0x04, 0, 0);
    }
}

// ============================================================================
// BLE Central Client — RTR 310 Cluster Connection & Keepalive
// ============================================================================
static inline uint8_t tvsWireChecksum(const uint8_t* f) {
    uint16_t sum = 0;
    for (int i = 0; i <= 17; ++i) sum += f[i];
    return (uint8_t)((255U - (sum & 0xFFU)) & 0xFFU);
}

void BleManager::handleClusterClient(uint32_t nowMs) {
    // Phone Bridge Only architecture (v1.4.0): ESP32 never hijacks TVSRTR310 directly from the phone.
    (void)nowMs;
    if (_pClusterClient && _pClusterClient->isConnected()) {
        _pClusterClient->disconnect();
    }
    if (NimBLEDevice::getNumBonds() > 0) {
        NimBLEDevice::deleteAllBonds();
    }
    return;
}

bool BleManager::connectToCluster() {
    if (!_pClusterClient) {
        _pClusterClient = NimBLEDevice::createClient();
        _pClusterClient->setClientCallbacks(&s_clusterClientCb, false);
        _pClusterClient->setConnectTimeout(4500);
    }

    _securityTriedForConn = false;
    _needPostAuthSetup = false;
    _hasPasskeyPending = false;
    _keepaliveSentCnt = 0;

    if (!_pClusterClient->connect(_clusterAddr, true, false, true)) {
        Signals.setClusterDiag(0, false);
        Serial.println("[TVS BLE] connect() failed");
        return false;
    }

    NimBLERemoteService* pSvc = _pClusterClient->getService(TVS_SERVICE_UUID);
    if (!pSvc) {
        const auto& services = _pClusterClient->getServices(true);
        for (NimBLERemoteService* s : services) {
            if (s && s->getCharacteristic(TVS_CHAR_WRITE_UUID) && s->getCharacteristic(TVS_CHAR_NOTIFY_UUID)) {
                pSvc = s;
                break;
            }
        }
    }

    if (!pSvc) {
        Serial.println("[TVS BLE] TVS UART service not found! Disconnecting.");
        Signals.setClusterDiag(8, false);
        _pClusterClient->disconnect();
        return false;
    }

    _pClusterWrite  = pSvc->getCharacteristic(TVS_CHAR_WRITE_UUID);
    _pClusterNotify = pSvc->getCharacteristic(TVS_CHAR_NOTIFY_UUID);

    if (!_pClusterWrite || !_pClusterNotify) {
        Serial.println("[TVS BLE] Write/Notify characteristics 5352/5354 missing.");
        Signals.setClusterDiag(8, false);
        _pClusterClient->disconnect();
        return false;
    }

    if (_hasPasskeyPending) {
        // Hold cleanly at diag=7 until user submits the TFT 6-digit passkey
        return true;
    }

    // If bonded from an earlier session, refresh link encryption before CCCD writes
    if (_pClusterClient->getConnInfo().isBonded() && !_pClusterClient->getConnInfo().isEncrypted()) {
        _securityTriedForConn = true;
        _needPostAuthSetup = true;
        Signals.setClusterDiag(3, false);
        _pClusterClient->secureConnection(true);
        return true;
    }

    if (_hasPasskeyPending) {
        return true;
    }
    return completeClusterSubscribeAndGreet();
}

bool BleManager::completeClusterSubscribeAndGreet() {
    if (!_pClusterClient || !_pClusterClient->isConnected() || !_pClusterNotify || !_pClusterWrite) {
        return false;
    }

    auto notifyCb = [](NimBLERemoteCharacteristic* pChr, uint8_t* pData, size_t len, bool isNotify) {
        if (!pData || len < 19) return;
        if ((pData[0] == 0x9B || pData[0] == 0x9A) &&
            (pData[1] == 0xF2 || (uint8_t)(pData[1] ^ TVS_XOR_KEY) == 0xF2)) {
            BleMgr.handleChallengeFrame(pData, len);
        }
        Signals.ingestBleFrame(pData, len, false);
    };

    bool subOk = false;
    if (_pClusterNotify->canNotify()) {
        subOk = _pClusterNotify->subscribe(true, notifyCb, true);
        if (!subOk) subOk = _pClusterNotify->subscribe(true, notifyCb, false);
    } else if (_pClusterNotify->canIndicate()) {
        subOk = _pClusterNotify->subscribe(false, notifyCb, true);
        if (!subOk) subOk = _pClusterNotify->subscribe(false, notifyCb, false);
    }

    if (!subOk) {
        Serial.println("[TVS BLE] CCCD subscribe failed; requesting pairing/encryption...");
        if (!_securityTriedForConn) {
            _securityTriedForConn = true;
            _needPostAuthSetup = true;
            Signals.setClusterDiag(3, false);
            _pClusterClient->secureConnection(true);
            return true;
        }
        _pClusterClient->disconnect();
        return false;
    }

    Signals.setClusterDiag(4, false);
    sendGreetingFrame(_keepaliveMode);
    sendKeepalive(_keepaliveMode);
    _lastKeepaliveMs = millis();
    Signals.setClusterDiag(5, false);
    Serial.printf("[TVS BLE] Subscribed + Keepalive sent (mode %u)\n", _keepaliveMode);
    return true;
}

bool BleManager::writeClusterFrame(const uint8_t* frame, size_t len) {
    NimBLERemoteCharacteristic* chr = _pClusterWrite;
    if (!chr || !_pClusterClient || !_pClusterClient->isConnected()) return false;
    bool tryNoRespFirst = _clusterWriteNoRespFirst && chr->canWriteNoResponse();
    if (!chr->canWrite()) tryNoRespFirst = true;

    bool ok = chr->writeValue(frame, len, !tryNoRespFirst);
    if (!ok) {
        // Re-check pointer after blocking writeValue in case onDisconnect cleared _pClusterWrite
        chr = _pClusterWrite;
        if (!chr || !_pClusterClient || !_pClusterClient->isConnected()) return false;
        bool altNoResp = !tryNoRespFirst;
        if ((altNoResp && chr->canWriteNoResponse()) || (!altNoResp && chr->canWrite())) {
            ok = chr->writeValue(frame, len, !altNoResp);
            if (ok) _clusterWriteNoRespFirst = altNoResp;
        }
    }
    return ok;
}

void BleManager::handleChallengeFrame(const uint8_t* raw, size_t len) {
    if (!raw || len < 19) return;

    uint8_t plain[20] = {0};
    uint8_t descr[20] = {0};
    size_t cpy = len > 20 ? 20 : len;
    memcpy(plain, raw, cpy);
    memcpy(descr, raw, cpy);
    for (size_t i = 2; i < 19 && i < cpy; ++i) descr[i] ^= TVS_XOR_KEY;

    bool plainChkOk = (plain[18] == tvsWireChecksum(plain));
    bool descrChkOk = (descr[18] == tvsWireChecksum(descr));
    bool useXor = descrChkOk || (!plainChkOk && (_keepaliveMode == 0 || _keepaliveMode == 2));
    const uint8_t* challenge = useXor ? descr : plain;

    static const uint8_t TVS_AES_KEY[16] = {
        0x7A, 0xA3, 0x20, 0x4D, 0x16, 0x1D, 0xB5, 0x25,
        0xF4, 0xEB, 0x20, 0x4F, 0xBC, 0xD7, 0x3D, 0xD4
    };

    uint8_t iv[16];
    uint8_t ctr[16];
    uint8_t streamBlk[16] = {0};
    uint8_t cipherOut[16] = {0};
    memcpy(iv, challenge + 2, 16);
    memcpy(ctr, iv, 16);

    mbedtls_aes_context aes;
    mbedtls_aes_init(&aes);
    mbedtls_aes_setkey_enc(&aes, TVS_AES_KEY, 128);
    size_t ncOff = 0;
    mbedtls_aes_crypt_ctr(&aes, 16, &ncOff, ctr, streamBlk, iv, cipherOut);
    mbedtls_aes_free(&aes);

    uint8_t resp[20] = {0};
    resp[0] = 0x9A;
    resp[1] = 0xF1;
    memcpy(resp + 2, cipherOut, 16);
    bool useChk = plainChkOk || descrChkOk || (_keepaliveMode == 0 || _keepaliveMode == 1);
    resp[18] = useChk ? tvsWireChecksum(resp) : 0x00;
    resp[19] = 0xFF;
    if (useXor) {
        for (int i = 2; i <= 18; ++i) resp[i] ^= TVS_XOR_KEY;
    }
    writeClusterFrame(resp, sizeof(resp));
    Serial.printf("[TVS BLE] Responded to 0x%02X challenge (xor=%d)\n", raw[0], useXor ? 1 : 0);
}

void BleManager::sendGreetingFrame(uint8_t mode) {
    uint8_t frame[20] = {0};
    frame[0]  = 0x5B;
    frame[1]  = 0x52;
    const char* tag = "RTR310";
    for (int i = 0; i < 6; ++i) frame[2 + i] = (uint8_t)tag[i];
    frame[19] = 0xFF;

    bool useChk = (mode == 0 || mode == 1);
    bool useXor = (mode == 0 || mode == 2);
    frame[18] = useChk ? tvsWireChecksum(frame) : 0x00;
    if (useXor) {
        for (int i = 2; i <= 18; ++i) frame[i] ^= TVS_XOR_KEY;
    }
    writeClusterFrame(frame, sizeof(frame));
}

void BleManager::sendKeepalive(uint8_t mode) {
    if (!_pClusterWrite || !_pClusterClient || !_pClusterClient->isConnected()) return;

    // RTR 310 / TVS SmartXonnect 0x5B 0x4A 20-byte keepalive driving BT + Battery + Network + Clock icons
    uint8_t frame[20] = {0};
    frame[0]  = 0x5B;
    frame[1]  = 0x4A;
    frame[2]  = 0x44; // Signal 4 bars | Battery 4 bars
    frame[3]  = 0x00;
    frame[4]  = 0x00;
    frame[5]  = 0x02; // Active link state
    frame[6]  = 0x0C; // 12h
    frame[7]  = 0x00; // min
    frame[8]  = (uint8_t)((millis() / 1000UL) % 60UL);
    frame[9]  = 0x00; // AM
    frame[10] = 0x00;
    frame[11] = 0x04; // 4G network indicator
    frame[12] = 0x03; // day
    frame[13] = 0x0C; // month
    frame[14] = 0x1A; // year 26
    frame[19] = 0xFF;

    bool useChk = (mode == 0 || mode == 1);
    bool useXor = (mode == 0 || mode == 2);
    frame[18] = useChk ? tvsWireChecksum(frame) : 0x00;
    if (useXor) {
        for (int i = 2; i <= 18; ++i) frame[i] ^= TVS_XOR_KEY;
    }

    writeClusterFrame(frame, sizeof(frame));
}
