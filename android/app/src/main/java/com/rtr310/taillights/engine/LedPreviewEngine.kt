package com.rtr310.taillights.engine

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.rtr310.taillights.model.EventConfigState
import com.rtr310.taillights.model.LEDS_PER_SIDE
import com.rtr310.taillights.model.MasterState
import com.rtr310.taillights.model.PalettesCatalog
import com.rtr310.taillights.model.SegmentState
import com.rtr310.taillights.model.StripTarget
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

data class SimulatedTailFrame(
    val lh: List<Color>,
    val rh: List<Color>,
    val brakeActive: Boolean,
    val leftActive: Boolean,
    val rightActive: Boolean,
    val hazardActive: Boolean,
    val rideSafeActive: Boolean
)

/**
 * Software 60-FPS simulator matching the ESP32 LedEngine so the RTR 310 tail visualizer
 * and every WLED Max-style effect preview card render identically to the physical bike strips.
 */
object LedPreviewEngine {

    fun samplePalette(seg: SegmentState, pos01: Float): Color {
        val p = ((pos01 % 1f) + 1f) % 1f
        val stops: List<Color> = if (seg.paletteId == 0) {
            listOf(Color(seg.color1), Color(seg.color2), Color(seg.color3), Color(seg.color1))
        } else {
            val base = PalettesCatalog.byId(seg.paletteId).stops
            if (base.size <= 1) base else base + base.first()
        }
        if (stops.isEmpty()) return Color(seg.color1)
        if (stops.size == 1) return stops[0]
        val scaled = p * (stops.size - 1)
        val idx = scaled.toInt().coerceIn(0, stops.size - 2)
        val frac = scaled - idx
        return lerp(stops[idx], stops[idx + 1], frac)
    }

