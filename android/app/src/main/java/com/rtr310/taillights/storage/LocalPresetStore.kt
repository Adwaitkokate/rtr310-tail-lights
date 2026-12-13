package com.rtr310.taillights.storage

import android.content.Context
import com.rtr310.taillights.model.LEDS_PER_SIDE
import com.rtr310.taillights.model.MasterState
import com.rtr310.taillights.model.PresetEntry
import com.rtr310.taillights.model.SegmentState
import com.rtr310.taillights.model.StripTarget
import org.json.JSONArray
import org.json.JSONObject

class LocalPresetStore(context: Context) {
    private val prefs = context.getSharedPreferences("rtr310_presets", Context.MODE_PRIVATE)

    fun loadPresets(): List<PresetEntry> {
        val raw = prefs.getString("presets_json", null)
        if (raw.isNullOrBlank()) {
            val defaults = defaultStarterPresets()
            savePresets(defaults)
            return defaults
        }
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> decodePreset(arr.getJSONObject(i)) }
        }.getOrElse { defaultStarterPresets() }
    }

    fun savePresets(presets: List<PresetEntry>) {
        val arr = JSONArray()
        presets.forEach { arr.put(encodePreset(it)) }
        prefs.edit().putString("presets_json", arr.toString()).apply()
    }

    fun saveLastEspMac(mac: String) {
        prefs.edit().putString("last_esp_mac", mac).apply()
    }

    fun getLastEspMac(): String? = prefs.getString("last_esp_mac", null)

    fun saveThemeId(themeId: String) {
        prefs.edit().putString("app_theme_id", themeId).apply()
    }

    fun getThemeId(): String? = prefs.getString("app_theme_id", null)

    fun getOrCreateOwnerKey(): ByteArray {
        val raw = prefs.getString("owner_key_hex", null)
        if (raw != null && raw.length == 32) {
            val parsed = runCatching {
                ByteArray(16) { idx -> raw.substring(idx * 2, idx * 2 + 2).toInt(16).toByte() }
            }.getOrNull()
            if (parsed != null) return parsed
        }
        val key = ByteArray(16)
        java.security.SecureRandom().nextBytes(key)
        val hex = key.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        prefs.edit().putString("owner_key_hex", hex).apply()
        return key
    }

    fun saveSecurityPin(pin: String) {
        val clean = pin.filter { it.isDigit() }.padEnd(6, '0').take(6)
        prefs.edit().putString("esp_sec_pin", clean).apply()
    }

    fun getSecurityPin(): String = prefs.getString("esp_sec_pin", "000000") ?: "000000"

    fun saveKeepBridgeInBg(enabled: Boolean) {
        prefs.edit().putBoolean("bridge_fg_svc", enabled).apply()
    }

    fun getKeepBridgeInBg(): Boolean = prefs.getBoolean("bridge_fg_svc", true)

    fun savePhoneBridgeAuto(enabled: Boolean) {
        prefs.edit().putBoolean("phone_bridge_auto", enabled).apply()
    }

    fun getPhoneBridgeAuto(): Boolean = prefs.getBoolean("phone_bridge_auto", true)

    private fun defaultStarterPresets(): List<PresetEntry> = listOf(
        PresetEntry(
            id = 0,
            name = "Cyberpunk RTR",
            isFavorite = true,
            master = MasterState(
                brightness = 200,
                activePresetId = 0,
                segments = listOf(
                    SegmentState(true, 0, LEDS_PER_SIDE, StripTarget.BOTH_MIRROR, 35, 2, 150, 170, 255, 0, 0xFFFF007F.toInt(), 0xFF00E5FF.toInt(), 0xFF120024.toInt()),
                    SegmentState(false), SegmentState(false), SegmentState(false)
                )
            )
        ),
        PresetEntry(
            id = 1,
            name = "RTR Racing Red",
            isFavorite = true,
            master = MasterState(
                brightness = 220,
                activePresetId = 1,
                segments = listOf(
                    SegmentState(true, 0, LEDS_PER_SIDE, StripTarget.BOTH_MIRROR, 9, 6, 175, 180, 255, 2, 0xFFFF0000.toInt(), 0xFFFF4500.toInt(), 0xFF280000.toInt()),
                    SegmentState(false), SegmentState(false), SegmentState(false)
                )
            )
        ),
        PresetEntry(
            id = 2,
            name = "Rainbow Flow",
            isFavorite = true,
            master = MasterState(
                brightness = 185,
                activePresetId = 2,
                segments = listOf(
                    SegmentState(true, 0, LEDS_PER_SIDE, StripTarget.BOTH_MIRROR, 8, 1, 140, 165, 255, 0),
                    SegmentState(false), SegmentState(false), SegmentState(false)
                )
            )
        ),
        PresetEntry(
            id = 3,
            name = "Meteor Aurora",
            isFavorite = false,
            master = MasterState(
                brightness = 200,
                activePresetId = 3,
                segments = listOf(
                    SegmentState(true, 0, LEDS_PER_SIDE, StripTarget.BOTH_MIRROR, 11, 11, 165, 190, 255, 0),
                    SegmentState(false), SegmentState(false), SegmentState(false)
                )
            )
        ),
        PresetEntry(
            id = 4,
            name = "Lava Blaze",
            isFavorite = false,
            master = MasterState(
                brightness = 210,
                activePresetId = 4,
                segments = listOf(
                    SegmentState(true, 0, LEDS_PER_SIDE, StripTarget.BOTH_MIRROR, 13, 5, 160, 200, 255, 0),
                    SegmentState(false), SegmentState(false), SegmentState(false)
                )
            )
        ),
        PresetEntry(
            id = 5,
            name = "Dual Split Zone",
            isFavorite = false,
            master = MasterState(
                brightness = 205,
                activePresetId = 5,
                segmentCount = 2,
                segments = listOf(
                    SegmentState(true, 0, 9, StripTarget.BOTH_MIRROR, 22, 2, 145, 160, 255, 0),
                    SegmentState(true, 9, LEDS_PER_SIDE, StripTarget.BOTH_MIRROR, 27, 10, 180, 180, 255, 1),
                    SegmentState(false), SegmentState(false)
                )
            )
        )
    )

    private fun encodePreset(p: PresetEntry): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("fav", p.isFavorite)
        put("pwr", p.master.powerOn)
        put("br", p.master.brightness)
        put("segCount", p.master.segmentCount)
        put("maxMa", p.master.maxCurrentMa)
        put("flipL", p.master.flipLH)
        put("flipR", p.master.flipRH)
        val segs = JSONArray()
        p.master.segments.forEach { s ->
            segs.put(JSONObject().apply {
                put("en", s.enabled)
                put("st", s.start)
                put("sp", s.stop)
                put("tgt", s.stripTarget.code)
                put("fx", s.effectId)
                put("pal", s.paletteId)
                put("spd", s.speed)
                put("int", s.intensity)
                put("br", s.brightness)
                put("dir", s.direction)
                put("c1", s.color1)
                put("c2", s.color2)
                put("c3", s.color3)
            })
        }
        put("segs", segs)
    }

    private fun decodePreset(o: JSONObject): PresetEntry {
        val segArr = o.getJSONArray("segs")
        val segs = List(4) { i ->
            if (i < segArr.length()) {
                val s = segArr.getJSONObject(i)
                SegmentState(
                    enabled = s.optBoolean("en", i == 0),
                    start = s.optInt("st", 0),
                    stop = s.optInt("sp", LEDS_PER_SIDE),
                    stripTarget = StripTarget.fromCode(s.optInt("tgt", 0)),
                    effectId = s.optInt("fx", 0),
                    paletteId = s.optInt("pal", 0),
                    speed = s.optInt("spd", 145),
                    intensity = s.optInt("int", 160),
                    brightness = s.optInt("br", 255),
                    direction = s.optInt("dir", 0),
                    color1 = s.optInt("c1", 0xFFFF007F.toInt()),
                    color2 = s.optInt("c2", 0xFF00E5FF.toInt()),
                    color3 = s.optInt("c3", 0xFF120024.toInt())
                )
            } else SegmentState(enabled = false)
        }
        return PresetEntry(
            id = o.getInt("id"),
            name = o.getString("name"),
            isFavorite = o.optBoolean("fav", false),
            master = MasterState(
                powerOn = o.optBoolean("pwr", true),
                brightness = o.optInt("br", 190),
                activePresetId = o.getInt("id"),
                segmentCount = o.optInt("segCount", 1),
                maxCurrentMa = o.optInt("maxMa", 1800),
                flipLH = o.optBoolean("flipL", false),
                flipRH = o.optBoolean("flipR", false),
                segments = segs
            )
        )
    }
}
