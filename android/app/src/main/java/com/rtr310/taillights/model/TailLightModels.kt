package com.rtr310.taillights.model

import androidx.compose.ui.graphics.Color

const val LEDS_PER_SIDE = 17
const val MAX_SEGMENTS = 4
const val MAX_PRESETS = 16

enum class EffectCategory(val label: String) {
    ALL("All"),
    DYNAMIC("Dynamic"),
    RAINBOW("Rainbow"),
    CHASE("Chase"),
    FIRE("Fire & Glow"),
    TWINKLE("Twinkle"),
    MOTO("Moto / Stealth")
}

data class EffectDef(
    val id: Int,
    val name: String,
    val category: EffectCategory
)

object EffectsCatalog {
    val all: List<EffectDef> = listOf(
        EffectDef(0, "Solid", EffectCategory.MOTO),
        EffectDef(1, "Breathe", EffectCategory.DYNAMIC),
        EffectDef(2, "Color Wipe", EffectCategory.DYNAMIC),
        EffectDef(3, "Dual Wipe", EffectCategory.DYNAMIC),
        EffectDef(4, "Chase", EffectCategory.CHASE),
        EffectDef(5, "Chase Rainbow", EffectCategory.CHASE),
        EffectDef(6, "Theater Chase", EffectCategory.CHASE),
        EffectDef(7, "Rainbow", EffectCategory.RAINBOW),
        EffectDef(8, "Rainbow Cycle", EffectCategory.RAINBOW),
        EffectDef(9, "Scanner", EffectCategory.CHASE),
        EffectDef(10, "Dual Scanner", EffectCategory.CHASE),
        EffectDef(11, "Meteor", EffectCategory.FIRE),
        EffectDef(12, "Meteor Smooth", EffectCategory.FIRE),
        EffectDef(13, "Fire 2012", EffectCategory.FIRE),
        EffectDef(14, "Fire Flicker", EffectCategory.FIRE),
        EffectDef(15, "Twinkle", EffectCategory.TWINKLE),
        EffectDef(16, "Twinkle Fox", EffectCategory.TWINKLE),
        EffectDef(17, "Sparkle", EffectCategory.TWINKLE),
        EffectDef(18, "Glitter", EffectCategory.TWINKLE),
        EffectDef(19, "Dissolve", EffectCategory.TWINKLE),
        EffectDef(20, "Strobe", EffectCategory.MOTO),
        EffectDef(21, "Police Beacon", EffectCategory.MOTO),
        EffectDef(22, "Plasma", EffectCategory.DYNAMIC),
        EffectDef(23, "Palette Flow", EffectCategory.DYNAMIC),
        EffectDef(24, "Gradient Wave", EffectCategory.DYNAMIC),
        EffectDef(25, "Sine Wave", EffectCategory.DYNAMIC),
        EffectDef(26, "Ripple", EffectCategory.DYNAMIC),
        EffectDef(27, "Comet", EffectCategory.CHASE),
        EffectDef(28, "Bouncing Balls", EffectCategory.CHASE),
        EffectDef(29, "Candle", EffectCategory.FIRE),
        EffectDef(30, "Aurora", EffectCategory.RAINBOW),
        EffectDef(31, "Pacifica", EffectCategory.RAINBOW),
        EffectDef(32, "Candy Cane", EffectCategory.CHASE),
        EffectDef(33, "Loading Bar", EffectCategory.DYNAMIC),
        EffectDef(34, "Heartbeat", EffectCategory.MOTO),
        EffectDef(35, "Cyber Sweep", EffectCategory.MOTO)
    )

    fun nameOf(id: Int): String = all.firstOrNull { it.id == id }?.name ?: "Effect #$id"
}

data class PaletteDef(
    val id: Int,
    val name: String,
    val stops: List<Color>
)

