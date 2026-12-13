#include "StorageManager.h"
#include <Preferences.h>
#include <string.h>

StorageManager Storage;

static Preferences prefs;
static const char* NVS_NS = "rtr310led";

void StorageManager::initDefaultConfig(FullConfig& cfg) {
    memset(&cfg, 0, sizeof(FullConfig));
    cfg.magic   = CONFIG_MAGIC;
    cfg.version = 1;

    cfg.lighting.powerOn        = 1;
    cfg.lighting.brightness     = 190;
    cfg.lighting.activePresetId = 0;
    cfg.lighting.segmentCount   = 1;
    cfg.lighting.maxCurrentMa   = 1800;
    cfg.lighting.flipLH         = 0;
    cfg.lighting.flipRH         = 0;

    for (uint8_t i = 0; i < MAX_SEGMENTS; ++i) {
        SegmentConfig& s = cfg.lighting.segments[i];
        s.enabled     = (i == 0) ? 1 : 0;
        s.start       = 0;
        s.stop        = LEDS_PER_SIDE;
        s.stripTarget = STRIP_BOTH_MIRROR;
        s.effectId    = FX_CYBER_SWEEP;
        s.paletteId   = PAL_CYBERPUNK;
        s.speed       = 145;
        s.intensity   = 160;
        s.brightness  = 255;
        s.direction   = 0;
        s.color1      = 0xFF007F;
        s.color2      = 0x00E5FF;
        s.color3      = 0x120024;
    }

    cfg.events.brakeStyle       = BRAKE_F1_STROBE;
    cfg.events.brakeBrightness  = 255;
    cfg.events.brakeColor       = 0xFF0000;
    cfg.events.turnStyle        = TURN_SEQUENTIAL;
    cfg.events.turnSpeed        = 195;
    cfg.events.turnBrightness   = 255;
    cfg.events.turnColor        = 0xFF6A00;
    cfg.events.brakeTurnSplit   = 1;
    cfg.events.hazardStyle      = HAZARD_SEQUENTIAL;
    cfg.events.rideSafeEnabled  = 1;
    cfg.events.rideSafeMode     = 0;
    cfg.events.rideSafeSpeedKph = 3;
    cfg.events.welcomeStyle     = WELCOME_RTR_WAKEUP;
    cfg.events.indicatorHoldMs  = 750;

    cfg.signals.sourceMode   = SRC_BLE_CLUSTER;
    cfg.signals.canBaud      = CAN_BAUD_500K;
    cfg.signals.canSilent    = 1;
    cfg.signals.hasPinnedMac = 0;

    cfg.signals.rules[SIG_BLE_RIGHT_IND]   = {1, 12, 0xFF, 0x01, 0, 0x11};
    cfg.signals.rules[SIG_BLE_LEFT_IND]    = {1, 12, 0xFF, 0x02, 0, 0x11};
    cfg.signals.rules[SIG_BLE_HAZARD]      = {1, 12, 0xFF, 0x03, 0, 0x11};
    cfg.signals.rules[SIG_BLE_SIDE_STAND]  = {1,  3, 0x40, 0x40, 0, 0x11}; // 5A 11 byte 3 bit 0x40
    cfg.signals.rules[SIG_BLE_FRONT_BRAKE] = {1,  3, 0x02, 0x02, 0, 0x11}; // 5A 11 byte 3 bit 0x02 (Front/Rear shared)
    cfg.signals.rules[SIG_BLE_REAR_BRAKE]  = {1,  3, 0x02, 0x02, 0, 0x11}; // 5A 11 byte 3 bit 0x02 (Front/Rear shared)
    cfg.signals.rules[SIG_BLE_KILL_SW]     = {1,  3, 0x80, 0x80, 0, 0x11}; // 5A 11 byte 3 bit 0x80

    for (uint8_t s = SIG_CAN_FRONT_BRAKE; s < SIG_SLOT_COUNT; ++s) {
        cfg.signals.rules[s] = {0, 0, 0x00, 0x00, 0, 0x000};
    }
    // Verified TVS Apache RTR 310 OBD-II CAN rules (500 kbps, 100 Hz)
    cfg.signals.rules[SIG_CAN_FRONT_BRAKE] = {1, 2, 0x03, 0x01, 0, 0x170}; // ABS Front Brake lever
    cfg.signals.rules[SIG_CAN_REAR_BRAKE]  = {1, 1, 0x30, 0x10, 0, 0x120}; // Master Brake (Front + Rear)
}