    private fun hsv(h01: Float, s: Float = 1f, v: Float = 1f): Color {
        val hue = (((h01 % 1f) + 1f) % 1f) * 360f
        return Color.hsv(hue, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
    }

    fun renderStripPreview(
        seg: SegmentState,
        len: Int,
        nowMs: Long,
        isLeftSide: Boolean = true
    ): List<Color> {
        val out = MutableList(len) { Color.Black }
        val speedNorm = (seg.speed.coerceAtLeast(8)) / 128.0
        val relSec = (nowMs % 86_400_000L) / 1000.0
        val t = (relSec * speedNorm).toFloat()
        val c1 = Color(seg.color1)
        val c2 = Color(seg.color2)
        val intensity = seg.intensity / 255f
        val segScale = seg.brightness / 255f

        fun setPix(k: Int, col: Color) {
            val scaled = col.copy(
                red = col.red * segScale,
                green = col.green * segScale,
                blue = col.blue * segScale,
                alpha = 1f
            )
            when (seg.direction) {
                1 -> out[len - 1 - k] = scaled
                2 -> {
                    val half = (len + 1) / 2
                    val m = k % half
                    out[m] = scaled
                    out[len - 1 - m] = scaled
                }
                else -> out[k] = scaled
            }
        }

        for (k in 0 until len) {
            val kn = k.toFloat() / len.coerceAtLeast(1)
            val col = when (seg.effectId) {
                0 -> c1 // Solid
                1 -> { // Breathe
                    val wave = 0.12f + 0.88f * ((sin(t * 2.2f) + 1f) * 0.5f)
                    val base = if (seg.paletteId == 0) c1 else samplePalette(seg, t * 0.15f)
                    scaleColor(base, wave)
                }
                2 -> { // Color Wipe
                    val step = ((t * 6f) % (len * 2)).toInt()
                    if (step < len) {
                        if (k <= step) c1 else c2
                    } else {
                        if (k <= step - len) c2 else c1
                    }
                }
                3 -> { // Dual Wipe
                    val pos = ((t * 6f) % len).toInt()
                    val a = if (k <= pos) c1 else Color.Black
                    val b = if (len - 1 - k <= pos) c2 else Color.Black
                    addColor(a, b)
                }
                4, 5 -> { // Chase / Chase Rainbow
                    val width = 1 + (seg.intensity shr 6)
                    val head = ((t * 7f) % len).toInt()
                    val dist = (head + len - k) % len
                    if (dist < width) {
                        if (seg.effectId == 5) hsv(t * 0.25f + kn) else samplePalette(seg, kn)
                    } else {
                        scaleColor(c2, 0.14f)
                    }
                }
                6 -> { // Theater Chase
                    val phase = ((t * 5f).toInt()) % 3
                    if (k % 3 == phase) samplePalette(seg, kn + t * 0.2f) else Color.Black
                }
                7 -> hsv(t * 0.25f) // Rainbow
                8 -> hsv(t * 0.25f + kn * (0.5f + intensity)) // Rainbow Cycle
                9, 10 -> { // Scanner / Dual Scanner
                    val p1 = ((sin(t * 2.4f) + 1f) * 0.5f) * (len - 1)
                    val p2 = (len - 1) - p1
                    var b = (1f - abs(k - p1) / 3.5f).coerceIn(0f, 1f)
                    if (seg.effectId == 10) {
                        b = maxOf(b, (1f - abs(k - p2) / 3.5f).coerceIn(0f, 1f))
                    }
                    val base = if (seg.paletteId == 0) c1 else samplePalette(seg, kn)
                    scaleColor(base, b)
                }
                11, 12 -> { // Meteor
                    val tail = 3 + (seg.intensity shr 5)
                    val head = ((t * 7f) % (len + tail)).toInt()
                    val d = head - k
                    if (d in 0 until tail) {
                        scaleColor(samplePalette(seg, kn + t * 0.2f), 1f - d.toFloat() / tail)
                    } else Color.Black
                }
                13, 14 -> { // Fire 2012 / Fire Flicker
                    val flicker = ((sin(t * 11f + k * 2.1f) + sin(t * 17f - k * 1.3f)) * 0.25f + 0.5f)
                    val heat = ((1f - kn * 0.7f) * (0.4f + 0.6f * flicker)).coerceIn(0f, 1f)
                    if (seg.effectId == 13) {
                        Color.hsv((heat * 42f), 1f, heat)
                    } else {
                        scaleColor(samplePalette(seg, heat), heat)
                    }
                }
                15 -> { // Twinkle: multi-star smooth color fade
                    val ph = ((sin(t * 4.2f + k * 2.7f) + 1f) * 0.5f)
                    val thresh = 0.72f - intensity * 0.30f
                    if (ph > thresh) {
                        val b = ((ph - thresh) / (1f - thresh)).coerceIn(0f, 1f)
                        scaleColor(samplePalette(seg, kn + t * 0.12f), b)
                    } else Color.Black
                }
                16 -> { // Twinkle Fox: warm organic shimmer
                    val wave = ((sin(t * 2.4f + k * 1.9f) * sin(t * 1.1f - k * 3.1f)) + 1f) * 0.5f
                    scaleColor(samplePalette(seg, kn * 0.7f + t * 0.08f), (wave * wave).coerceIn(0.05f, 1f))
                }
                17 -> { // Sparkle: sharp transient pure-white strobe sparks
                    val step = (t * 12f).toInt()
                    val h = ((k * 73 + step * 37) and 0xFF) / 255f
                    if (h > (0.85f - intensity * 0.25f)) Color.White else Color.Black
                }
                18 -> { // Glitter: glowing base color with bright white glitter glints
                    val step = (t * 11f).toInt()
                    val h = ((k * 59 + step * 43) and 0xFF) / 255f
                    if (h > (0.84f - intensity * 0.25f)) Color.White else scaleColor(samplePalette(seg, kn), 0.35f)
                }
                19 -> { // Dissolve: deterministic pixel-by-pixel sparkle dissolve
                    val step = (t * 6f).toInt()
                    val h = (((k * 97) xor (step * 53)) and 0xFF) / 255f
                    if (h < (0.35f + intensity * 0.50f)) samplePalette(seg, h) else Color.Black
                }
                20 -> { // Strobe
                    if (((t * 8f).toInt() % 4) == 0) c1 else Color.Black
                }
                21 -> { // Police Beacon
                    val phase = ((t * 5f).toInt()) % 4
                    val active = (phase < 2 && isLeftSide) || (phase >= 2 && !isLeftSide)
                    if (active && (phase % 2 == 0)) {
                        if (isLeftSide) Color.Red else Color(0xFF0055FF)
                    } else Color.Black
                }
                22 -> { // Plasma: colliding interference sine waves
                    val w = (sin(kn * 6.0f + t * 2.5f) + sin(kn * 9.0f - t * 1.9f) + sin((kn * 4.0f + t) * 2.0f)) / 3f
                    samplePalette(seg, w * 0.5f + 0.5f)
                }
                23 -> { // Palette Flow: continuous silky gradient conveyor
                    samplePalette(seg, kn - t * (0.35f + intensity * 0.25f))
                }
                24 -> { // Gradient Wave: bold dual-crest wave
                    val w = (sin(kn * PI.toFloat() * 2f - t * 3.2f) * 0.5f + 0.5f)
                    val crest = lerp(c2, c1, w)
                    scaleColor(crest, 0.35f + 0.65f * w)
                }
                30 -> { // Aurora: shifting northern-lights curtain bands
                    val curtain = sin(kn * 5.2f + t * 1.7f) * 0.5f + 0.5f
                    val ribbon = sin(kn * 2.1f - t * 2.6f) * 0.5f + 0.5f
                    lerp(Color(0xFF00FF9D), Color(0xFF8F00FF), ribbon).let {
                        scaleColor(lerp(it, Color(0xFF00D4FF), curtain), 0.35f + 0.65f * curtain)
                    }
                }
                31 -> { // Pacifica: deep ocean swell with bright seafoam wave peaks
                    val swell = ((sin(kn * 4.5f - t * 2.1f) + sin(kn * 7.2f + t * 1.4f)) * 0.25f + 0.5f).coerceIn(0f, 1f)
                    if (swell > 0.78f) lerp(Color(0xFF00B4D8), Color(0xFFE0FFFF), (swell - 0.78f) / 0.22f)
                    else lerp(Color(0xFF001438), Color(0xFF0077B6), swell / 0.78f)
                }
                35 -> { // Cyber Sweep: razor-sharp bouncing neon laser core + tail
                    val p = ((sin(t * 2.8f) + 1f) * 0.5f) * (len - 1)
                    val d = abs(k - p)
                    when {
                        d < 0.75f -> Color.White
                        d < 3.6f -> scaleColor(samplePalette(seg, kn + t * 0.2f), 1f - (d - 0.75f) / 3.0f)
                        else -> scaleColor(c1, 0.08f)
                    }
                }
                25 -> { // Sine Wave
                    val v = ((sin(kn * PI.toFloat() * 2.5f + t * 3f) + 1f) * 0.5f)
                    scaleColor(samplePalette(seg, kn + t * 0.1f), v)
                }
                26 -> { // Ripple
                    val center = len / 2f
                    val radius = (t * 6f) % (center + 4f)
                    val d = abs(k - center)
                    val b = (1f - abs(d - radius) / 1.8f).coerceIn(0f, 1f)
                    scaleColor(samplePalette(seg, radius / len), b)
                }
                27 -> { // Comet
                    val head = ((t * 7f) % len).toInt()
                    val dist = (head + len - k) % len
                    val b = if (dist < 6) 1f - dist / 6f else 0f
                    scaleColor(samplePalette(seg, t * 0.2f), b)
                }
                28 -> { // Bouncing Balls
                    val p1 = ((sin(t * 3.1f) + 1f) * 0.5f) * (len - 1)
                    val p2 = ((sin(t * 4.3f + 1.2f) + 1f) * 0.5f) * (len - 1)
                    var res = Color.Black
                    if (abs(k - p1) < 0.9f) res = addColor(res, c1)
                    if (abs(k - p2) < 0.9f) res = addColor(res, c2)
                    res
                }
                29 -> { // Candle
                    val f = 0.65f + 0.35f * sin(t * 14f + k * 0.5f)
                    scaleColor(Color(0xFFFF6E0F), f)
                }
                32 -> { // Candy Cane
                    val shift = ((t * 4f).toInt()) % 4
                    if ((k + shift) % 4 < 2) c1 else c2
                }
                33 -> { // Loading Bar
                    val prog = ((t * 6f) % (len + 1)).toInt()
                    if (k < prog) samplePalette(seg, kn) else Color.Black
                }
                34 -> { // Heartbeat
                    val phase = ((t * 7f).toInt()) % 24
                    val b = if (phase < 3 || phase in 5..7) 1f else 0.12f
                    scaleColor(c1, b)
                }
                else -> samplePalette(seg, kn + t * 0.2f)
            }
            setPix(k, col)
        }
        return out
    }

    fun simulateTail(
        master: MasterState,
        events: EventConfigState,
        nowMs: Long,
        brake: Boolean,
        left: Boolean,
        right: Boolean,
        hazard: Boolean,
        rideSafe: Boolean,
        brakeStartMs: Long = 0L
    ): SimulatedTailFrame {
        val lh = MutableList(LEDS_PER_SIDE) { Color.Black }
        val rh = MutableList(LEDS_PER_SIDE) { Color.Black }
        val anySignal = brake || left || right || hazard

        if (master.powerOn) {
            val count = master.segmentCount.coerceIn(1, master.segments.size)
            for (i in 0 until count) {
                val seg = master.segments[i]
                if (!seg.enabled) continue
                val start = seg.start.coerceIn(0, LEDS_PER_SIDE - 1)
                val stop = seg.stop.coerceIn(start + 1, LEDS_PER_SIDE)
                val len = stop - start
                if (seg.stripTarget == StripTarget.BOTH_MIRROR || seg.stripTarget == StripTarget.LH_ONLY) {
                    val pixels = renderStripPreview(seg, len, nowMs, isLeftSide = true)
                    for (k in 0 until len) lh[start + k] = pixels[k]
                }
                if (seg.stripTarget == StripTarget.BOTH_MIRROR || seg.stripTarget == StripTarget.RH_ONLY) {
                    val pixels = renderStripPreview(seg, len, nowMs, isLeftSide = false)
                    for (k in 0 until len) rh[start + k] = pixels[k]
                }
            }
            if (rideSafe && !anySignal) {
                val safeCol = if (events.rideSafeMode == 0) Color(0xFF5F0000) else Color.Black
                for (i in 0 until LEDS_PER_SIDE) {
                    lh[i] = safeCol
                    rh[i] = safeCol
                }
            }
        }

        // Apply master brightness
        val bScale = if (!master.powerOn && anySignal) 1f else (master.brightness / 255f)
        for (i in 0 until LEDS_PER_SIDE) {
            lh[i] = scaleColor(lh[i], bScale)
            rh[i] = scaleColor(rh[i], bScale)
        }

        // Safety Overlays
        val brakeCol = Color(events.brakeColor)
        val amberCol = Color(events.turnColor)
        val turnPeriodMs = (920f - (events.turnSpeed / 255f) * 580f).toLong().coerceAtLeast(320L)
        val phaseMs = nowMs % turnPeriodMs
        val p = phaseMs.toFloat() / turnPeriodMs.toFloat()

        fun applyBrake(onLH: Boolean, onRH: Boolean) {
            val dt = (nowMs - brakeStartMs).coerceAtLeast(0L)
            if (events.brakeStyle == 3 && dt < 260L) {
                // Center Slam: blasts outward symmetrically from center LED 8 to 0 & 16
                val half = LEDS_PER_SIDE / 2
                val span = ((dt.toFloat() / 260f) * (half + 1)).toInt()
                for (i in 0 until LEDS_PER_SIDE) {
                    val col = if (abs(i - half) <= span) brakeCol else Color(0xFF1F0000)
                    if (onLH) lh[i] = col
                    if (onRH) rh[i] = col
                }
                return
            }
            val pulsePhase = ((nowMs % 60_000L) / 130f)
            val effectiveCol = when (events.brakeStyle) {
                1 -> if (dt in 0..360 && ((dt / 45L) % 2L) == 1L) Color(0xFF200000) else brakeCol
                2 -> scaleColor(brakeCol, 0.50f + 0.50f * ((sin(pulsePhase) + 1f) * 0.5f))
                else -> brakeCol
            }
            for (i in 0 until LEDS_PER_SIDE) {
                if (onLH) lh[i] = effectiveCol
                if (onRH) rh[i] = effectiveCol
            }
        }

        fun renderTurn(strip: MutableList<Color>) {
            for (i in 0 until LEDS_PER_SIDE) strip[i] = Color.Black
            when (events.turnStyle) {
                1 -> if (p < 0.52f) {
                    for (i in 0 until LEDS_PER_SIDE) strip[i] = amberCol
                }
                2 -> {
                    // Dual Pulse Chase: two 4-LED bullets separated by dark gaps racing 0->16
                    val cycle = (LEDS_PER_SIDE + 4).toFloat()
                    val head = p * cycle
                    for (i in 0 until LEDS_PER_SIDE) {
                        val d1 = ((head - i) % cycle + cycle) % cycle
                        val d2 = ((head - i + cycle * 0.5f) % cycle + cycle) % cycle
                        val d = minOf(d1, d2)
                        if (d in 0f..3.6f) strip[i] = scaleColor(amberCol, 1f - d / 3.6f)
                    }
                }
                3 -> {
                    // 3-Bar Staged Wipe: [0..5] -> [6..11] -> [12..16]
                    if (p < 0.78f) {
                        val maxIdx = when {
                            p < 0.18f -> 5
                            p < 0.36f -> 11
                            else -> 16
                        }
                        for (i in 0..maxIdx) {
                            strip[i] = if (i == 5 || i == 11) scaleColor(amberCol, 0.25f) else amberCol
                        }
                    }
                }
                else -> {
                    // Sequential: smooth 0->16 fill then tail-first 0->16 sweep-off
                    if (p < 0.48f) {
                        val head = ((p / 0.48f) * LEDS_PER_SIDE).toInt()
                        for (i in 0..minOf(head, LEDS_PER_SIDE - 1)) {
                            strip[i] = if (i == head) Color(0xFFFFBE3C) else amberCol
                        }
                    } else if (p < 0.82f) {
                        val tail = (((p - 0.48f) / 0.34f) * LEDS_PER_SIDE).toInt()
                        for (i in tail until LEDS_PER_SIDE) strip[i] = amberCol
                    }
                }
            }
        }

        if (hazard) {
            if (events.hazardStyle == 1) {
                val c = if (phaseMs < turnPeriodMs / 2) amberCol else Color.Black
                for (i in 0 until LEDS_PER_SIDE) { lh[i] = c; rh[i] = c }
            } else if (events.hazardStyle == 2) {
                val half = LEDS_PER_SIDE / 2
                val span = ((phaseMs * (half + 3)) / turnPeriodMs).toInt()
                for (i in 0 until LEDS_PER_SIDE) {
                    val on = phaseMs < turnPeriodMs * 4 / 5 && abs(i - half) <= span
                    val c = if (on) amberCol else Color.Black
                    lh[i] = c; rh[i] = c
                }
            } else {
                renderTurn(lh)
                renderTurn(rh)
            }
        } else {
            if (brake) {
                val onLH = !(left && events.brakeTurnSplit)
                val onRH = !(right && events.brakeTurnSplit)
                applyBrake(onLH, onRH)
            }
            if (left) renderTurn(lh)
            if (right) renderTurn(rh)
        }

        if (master.flipLH) lh.reverse()
        if (master.flipRH) rh.reverse()

        return SimulatedTailFrame(lh, rh, brake, left, right, hazard, rideSafe)
    }

    private fun scaleColor(c: Color, f: Float): Color {
        val k = f.coerceIn(0f, 1f)
        return Color(c.red * k, c.green * k, c.blue * k, 1f)
    }

    private fun addColor(a: Color, b: Color): Color = Color(
        (a.red + b.red).coerceIn(0f, 1f),
        (a.green + b.green).coerceIn(0f, 1f),
        (a.blue + b.blue).coerceIn(0f, 1f),
        1f
    )
}
