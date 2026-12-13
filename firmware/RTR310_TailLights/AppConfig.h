#pragma once

#include <Arduino.h>
#include <stdint.h>

// ============================================================================
// Hardware Configuration (NodeMCU ESP32 / ESP-WROOM-32)
// ============================================================================
constexpr uint8_t PIN_LED_LH     = 18; // Left 17-LED WS2812B strip (RMT)
constexpr uint8_t PIN_LED_RH     = 19; // Right 17-LED WS2812B strip (RMT)
constexpr uint8_t PIN_CAN_TX     = 21; // Adafruit CAN Pal TX -> TWAI TX
constexpr uint8_t PIN_CAN_RX     = 22; // Adafruit CAN Pal RX -> TWAI RX
constexpr uint8_t PIN_CAN_SLNT   = 23; // Adafruit CAN Pal SLNT (HIGH = Silent/Listen-Only)
constexpr uint8_t PIN_STATUS_LED = 2;  // Onboard NodeMCU-32S blue LED (BLE connection indicator)
constexpr uint8_t PIN_BOOT_BTN   = 0;  // NodeMCU-32S BOOT button (hold 4s to reset security lock)

constexpr uint8_t LEDS_PER_SIDE = 17;
constexpr uint8_t MAX_SEGMENTS  = 4;
constexpr uint8_t MAX_PRESETS   = 16;

constexpr uint8_t FW_VER_MAJOR  = 1;
constexpr uint8_t FW_VER_MINOR  = 4;
constexpr uint8_t FW_VER_PATCH  = 1;
constexpr uint32_t CONFIG_MAGIC = 0x52543332UL; // "RT32"
constexpr uint32_t SEC_MAGIC    = 0x53454331UL; // "SEC1"

// ============================================================================
// BLE GATT UUIDs — Android App <-> ESP32
// ============================================================================
constexpr const char* APP_DEVICE_NAME       = "RTR310-TailLED";
constexpr const char* APP_SERVICE_UUID      = "72743331-0001-4000-8000-00805f9b34fb";
constexpr const char* APP_CHAR_CMD_UUID     = "72743331-0002-4000-8000-00805f9b34fb";
constexpr const char* APP_CHAR_STATUS_UUID  = "72743331-0003-4000-8000-00805f9b34fb";
constexpr const char* APP_CHAR_SNIFF_UUID   = "72743331-0004-4000-8000-00805f9b34fb";
constexpr const char* APP_CHAR_OTA_UUID     = "72743331-0005-4000-8000-00805f9b34fb";
constexpr const char* APP_CHAR_SYNC_UUID    = "72743331-0006-4000-8000-00805f9b34fb";

// ============================================================================
// TVS Apache RTR 310 Cluster BLE GATT UUIDs (SmartXonnect / Bikenet protocol)
// ============================================================================
constexpr const char* DEFAULT_BIKE_BLE_NAME = "TVSRTR310FIB0737";
constexpr const char* TVS_SERVICE_UUID      = "5456534D-5647-5341-5342-454E544F5251"; // "TVSMVGSASBENTORQ"
constexpr const char* TVS_CHAR_WRITE_UUID   = "00005352-0000-1000-8000-00805f9b34fb"; // "SR"
constexpr const char* TVS_CHAR_NOTIFY_UUID  = "00005354-0000-1000-8000-00805f9b34fb"; // "ST"
constexpr uint8_t     TVS_XOR_KEY           = 0xEA;

// ============================================================================
// Enums & Constants
// ============================================================================
enum SignalSourceMode : uint8_t {
    SRC_AUTO        = 0, // Prefer CAN if active, else BLE cluster
    SRC_BLE_CLUSTER = 1, // RTR 310 Cluster BLE only
    SRC_CAN_PAL     = 2, // Adafruit CAN Pal (OBD) only
    SRC_DEMO        = 3  // Bench / Show mode (manual test signals only)
};

enum SnifferMode : uint8_t {
    SNIFF_OFF     = 0,
    SNIFF_BLE_RAW = 1,
    SNIFF_CAN_RAW = 2
};