void StorageManager::begin(FullConfig& cfg) {
    prefs.begin(NVS_NS, false);
    size_t len = prefs.getBytesLength("cfg");
    if (len == sizeof(FullConfig)) {
        FullConfig tmp;
        prefs.getBytes("cfg", &tmp, sizeof(FullConfig));
        if (tmp.magic == CONFIG_MAGIC && tmp.version == 1) {
            cfg = tmp;
            bool migrated = false;
            if (!cfg.signals.rules[SIG_CAN_FRONT_BRAKE].enabled &&
                cfg.signals.rules[SIG_CAN_FRONT_BRAKE].frameId == 0 &&
                !cfg.signals.rules[SIG_CAN_REAR_BRAKE].enabled &&
                cfg.signals.rules[SIG_CAN_REAR_BRAKE].frameId == 0) {
                cfg.signals.rules[SIG_CAN_FRONT_BRAKE] = {1, 2, 0x03, 0x01, 0, 0x170};
                cfg.signals.rules[SIG_CAN_REAR_BRAKE]  = {1, 1, 0x30, 0x10, 0, 0x120};
                migrated = true;
            }
            if (prefs.getUChar("pb14", 0) == 0) {
                cfg.signals.sourceMode = SRC_BLE_CLUSTER;
                prefs.putUChar("ble1", 1);
                prefs.putUChar("pb14", 1);
                migrated = true;
            }
            // Verified RTR 310 5A 11 switch map: 0x02 brake (shared), 0x40 side stand, 0x80 kill, byte 12 indicators
            if (prefs.getUChar("pb15", 0) == 0) {
                cfg.signals.sourceMode = SRC_BLE_CLUSTER;
                cfg.signals.rules[SIG_BLE_FRONT_BRAKE] = {1,  3, 0x02, 0x02, 0, 0x11};
                cfg.signals.rules[SIG_BLE_REAR_BRAKE]  = {1,  3, 0x02, 0x02, 0, 0x11};
                cfg.signals.rules[SIG_BLE_LEFT_IND]    = {1, 12, 0xFF, 0x02, 0, 0x11};
                cfg.signals.rules[SIG_BLE_RIGHT_IND]   = {1, 12, 0xFF, 0x01, 0, 0x11};
                cfg.signals.rules[SIG_BLE_HAZARD]      = {1, 12, 0xFF, 0x03, 0, 0x11};
                cfg.signals.rules[SIG_BLE_SIDE_STAND]  = {1,  3, 0x40, 0x40, 0, 0x11};
                cfg.signals.rules[SIG_BLE_KILL_SW]     = {1,  3, 0x80, 0x80, 0, 0x11};
                prefs.putUChar("pb15", 1);
                migrated = true;
            }
            if (migrated) {
                prefs.putBytes("cfg", &cfg, sizeof(FullConfig));
            }
            return;
        }
    }
    initDefaultConfig(cfg);
    prefs.putUChar("ble1", 1);
    prefs.putUChar("pb14", 1);
    prefs.putUChar("pb15", 1);
    prefs.putBytes("cfg", &cfg, sizeof(FullConfig));
}

void StorageManager::resetDefaults(FullConfig& cfg) {
    SecurityConfig secBackup{};
    loadSecurity(secBackup);
    initDefaultConfig(cfg);
    _dirty = false;
    prefs.clear();
    prefs.putBytes("cfg", &cfg, sizeof(FullConfig));
    saveSecurity(secBackup);
}

