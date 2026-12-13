#pragma once

#include "AppConfig.h"
#include <freertos/FreeRTOS.h>
#include <freertos/queue.h>

struct UsbCanLogFrame {
    uint32_t tsMs;
    uint32_t id;
    uint8_t  dlc;
    uint8_t  extd;
    uint8_t  data[8];
};

class CanDriver {
public:
    void begin(const SignalConfig& cfg);
    void reconfigure(const SignalConfig& cfg);
    void stop();
    bool isRunning() const { return _running; }

    void setUsbDumpMode(uint8_t mode); // 0=Off, 1=Diff/Changes, 2=Raw All
    uint8_t getUsbDumpMode() const { return _usbDumpMode; }
    void processUsbSerial();
    void printStats();

private:
    static void rxTaskEntry(void* arg);
    void rxLoop();
    bool startTwai(const SignalConfig& cfg);
    void enqueueUsbFrame(uint32_t id, const uint8_t* data, uint8_t dlc, bool extd, uint32_t nowMs);

    volatile bool    _running     = false;
    volatile bool    _restarting  = false;
    volatile uint8_t _usbDumpMode = 0;
    volatile uint32_t _usbDropCount = 0;
    SignalConfig     _activeCfg{};
    TaskHandle_t     _taskHandle  = nullptr;
    QueueHandle_t    _usbQueue    = nullptr;
    UsbCanLogFrame   _usbDiffCache[48]{};
    bool             _usbDiffUsed[48]{};
    uint32_t         _usbDiffEpoch = 0;
    uint32_t         _localUsbDiffEpoch = 0;
};

extern CanDriver CanBus;