enum CanBaudRate : uint8_t {
    CAN_BAUD_250K  = 0,
    CAN_BAUD_500K  = 1,
    CAN_BAUD_1000K = 2
};

enum BrakeStyle : uint8_t {
    BRAKE_SOLID        = 0,
    BRAKE_F1_STROBE    = 1, // 4 rapid flashes then solid red
    BRAKE_PULSE        = 2,
    BRAKE_CENTER_SLAM  = 3
};

enum TurnStyle : uint8_t {
    TURN_SEQUENTIAL = 0,
    TURN_SOLID      = 1,
    TURN_DUAL_CHASE = 2,
    TURN_WIPE       = 3
};

enum HazardStyle : uint8_t {
    HAZARD_SEQUENTIAL = 0,
    HAZARD_FLASH      = 1,
    HAZARD_CENTER_OUT = 2
};

enum WelcomeStyle : uint8_t {
    WELCOME_OFF        = 0,
    WELCOME_KNIGHT     = 1,
    WELCOME_RTR_WAKEUP = 2,
    WELCOME_RAINBOW    = 3
};

enum StripTarget : uint8_t {
    STRIP_BOTH_MIRROR = 0, // Apply start..stop identically to LH & RH
    STRIP_LH_ONLY     = 1, // Only LH strip (0..16)
    STRIP_RH_ONLY     = 2  // Only RH strip (0..16)
};

enum EffectId : uint8_t {
    FX_SOLID = 0,
    FX_BREATHE,
    FX_COLOR_WIPE,
    FX_DUAL_WIPE,
    FX_CHASE,
    FX_CHASE_RAINBOW,
    FX_THEATER_CHASE,
    FX_RAINBOW,
    FX_RAINBOW_CYCLE,
    FX_SCANNER,
    FX_DUAL_SCANNER,
    FX_METEOR,
    FX_METEOR_SMOOTH,
    FX_FIRE_2012,
    FX_FIRE_FLICKER,
    FX_TWINKLE,
    FX_TWINKLE_FOX,
    FX_SPARKLE,
    FX_GLITTER,
    FX_DISSOLVE,
    FX_STROBE,
    FX_POLICE_BEACON,
    FX_PLASMA,
    FX_PALETTE_FLOW,
    FX_GRADIENT_WAVE,
    FX_SINE_WAVE,
    FX_RIPPLE,
    FX_COMET,
    FX_BOUNCING_BALLS,
    FX_CANDLE,
    FX_AURORA,
    FX_PACIFICA,
    FX_CANDY_CANE,
    FX_LOADING,
    FX_HEARTBEAT,
    FX_CYBER_SWEEP,
    FX_COUNT
};

enum PaletteId : uint8_t {
    PAL_CUSTOM = 0,
    PAL_RAINBOW,
    PAL_CYBERPUNK,
    PAL_SUNSET,
    PAL_OCEAN,
    PAL_LAVA,
    PAL_RTR_RACING,
    PAL_EMERALD,
    PAL_NEON_VIOLET,
    PAL_AMBER_GOLD,
    PAL_ICE_BLUE,
    PAL_AURORA,
    PAL_PARTY,
    PAL_SAKURA,
    PAL_FOREST,
    PAL_HEAT,
    PAL_COUNT
};

// Command opcodes for APP_CHAR_CMD_UUID
enum BleCmdOpcode : uint8_t {
    CMD_SET_MASTER      = 0x01,
    CMD_SET_SEGMENT     = 0x02,
    CMD_SET_EVENTS      = 0x03,
    CMD_SET_SIGNAL_CFG  = 0x04,
    CMD_SET_SIGNAL_RULE = 0x05,
    CMD_PRESET_ACTION   = 0x06,
    CMD_TEST_OVERRIDE   = 0x07,
    CMD_SET_SNIFFER     = 0x08,
    CMD_REQUEST_SYNC    = 0x09,
    CMD_SYSTEM_ACTION   = 0x0A,
    CMD_BRIDGE_FRAME    = 0x0B,
    CMD_BIKE_PASSKEY    = 0x0C,
    CMD_AUTH            = 0x0D,
    CMD_SET_SECURITY    = 0x0E,
    CMD_SET_TEST_MODE   = 0x0F
};