object PalettesCatalog {
    val all: List<PaletteDef> = listOf(
        PaletteDef(0, "Custom", listOf(Color(0xFFFF007F), Color(0xFF00E5FF), Color(0xFF120024))),
        PaletteDef(1, "Rainbow", listOf(Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00), Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF))),
        PaletteDef(2, "Cyberpunk", listOf(Color(0xFFFF007F), Color(0xFF7928CA), Color(0xFF00E5FF), Color(0xFF140028))),
        PaletteDef(3, "Sunset", listOf(Color(0xFFFF2A00), Color(0xFFFF8C00), Color(0xFFFF0080), Color(0xFF4B0082))),
        PaletteDef(4, "Ocean", listOf(Color(0xFF001F54), Color(0xFF0077B6), Color(0xFF00B4D8), Color(0xFF90E0EF))),
        PaletteDef(5, "Lava", listOf(Color(0xFF1A0000), Color(0xFF990000), Color(0xFFFF4500), Color(0xFFFFD000))),
        PaletteDef(6, "RTR Racing", listOf(Color(0xFFFF0000), Color(0xFFFF4500), Color(0xFFFFFFFF), Color(0xFF280000))),
        PaletteDef(7, "Emerald", listOf(Color(0xFF00FF87), Color(0xFF00B894), Color(0xFF00CEC9), Color(0xFF002B24))),
        PaletteDef(8, "Neon Violet", listOf(Color(0xFF9D00FF), Color(0xFFFF00E5), Color(0xFF4B0082), Color(0xFF160029))),
        PaletteDef(9, "Amber Gold", listOf(Color(0xFFFF5500), Color(0xFFFF9900), Color(0xFFFFD000), Color(0xFF331100))),
        PaletteDef(10, "Ice Blue", listOf(Color(0xFFE0FFFF), Color(0xFF00D4FF), Color(0xFF0055FF), Color(0xFF001133))),
        PaletteDef(11, "Aurora", listOf(Color(0xFF00FF9D), Color(0xFF00B8FF), Color(0xFF8F00FF), Color(0xFF003322))),
        PaletteDef(12, "Party", listOf(Color(0xFFFF0055), Color(0xFFFFAA00), Color(0xFF00FF88), Color(0xFF5500FF))),
        PaletteDef(13, "Sakura", listOf(Color(0xFFFFB7C5), Color(0xFFFF5E99), Color(0xFFFFFFFF), Color(0xFF4A0E2E))),
        PaletteDef(14, "Forest", listOf(Color(0xFF004B23), Color(0xFF38B000), Color(0xFF9EF01A), Color(0xFF00220E))),
        PaletteDef(15, "Heat", listOf(Color(0xFF000000), Color(0xFFB30000), Color(0xFFFF8800), Color(0xFFFFFFCC)))
    )

    fun byId(id: Int): PaletteDef = all.getOrElse(id) { all[0] }
}

enum class StripTarget(val code: Int, val label: String) {
    BOTH_MIRROR(0, "Both (Mirror)"),
    LH_ONLY(1, "Left (LH 17)"),
    RH_ONLY(2, "Right (RH 17)");

    companion object {
        fun fromCode(code: Int) = entries.firstOrNull { it.code == code } ?: BOTH_MIRROR
    }
}

enum class SignalSourceMode(val code: Int, val label: String) {
    AUTO(0, "Phone Bridge"),
    BLE_CLUSTER(1, "Phone Bridge"),
    CAN_PAL(2, "Phone Bridge"),
    DEMO(3, "Bench Test");

    companion object {
        val uiModes: List<SignalSourceMode> = listOf(BLE_CLUSTER, DEMO)
        fun fromCode(code: Int) = when (code) {
            3 -> DEMO
            else -> BLE_CLUSTER
        }
    }
}

enum class SignalSlot(val index: Int, val label: String, val isCan: Boolean) {
    BLE_FRONT_BRAKE(0, "BLE Front Brake", false),
    BLE_REAR_BRAKE(1, "BLE Rear Brake", false),
    BLE_LEFT_IND(2, "BLE Left Indicator", false),
    BLE_RIGHT_IND(3, "BLE Right Indicator", false),
    BLE_HAZARD(4, "BLE Hazard", false),
    BLE_SIDE_STAND(5, "BLE Side Stand", false),
    BLE_KILL_SW(6, "BLE Kill Switch", false),
    CAN_FRONT_BRAKE(7, "CAN Front Brake", true),
    CAN_REAR_BRAKE(8, "CAN Rear Brake", true),
    CAN_LEFT_IND(9, "CAN Left Indicator", true),
    CAN_RIGHT_IND(10, "CAN Right Indicator", true),
    CAN_HAZARD(11, "CAN Hazard", true),
    CAN_SIDE_STAND(12, "CAN Side Stand", true),
    CAN_SPEED(13, "CAN Speed Byte", true),
    CAN_RPM(14, "CAN RPM (uint16)", true);

    companion object {
        fun byIndex(idx: Int) = entries.firstOrNull { it.index == idx } ?: BLE_FRONT_BRAKE
    }
}

data class SegmentState(
    val enabled: Boolean = true,
    val start: Int = 0,
    val stop: Int = LEDS_PER_SIDE,
    val stripTarget: StripTarget = StripTarget.BOTH_MIRROR,
    val effectId: Int = 35, // Cyber Sweep
    val paletteId: Int = 2, // Cyberpunk
    val speed: Int = 145,
    val intensity: Int = 160,
    val brightness: Int = 255,
    val direction: Int = 0, // 0=fwd, 1=rev, 2=mirror
    val color1: Int = 0xFFFF007F.toInt(),
    val color2: Int = 0xFF00E5FF.toInt(),
    val color3: Int = 0xFF120024.toInt()
)

data class MasterState(
    val powerOn: Boolean = true,
    val brightness: Int = 190,
    val activePresetId: Int = 0,
    val segmentCount: Int = 1,
    val maxCurrentMa: Int = 1800,
    val flipLH: Boolean = false,
    val flipRH: Boolean = false,
    val segments: List<SegmentState> = listOf(
        SegmentState(enabled = true),
        SegmentState(enabled = false, start = 0, stop = 8, stripTarget = StripTarget.LH_ONLY),
        SegmentState(enabled = false, start = 8, stop = 17, stripTarget = StripTarget.RH_ONLY),
        SegmentState(enabled = false)
    )
)