void StorageManager::markLightingDirty() {
    _lastDirtyMs = millis();
    _dirty = true;
}

void StorageManager::markEventsDirty() {
    _lastDirtyMs = millis();
    _dirty = true;
}

void StorageManager::markSignalsDirty() {
    _lastDirtyMs = millis();
    _dirty = true;
}

void StorageManager::processPendingSaves(const FullConfig& cfg) {
    if (!_dirty) return;
    if ((millis() - _lastDirtyMs) < 900) return;
    _dirty = false;
    prefs.putBytes("cfg", &cfg, sizeof(FullConfig));
}

bool StorageManager::savePreset(uint8_t slot, const char* name, const MasterLightingConfig& lighting) {
    if (slot >= MAX_PRESETS) return false;
    char key[16];
    snprintf(key, sizeof(key), "p%u", slot);
    prefs.putBytes(key, &lighting, sizeof(MasterLightingConfig));
    snprintf(key, sizeof(key), "pn%u", slot);
    prefs.putString(key, name ? name : "Preset");
    uint16_t mask = prefs.getUShort("pmask", 0);
    mask |= (1u << slot);
    prefs.putUShort("pmask", mask);
    return true;
}

bool StorageManager::loadPreset(uint8_t slot, MasterLightingConfig& outLighting) {
    if (slot >= MAX_PRESETS) return false;
    char key[16];
    snprintf(key, sizeof(key), "p%u", slot);
    if (prefs.getBytesLength(key) != sizeof(MasterLightingConfig)) return false;
    prefs.getBytes(key, &outLighting, sizeof(MasterLightingConfig));
    return true;
}

bool StorageManager::deletePreset(uint8_t slot) {
    if (slot >= MAX_PRESETS) return false;
    char key[16];
    snprintf(key, sizeof(key), "p%u", slot);
    prefs.remove(key);
    snprintf(key, sizeof(key), "pn%u", slot);
    prefs.remove(key);
    uint16_t mask = prefs.getUShort("pmask", 0);
    mask &= ~(1u << slot);
    prefs.putUShort("pmask", mask);
    return true;
}

String StorageManager::getPresetName(uint8_t slot) {
    if (slot >= MAX_PRESETS) return "";
    char key[16];
    snprintf(key, sizeof(key), "pn%u", slot);
    return prefs.getString(key, "");
}

uint16_t StorageManager::getPresetMask() {
    return prefs.getUShort("pmask", 0);
}

void StorageManager::loadSecurity(SecurityConfig& sec) {
    if (prefs.getBytesLength("sec") == sizeof(SecurityConfig)) {
        SecurityConfig tmp{};
        prefs.getBytes("sec", &tmp, sizeof(SecurityConfig));
        if (tmp.magic == SEC_MAGIC && tmp.lockMode <= SEC_OWNER_ONLY) {
            sec = tmp;
            return;
        }
    }
    resetSecurity(sec);
}

void StorageManager::saveSecurity(const SecurityConfig& sec) {
    SecurityConfig tmp = sec;
    tmp.magic = SEC_MAGIC;
    prefs.putBytes("sec", &tmp, sizeof(SecurityConfig));
}

void StorageManager::resetSecurity(SecurityConfig& sec) {
    memset(&sec, 0, sizeof(SecurityConfig));
    sec.magic    = SEC_MAGIC;
    sec.lockMode = SEC_OPEN;
    sec.stealthAdv = 0;
    memcpy(sec.pinCode, "000000", 7);
    prefs.putBytes("sec", &sec, sizeof(SecurityConfig));
}

bool StorageManager::loadTestMode() {
    // Default ON until explicitly turned off in app so single GPIO 2 NeoPixel reacts out of the box
    return prefs.getUChar("tmode", 1) != 0;
}

void StorageManager::saveTestMode(bool enabled) {
    prefs.putUChar("tmode", enabled ? 1 : 0);
}