enum SecurityLockMode : uint8_t {
    SEC_OPEN       = 0,
    SEC_PIN_LOCK   = 1,
    SEC_OWNER_ONLY = 2
};

enum SignalSlot : uint8_t {
    SIG_BLE_FRONT_BRAKE = 0,
    SIG_BLE_REAR_BRAKE  = 1,
    SIG_BLE_LEFT_IND    = 2,
    SIG_BLE_RIGHT_IND   = 3,
    SIG_BLE_HAZARD      = 4,
    SIG_BLE_SIDE_STAND  = 5,
    SIG_BLE_KILL_SW     = 6,
    SIG_CAN_FRONT_BRAKE = 7,
    SIG_CAN_REAR_BRAKE  = 8,
    SIG_CAN_LEFT_IND    = 9,
    SIG_CAN_RIGHT_IND   = 10,
    SIG_CAN_HAZARD      = 11,
    SIG_CAN_SIDE_STAND  = 12,
    SIG_CAN_SPEED       = 13, // frameId, byteIdx = speed byte (or 2 bytes big-endian if mask==2)
    SIG_CAN_RPM         = 14, // frameId, byteIdx = high byte, mask = scale div
    SIG_SLOT_COUNT      = 15
};

// ============================================================================
// Packed Persistent Data Structures
// ============================================================================
#pragma pack(push, 1)

struct SegmentConfig {
    uint8_t  enabled;
    uint8_t  start;       // 0..16
    uint8_t  stop;        // 1..17 (exclusive)
    uint8_t  stripTarget; // StripTarget
    uint8_t  effectId;    // EffectId
    uint8_t  paletteId;   // PaletteId
    uint8_t  speed;       // 0..255
    uint8_t  intensity;   // 0..255
    uint8_t  brightness;  // 0..255 (segment scale)
    uint8_t  direction;   // 0=fwd, 1=rev, 2=mirror
    uint32_t color1;      // 0x00RRGGBB
    uint32_t color2;      // 0x00RRGGBB
    uint32_t color3;      // 0x00RRGGBB
};

struct MasterLightingConfig {
    uint8_t       powerOn;
    uint8_t       brightness;      // 0..255
    uint8_t       activePresetId;  // 0..15, 255 = custom
    uint8_t       segmentCount;    // 1..4
    uint16_t      maxCurrentMa;    // e.g. 1800 mA
    uint8_t       flipLH;          // 0 or 1
    uint8_t       flipRH;          // 0 or 1
    SegmentConfig segments[MAX_SEGMENTS];
};

struct EventConfig {
    uint8_t  brakeStyle;        // BrakeStyle
    uint8_t  brakeBrightness;   // 0..255
    uint32_t brakeColor;        // default 0xFF0000
    uint8_t  turnStyle;         // TurnStyle
    uint8_t  turnSpeed;         // 0..255
    uint8_t  turnBrightness;    // 0..255
    uint32_t turnColor;         // default 0xFF7800 (Amber)
    uint8_t  brakeTurnSplit;    // 1 = keep opposite strip red while braking+turning
    uint8_t  hazardStyle;       // HazardStyle
    uint8_t  rideSafeEnabled;   // 1 = clamp idle FX to street-legal Red/Off while riding
    uint8_t  rideSafeMode;      // 0 = Dim Red tail running light, 1 = Off (signals only)
    uint8_t  rideSafeSpeedKph;  // trigger threshold e.g. 3 km/h
    uint8_t  welcomeStyle;      // WelcomeStyle
    uint16_t indicatorHoldMs;   // anti-chop hold for blinking relay pulses (default 750ms)
};

struct SignalRule {
    uint8_t  enabled;
    uint8_t  byteIdx;   // 0..19 (BLE) or 0..7 (CAN)
    uint8_t  mask;      // bitmask e.g. 0x40 or 0xFF
    uint8_t  matchVal;  // expected masked value (after & mask)
    uint8_t  invert;    // 1 = active when (byte & mask) != matchVal
    uint32_t frameId;   // BLE Data ID (e.g. 0x11) or CAN Arbitration ID (e.g. 0x240)
};

