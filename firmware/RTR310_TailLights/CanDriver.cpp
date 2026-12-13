#include "CanDriver.h"
#include "SignalEngine.h"
#include "StorageManager.h"
#include <driver/twai.h>
#include <string.h>

CanDriver CanBus;

void CanDriver::begin(const SignalConfig& cfg) {
    pinMode(PIN_CAN_SLNT, OUTPUT);
    if (!_usbQueue) {
        _usbQueue = xQueueCreate(256, sizeof(UsbCanLogFrame));
    }
    _activeCfg = cfg;
    if (cfg.sourceMode == SRC_CAN_PAL || cfg.sourceMode == SRC_AUTO) {
        startTwai(cfg);
    } else {
        digitalWrite(PIN_CAN_SLNT, HIGH);
    }

    if (!_taskHandle) {
        // Pin high-priority CAN RX task to Core 1 so BLE/Core 0 never preempts it
        xTaskCreatePinnedToCore(rxTaskEntry, "TaskCanRx", 4096, this, 5, &_taskHandle, 1);
    }
}

bool CanDriver::startTwai(const SignalConfig& cfg) {
    digitalWrite(PIN_CAN_SLNT, cfg.canSilent ? HIGH : LOW);

    twai_mode_t mode = cfg.canSilent ? TWAI_MODE_LISTEN_ONLY : TWAI_MODE_NORMAL;
    twai_general_config_t g_config = TWAI_GENERAL_CONFIG_DEFAULT(
        (gpio_num_t)PIN_CAN_TX, (gpio_num_t)PIN_CAN_RX, mode
    );
    g_config.rx_queue_len = 256; // Deep hardware ISR buffer for zero CAN frame drops
    g_config.tx_queue_len = 2;

    twai_timing_config_t t_config;
    switch (cfg.canBaud) {
        case CAN_BAUD_250K:  t_config = TWAI_TIMING_CONFIG_250KBITS(); break;
        case CAN_BAUD_1000K: t_config = TWAI_TIMING_CONFIG_1MBITS();   break;
        case CAN_BAUD_500K:
        default:             t_config = TWAI_TIMING_CONFIG_500KBITS(); break;
    }

    twai_filter_config_t f_config = TWAI_FILTER_CONFIG_ACCEPT_ALL();

    if (twai_driver_install(&g_config, &t_config, &f_config) != ESP_OK) {
        _running = false;
        return false;
    }
    if (twai_start() != ESP_OK) {
        twai_driver_uninstall();
        _running = false;
        return false;
    }
    _running = true;
    return true;
}

void CanDriver::stop() {
    if (_running) {
        _running = false;
        twai_stop();
        twai_driver_uninstall();
    }
    digitalWrite(PIN_CAN_SLNT, HIGH);
}

void CanDriver::reconfigure(const SignalConfig& cfg) {
    _restarting = true;
    vTaskDelay(pdMS_TO_TICKS(60));
    stop();
    _activeCfg = cfg;
    if (cfg.sourceMode == SRC_CAN_PAL || cfg.sourceMode == SRC_AUTO) {
        startTwai(cfg);
    }
    _restarting = false;
}

void CanDriver::rxTaskEntry(void* arg) {
    static_cast<CanDriver*>(arg)->rxLoop();
}

void CanDriver::rxLoop() {
    twai_message_t msg;
    uint32_t lastRecoverMs = 0;

    for (;;) {
        if (!_running || _restarting) {
            vTaskDelay(pdMS_TO_TICKS(50));
            continue;
        }

        esp_err_t res = twai_receive(&msg, pdMS_TO_TICKS(40));
        if (res == ESP_OK) {
            if (!msg.rtr && msg.data_length_code > 0) {
                Signals.ingestCanFrame(msg.identifier, msg.data, msg.data_length_code);
                if (_usbDumpMode != 0) {
                    enqueueUsbFrame(msg.identifier, msg.data, msg.data_length_code, msg.extd != 0, millis());
                }
            }
            // Drain any additional queued frames immediately
            while (_running && twai_receive(&msg, 0) == ESP_OK) {
                if (!msg.rtr && msg.data_length_code > 0) {
                    Signals.ingestCanFrame(msg.identifier, msg.data, msg.data_length_code);
                    if (_usbDumpMode != 0) {
                        enqueueUsbFrame(msg.identifier, msg.data, msg.data_length_code, msg.extd != 0, millis());
                    }
                }
            }
        } else {
            uint32_t now = millis();
            if (now - lastRecoverMs > 2000) {
                lastRecoverMs = now;
                twai_status_info_t info;
                if (twai_get_status_info(&info) == ESP_OK && info.state == TWAI_STATE_BUS_OFF) {
                    twai_initiate_recovery();
                }
            }
        }
    }
}

