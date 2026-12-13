#include "AppConfig.h"
#include "StorageManager.h"
#include "SignalEngine.h"
#include "CanDriver.h"
#include "LedEngine.h"
#include "BleManager.h"

FullConfig gConfig;

void setup() {
    Serial.begin(115200);
    Storage.begin(gConfig);
    Signals.begin(&gConfig);
    CanBus.begin(gConfig.signals);
    Leds.begin(&gConfig);
    BleMgr.begin(&gConfig);

    Serial.printf("[RTR310] TailLight FW v%u.%u.%u booted. Free heap: %u B\n",
                  FW_VER_MAJOR, FW_VER_MINOR, FW_VER_PATCH, ESP.getFreeHeap());
}

static void handleSerialCommand(String cmd) {
    cmd.trim();
    cmd.toUpperCase();
    if (cmd.length() == 0) return;

    if (cmd == "RAW 1" || cmd == "RAW") {
        CanBus.setUsbDumpMode(2);
    } else if (cmd == "DIFF 1" || cmd == "DIFF") {
        CanBus.setUsbDumpMode(1);
    } else if (cmd == "OFF" || cmd == "RAW 0" || cmd == "DIFF 0") {
        CanBus.setUsbDumpMode(0);
        Signals.setUsbBleDump(false);
    } else if (cmd == "BLE 1" || cmd == "BLE") {
        Signals.setUsbBleDump(true);
    } else if (cmd == "BLE 0") {
        Signals.setUsbBleDump(false);
    } else if (cmd == "BLESTAT") {
        Signals.printBleStats();
    } else if (cmd == "BONDS") {
        Serial.printf("BONDS,%d\n", NimBLEDevice::getNumBonds());
    } else if (cmd == "CLEARBONDS") {
        NimBLEDevice::deleteAllBonds();
        Serial.printf("BONDS,%d\n", NimBLEDevice::getNumBonds());
    } else if (cmd == "SCAN") {
        BleMgr.requestImmediateClusterScan();
        Signals.printBleStats();
    } else if (cmd.startsWith("PIN ")) {
        uint32_t pin = (uint32_t)cmd.substring(4).toInt();
        BleMgr.queuePasskeyInject(pin);
        Serial.printf("[BLE] Queued passkey %06lu\n", (unsigned long)pin);
    } else if (cmd == "STATS") {
        CanBus.printStats();
    } else if (cmd == "FAST 1") {
        Serial.println("[USB] Switching to 921600 baud");
        Serial.flush();
        Serial.updateBaudRate(921600);
    } else if (cmd == "FAST 0") {
        Serial.println("[USB] Switching to 115200 baud");
        Serial.flush();
        Serial.updateBaudRate(115200);
    } else if (cmd == "BAUD 250" || cmd == "BAUD 500" || cmd == "BAUD 1000") {
        gConfig.signals.sourceMode = SRC_CAN_PAL;
        gConfig.signals.canSilent  = 1;
        if (cmd == "BAUD 250") gConfig.signals.canBaud = CAN_BAUD_250K;
        else if (cmd == "BAUD 1000") gConfig.signals.canBaud = CAN_BAUD_1000K;
        else gConfig.signals.canBaud = CAN_BAUD_500K;
        CanBus.reconfigure(gConfig.signals);
        Storage.markSignalsDirty();
        CanBus.printStats();
    }
}

void loop() {
    while (Serial.available() > 0) {
        String line = Serial.readStringUntil('\n');
        handleSerialCommand(line);
    }
    CanBus.processUsbSerial();
    Signals.processUsbBle();
    Storage.processPendingSaves(gConfig);
    if (CanBus.getUsbDumpMode() != 0 || Signals.isUsbBleDump()) {
        vTaskDelay(pdMS_TO_TICKS(2));
    } else {
        vTaskDelay(pdMS_TO_TICKS(50));
    }
}