struct SignalConfig {
    uint8_t    sourceMode;       // SignalSourceMode
    uint8_t    canBaud;          // CanBaudRate
    uint8_t    canSilent;        // 1 = Listen-Only + SLNT HIGH (safe for bike)
    uint8_t    clusterMac[6];    // Optional pinned BLE MAC (all 0 = auto-scan TVSBT / UUID)
    uint8_t    hasPinnedMac;     // 1 = connect directly to clusterMac
    SignalRule rules[SIG_SLOT_COUNT];
};

struct FullConfig {
    uint32_t             magic;
    uint16_t             version;
    MasterLightingConfig lighting;
    EventConfig          events;
    SignalConfig         signals;
};

struct SecurityConfig {
    uint32_t magic;
    uint8_t  lockMode;     // SecurityLockMode (0=Open, 1=PinLock, 2=OwnerOnly)
    uint8_t  stealthAdv;   // 1 = hide "RTR310-TailLED" name in BLE scans
    char     pinCode[8];   // 6-digit ASCII PIN
    uint8_t  ownerKey[16]; // 128-bit secret key bound to owner phone
};

struct StatusTelemetryPacket {
    uint8_t  fwMajor;
    uint8_t  fwMinor;
    uint8_t  fwPatch;
    uint8_t  activeSource;     // 0=None/Idle, 1=BLE Cluster, 2=CAN Pal, 3=Demo
    uint8_t  clusterConnected; // 0/1
    uint8_t  canActive;        // 0/1
    uint8_t  stateFlags;       // bit0=frontBrake, bit1=rearBrake, bit2=leftInd, bit3=rightInd, bit4=hazard, bit5=sideStand, bit6=killSw, bit7=rideSafeLocked
    uint8_t  powerOn;          // 0/1
    uint8_t  brightness;       // 0..255
    uint8_t  activePresetId;
    uint8_t  speedKph;
    uint16_t rpm;
    uint8_t  throttlePct;
    uint8_t  batteryDv;        // deciVolts e.g. 126 = 12.6V
    uint16_t canFramesPerSec;
    uint16_t bleFramesPerSec;
    uint16_t freeHeapKb;
    uint8_t  snifferMode;
    uint8_t  clusterDiagStage; // 0=Scan, 1=Found, 2=GATT, 3=Auth, 4=Sub, 5=Keepalive, 6=LiveRX, 7=Passkey, 8=NoSvc, 9=PhoneBridge
    uint8_t  bikePasskeyNeeded;// 0/1
    uint8_t  securityMode;     // 0=Open, 1=PIN, 2=OwnerOnly
    uint8_t  stealthEnabled;   // 0/1
    uint8_t  sessionAuthed;    // 0/1
    uint8_t  sessionNonce[8];  // Random challenge nonce per BLE connection
    uint8_t  testMode;         // 0/1: single NeoPixel on GPIO 2 Test Mode
};

#pragma pack(pop)

// Live runtime vehicle state shared across tasks
struct VehicleState {
    bool     frontBrake       = false;
    bool     rearBrake        = false;
    bool     leftIndRaw       = false;
    bool     rightIndRaw      = false;
    bool     hazardRaw        = false;
    bool     sideStandDown    = false;
    bool     killSwitchActive = false;
    uint8_t  speedKph         = 0;
    uint16_t rpm              = 0;
    uint8_t  throttlePct      = 0;
    uint8_t  batteryDv        = 0;

    bool     clusterConnected = false;
    bool     bleStreamActive  = false;
    bool     canActive        = false;
    uint32_t lastBleFrameMs   = 0;
    uint32_t lastCanFrameMs   = 0;
    uint32_t lastLeftOnMs     = 0;
    uint32_t lastRightOnMs    = 0;
    uint32_t lastHazardOnMs   = 0;
    uint16_t canFps           = 0;
    uint16_t bleFps           = 0;

    // App live test override flags: bit0=brake, bit1=left, bit2=right, bit3=hazard
    uint8_t  testOverrideMask = 0;
    uint32_t testOverrideAtMs = 0;
};