void CanDriver::setUsbDumpMode(uint8_t mode) {
    _usbDumpMode = mode;
    _usbDropCount = 0;
    _usbDiffEpoch++;
    if (_usbQueue) {
        xQueueReset(_usbQueue);
    }
    Serial.printf("[CANUSB] mode=%u running=%d baud=%u silent=%u\n",
                  mode, _running ? 1 : 0, _activeCfg.canBaud, _activeCfg.canSilent);
}

void CanDriver::enqueueUsbFrame(uint32_t id, const uint8_t* data, uint8_t dlc, bool extd, uint32_t nowMs) {
    if (!_usbQueue) return;
    uint8_t copyLen = (dlc > 8) ? 8 : dlc;

    if (_usbDumpMode == 1) {
        if (_localUsbDiffEpoch != _usbDiffEpoch) {
            memset(_usbDiffUsed, 0, sizeof(_usbDiffUsed));
            _localUsbDiffEpoch = _usbDiffEpoch;
        }
        int foundIdx = -1;
        int freeIdx = -1;
        for (int i = 0; i < 48; ++i) {
            if (_usbDiffUsed[i] && _usbDiffCache[i].id == id && _usbDiffCache[i].extd == (extd ? 1 : 0)) {
                foundIdx = i;
                break;
            }
            if (freeIdx < 0 && !_usbDiffUsed[i]) freeIdx = i;
        }
        int idx = (foundIdx >= 0) ? foundIdx : freeIdx;
        if (idx >= 0) {
            bool changed = (foundIdx < 0) ||
                           (_usbDiffCache[idx].dlc != copyLen) ||
                           (memcmp(_usbDiffCache[idx].data, data, copyLen) != 0);
            if (!changed) return;
            _usbDiffUsed[idx] = true;
            _usbDiffCache[idx].id = id;
            _usbDiffCache[idx].extd = extd ? 1 : 0;
            _usbDiffCache[idx].dlc = copyLen;
            memset(_usbDiffCache[idx].data, 0, 8);
            memcpy(_usbDiffCache[idx].data, data, copyLen);
        }
    }

    UsbCanLogFrame f{};
    f.tsMs = nowMs;
    f.id   = id;
    f.dlc  = copyLen;
    f.extd = extd ? 1 : 0;
    memcpy(f.data, data, copyLen);
    if (xQueueSend(_usbQueue, &f, 0) != pdTRUE) {
        _usbDropCount++;
    }
}

void CanDriver::printStats() {
    twai_status_info_t info{};
    uint32_t missed = 0, overrun = 0, rxErr = 0, st = 0;
    if (_running && twai_get_status_info(&info) == ESP_OK) {
        missed  = info.rx_missed_count;
        overrun = info.rx_overrun_count;
        rxErr   = info.rx_error_counter;
        st      = (uint32_t)info.state;
    }
    Serial.printf("STAT,%lu,%lu,%lu,%lu,%u,%u\n",
                  (unsigned long)missed,
                  (unsigned long)overrun,
                  (unsigned long)rxErr,
                  (unsigned long)_usbDropCount,
                  _activeCfg.canBaud,
                  (unsigned)st);
}

void CanDriver::processUsbSerial() {
    if (_usbQueue && _usbDumpMode != 0) {
        UsbCanLogFrame f;
        uint16_t count = 0;
        while (count < 64 && xQueueReceive(_usbQueue, &f, 0) == pdTRUE) {
            Serial.printf("C,%lu,%u,%lX,%u,",
                          (unsigned long)f.tsMs,
                          (unsigned)f.extd,
                          (unsigned long)f.id,
                          (unsigned)f.dlc);
            for (uint8_t i = 0; i < f.dlc; ++i) {
                Serial.printf("%02X", f.data[i]);
            }
            Serial.print('\n');
            count++;
        }
    }
}
