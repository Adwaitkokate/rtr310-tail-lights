#pragma once

#include "AppConfig.h"

class StorageManager {
public:
    void begin(FullConfig& cfg);
    void resetDefaults(FullConfig& cfg);

    void loadSecurity(SecurityConfig& sec);
    void saveSecurity(const SecurityConfig& sec);
    void resetSecurity(SecurityConfig& sec);

    bool loadTestMode();
    void saveTestMode(bool enabled);

    void markLightingDirty();
    void markEventsDirty();
    void markSignalsDirty();
    void processPendingSaves(const FullConfig& cfg);

    bool savePreset(uint8_t slot, const char* name, const MasterLightingConfig& lighting);
    bool loadPreset(uint8_t slot, MasterLightingConfig& outLighting);
    bool deletePreset(uint8_t slot);
    String getPresetName(uint8_t slot);
    uint16_t getPresetMask();

private:
    void initDefaultConfig(FullConfig& cfg);

    volatile bool     _dirty       = false;
    volatile uint32_t _lastDirtyMs = 0;
};

extern StorageManager Storage;