data class EventConfigState(
    val brakeStyle: Int = 1, // F1 Strobe
    val brakeBrightness: Int = 255,
    val brakeColor: Int = 0xFFFF0000.toInt(),
    val turnStyle: Int = 0, // Sequential
    val turnSpeed: Int = 195,
    val turnBrightness: Int = 255,
    val turnColor: Int = 0xFFFF6A00.toInt(),
    val brakeTurnSplit: Boolean = true,
    val hazardStyle: Int = 0,
    val rideSafeEnabled: Boolean = true,
    val rideSafeMode: Int = 0, // 0=Red running, 1=Off
    val rideSafeSpeedKph: Int = 3,
    val welcomeStyle: Int = 2,
    val indicatorHoldMs: Int = 750
)

data class SignalRuleState(
    val slot: Int,
    val enabled: Boolean = false,
    val byteIdx: Int = 0,
    val mask: Int = 0xFF,
    val matchVal: Int = 0,
    val invert: Boolean = false,
    val frameId: Long = 0x11L
)

data class SignalConfigState(
    val sourceMode: SignalSourceMode = SignalSourceMode.BLE_CLUSTER,
    val canBaud: Int = 1, // 0=250k, 1=500k, 2=1M
    val canSilent: Boolean = true,
    val hasPinnedMac: Boolean = false,
    val clusterMac: ByteArray = ByteArray(6),
    val rules: List<SignalRuleState> = defaultRules()
) {
    companion object {
        fun defaultRules(): List<SignalRuleState> = List(15) { idx ->
            when (idx) {
                0 -> SignalRuleState(0, true, 3, 0x02, 0x02, false, 0x11)
                1 -> SignalRuleState(1, true, 3, 0x02, 0x02, false, 0x11)
                2 -> SignalRuleState(2, true, 12, 0xFF, 0x02, false, 0x11)
                3 -> SignalRuleState(3, true, 12, 0xFF, 0x01, false, 0x11)
                4 -> SignalRuleState(4, true, 12, 0xFF, 0x03, false, 0x11)
                5 -> SignalRuleState(5, true, 3, 0x40, 0x40, false, 0x11)
                6 -> SignalRuleState(6, true, 3, 0x80, 0x80, false, 0x11)
                else -> SignalRuleState(idx, false, 0, 0x00, 0x00, false, 0x00)
            }
        }
    }
}

data class TelemetryStatus(
    val fwVersion: String = "--",
    val activeSource: SignalSourceMode = SignalSourceMode.DEMO,
    val clusterConnected: Boolean = false,
    val canActive: Boolean = false,
    val frontBrake: Boolean = false,
    val rearBrake: Boolean = false,
    val leftInd: Boolean = false,
    val rightInd: Boolean = false,
    val hazard: Boolean = false,
    val sideStand: Boolean = false,
    val killSwitch: Boolean = false,
    val rideSafeLocked: Boolean = false,
    val powerOn: Boolean = true,
    val brightness: Int = 190,
    val activePresetId: Int = 0,
    val speedKph: Int = 0,
    val rpm: Int = 0,
    val throttlePct: Int = 0,
    val batteryVolts: Float = 0f,
    val canFps: Int = 0,
    val bleFps: Int = 0,
    val freeHeapKb: Int = 0,
    val snifferMode: Int = 0,
    val clusterDiagStage: Int = 0,
    val bikePasskeyNeeded: Boolean = false,
    val securityMode: Int = 0, // 0=Open, 1=PIN Lock, 2=Owner Phone Only
    val stealthEnabled: Boolean = false,
    val sessionAuthed: Boolean = true,
    val testMode: Boolean = false
)

data class PresetEntry(
    val id: Int,
    val name: String,
    val master: MasterState,
    val isFavorite: Boolean = false
)

data class SnifferFrame(
    val busType: Int, // 1=BLE, 2=CAN
    val frameId: Long,
    val dlc: Int,
    val data: ByteArray,
    val timestampMs: Long = System.currentTimeMillis()
) {
    fun hexPayload(): String = data.take(dlc).joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
}

data class SnifferIdRow(
    val busType: Int,
    val frameId: Long,
    val dlc: Int,
    val data: ByteArray,
    val byteChangedAtMs: LongArray,
    val rxCount: Long,
    val lastSeenMs: Long,
    val noisyByteMask: Int = 0
)

data class PitwallLiveState(
    val hasFrame11: Boolean = false,
    val byte3: Int = 0,
    val byte12: Int = 0,
    val byte17: Int = 0,
    val changedMaskByte3: Int = 0,
    val rxCount11: Long = 0L,
    val speedKph: Int = 0,
    val rpm: Int = 0,
    val batteryVolts: Float = 0f,
    val recentEvents: List<String> = emptyList()
)

data class SignalActionEvent(
    val id: Long,
    val timeLabel: String,
    val sourceLabel: String,
    val signalName: String,
    val active: Boolean,
    val ruleSummary: String
)
