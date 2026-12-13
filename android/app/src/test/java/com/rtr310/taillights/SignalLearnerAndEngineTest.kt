package com.rtr310.taillights

import androidx.compose.ui.graphics.Color
import com.rtr310.taillights.ble.TvsProtocolCodec
import com.rtr310.taillights.engine.LedPreviewEngine
import com.rtr310.taillights.learner.SignalDiffAnalyzer
import com.rtr310.taillights.model.EventConfigState
import com.rtr310.taillights.model.LEDS_PER_SIDE
import com.rtr310.taillights.model.MasterState
import com.rtr310.taillights.model.SignalSlot
import com.rtr310.taillights.model.SnifferFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalLearnerAndEngineTest {

    @Test
    fun `ble diff detects single brake bit inside 0x5A11 byte 3 while ignoring noisy RPM`() {
        val base = listOf(
            SnifferFrame(1, 0x11L, 20, ByteArray(20).apply { this[0] = 0x5A; this[1] = 0x11; this[3] = 0x40 }),
            SnifferFrame(1, 0x11L, 20, ByteArray(20).apply { this[0] = 0x5A; this[1] = 0x11; this[3] = 0x40 }),
            // Noisy 0x10 frame with fluctuating RPM byte 18
            SnifferFrame(1, 0x10L, 20, ByteArray(20).apply { this[0] = 0x5A; this[1] = 0x10; this[18] = 10 }),
            SnifferFrame(1, 0x10L, 20, ByteArray(20).apply { this[0] = 0x5A; this[1] = 0x10; this[18] = 20 }),
            SnifferFrame(1, 0x10L, 20, ByteArray(20).apply { this[0] = 0x5A; this[1] = 0x10; this[18] = 30 }),
            SnifferFrame(1, 0x10L, 20, ByteArray(20).apply { this[0] = 0x5A; this[1] = 0x10; this[18] = 40 })
        )
        val action = listOf(
            // Bit 0x08 toggled ON in 0x11[3] -> 0x48
            SnifferFrame(1, 0x11L, 20, ByteArray(20).apply { this[0] = 0x5A; this[1] = 0x11; this[3] = 0x48 }),
            SnifferFrame(1, 0x10L, 20, ByteArray(20).apply { this[0] = 0x5A; this[1] = 0x10; this[18] = 55 })
        )

        val diffs = SignalDiffAnalyzer.analyzeDiffs(base, action)
        assertEquals(1, diffs.size)
        val cand = diffs.first()
        assertEquals(0x11L, cand.frameId)
        assertEquals(3, cand.byteIdx)
        assertEquals(0x08, cand.bitmask)
        assertEquals("EXACT BIT", cand.confidence)

        val rule = cand.toSignalRule(SignalSlot.BLE_FRONT_BRAKE)
        assertTrue(rule.enabled)
        assertEquals(0x08, rule.matchVal)
    }

    @Test
    fun `can diff detects arbitration id and bitmask from obd stream`() {
        val base = listOf(
            SnifferFrame(2, 0x240L, 8, byteArrayOf(0x00, 0x12, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)),
            SnifferFrame(2, 0x240L, 8, byteArrayOf(0x00, 0x12, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        )
        val action = listOf(
            SnifferFrame(2, 0x240L, 8, byteArrayOf(0x00, 0x12, 0x10, 0x00, 0x00, 0x00, 0x00, 0x00))
        )

        val diffs = SignalDiffAnalyzer.analyzeDiffs(base, action)
        assertEquals(1, diffs.size)
        assertEquals(2, diffs.first().busType)
        assertEquals(0x240L, diffs.first().frameId)
        assertEquals(2, diffs.first().byteIdx)
        assertEquals(0x10, diffs.first().bitmask)
    }

    @Test
    fun `17x2 tail simulator handles brake and left turn smart split`() {
        val master = MasterState(powerOn = true, brightness = 255)
        val events = EventConfigState(
            brakeStyle = 0, // solid red
            brakeColor = 0xFFFF0000.toInt(),
            turnStyle = 1, // solid flash
            turnColor = 0xFFFF6A00.toInt(),
            brakeTurnSplit = true
        )

        // Phase 0ms -> turn flash ON on LH, solid brake red on RH
        val frame = LedPreviewEngine.simulateTail(
            master = master,
            events = events,
            nowMs = 50L,
            brake = true,
            left = true,
            right = false,
            hazard = false,
            rideSafe = false
        )

        assertEquals(LEDS_PER_SIDE, frame.lh.size)
        assertEquals(LEDS_PER_SIDE, frame.rh.size)
        assertEquals(Color(0xFFFF6A00.toInt()), frame.lh[0])
        assertEquals(Color(0xFFFF0000.toInt()), frame.rh[0])
    }

    @Test
    fun `tvs keepalive computes checksum before xor and responds to AES challenge`() {
        val ka = TvsProtocolCodec.buildKeepaliveFrame(
            batteryPct = 85,
            signalBars = 4,
            xorObfuscated = true,
            withChecksum = true
        )
        assertEquals(20, ka.size)
        assertEquals(0x5B, ka[0].toInt() and 0xFF)
        assertEquals(0x4A, ka[1].toInt() and 0xFF)
        assertEquals(0xFF, ka[19].toInt() and 0xFF)

        val plainKa = TvsProtocolCodec.descrambleCopy(ka)
        assertEquals(0x44, plainKa[2].toInt() and 0xFF)
        assertEquals(0x04, plainKa[11].toInt() and 0xFF)
        assertEquals(TvsProtocolCodec.computeChecksum(plainKa), plainKa[18].toInt() and 0xFF)

        val challengePlain = ByteArray(20).apply {
            this[0] = 0x9B.toByte()
            this[1] = 0xF2.toByte()
            for (i in 2..17) this[i] = (i * 7).toByte()
            this[18] = TvsProtocolCodec.computeChecksum(this).toByte()
            this[19] = 0xFF.toByte()
        }
        val challengeWire = challengePlain.copyOf().apply {
            for (i in 2..18) this[i] = ((this[i].toInt() and 0xFF) xor 0xEA).toByte()
        }
        assertTrue(TvsProtocolCodec.isChallengeFrame(challengeWire))
        val resp = TvsProtocolCodec.buildChallengeResponse(challengeWire, defaultXor = true)
        val respPlain = TvsProtocolCodec.descrambleCopy(resp)
        assertEquals(0x9A, respPlain[0].toInt() and 0xFF)
        assertEquals(0xF1, respPlain[1].toInt() and 0xFF)
        assertEquals(0xFF, respPlain[19].toInt() and 0xFF)
        assertEquals(TvsProtocolCodec.computeChecksum(respPlain), respPlain[18].toInt() and 0xFF)
    }

    @Test
    fun `security auth command and set security command pack exact SHA256 digest and lengths`() {
        val nonce = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val ownerKey = ByteArray(16) { (it + 10).toByte() }
        val authCmd = TvsProtocolCodec.buildAuthCommand(2, nonce, ownerKey)
        assertEquals(18, authCmd.size)
        assertEquals(0x0D, authCmd[0].toInt() and 0xFF)
        assertEquals(0x02, authCmd[1].toInt() and 0xFF)

        val secCmd = TvsProtocolCodec.buildSetSecurityCommand(2, stealth = true, pin6 = "246810", ownerKey16 = ownerKey)
        assertEquals(25, secCmd.size)
        assertEquals(0x0E, secCmd[0].toInt() and 0xFF)
        assertEquals(2, secCmd[1].toInt() and 0xFF)
        assertEquals(1, secCmd[2].toInt() and 0xFF)
        assertEquals("246810", String(secCmd, 3, 6, Charsets.US_ASCII))
    }

    @Test
    fun `can per-bit learner detects brake bit inside noisy rolling counter and pulsing indicator`() {
        // Baseline has 6 frames where byte[2] low nibble is a rolling counter 0..5, bit 4 (0x10) is always 0
        val base = (0..5).map { cnt ->
            SnifferFrame(2, 0x240L, 8, byteArrayOf(0x00, 0x00, cnt.toByte(), 0x80.toByte(), 0, 0, 0, 0))
        }
        // Action 1: Front brake holds bit 4 (0x10) ON while counter keeps spinning & blinking turn pulses bit 5 (0x20) in 3 of 6 frames
        val action = (0..5).map { cnt ->
            val turnBit = if (cnt % 2 == 0) 0x20 else 0x00
            val activeLowZero = 0x00 // byte[3] bit 7 dropped from 0x80 -> 0x00
            SnifferFrame(2, 0x240L, 8, byteArrayOf(0x00, 0x00, (cnt or 0x10 or turnBit).toByte(), activeLowZero.toByte(), 0, 0, 0, 0))
        }

        val diffs = SignalDiffAnalyzer.analyzeDiffs(base, action)
        assertTrue(diffs.any { it.frameId == 0x240L && it.byteIdx == 2 && it.bitmask == 0x10 && it.confidence == "EXACT BIT" })
        assertTrue(diffs.any { it.frameId == 0x240L && it.byteIdx == 2 && it.bitmask == 0x20 && it.confidence == "PULSE BIT" })
        assertTrue(diffs.any { it.frameId == 0x240L && it.byteIdx == 3 && it.bitmask == 0x80 && it.confidence == "EXACT BIT (LOW)" })
    }

    @Test
    fun `ble learner catches event-only 0x11 frames and single-frame bit pulses`() {
        val base = listOf(
            SnifferFrame(1, 0x10L, 20, ByteArray(20).apply { this[0] = 0x5A; this[1] = 0x10; this[2] = 0 }),
            SnifferFrame(1, 0x10L, 20, ByteArray(20).apply { this[0] = 0x5A; this[1] = 0x10; this[2] = 0 })
        )
        // 0x11 did not appear in baseline, appears only when brake pulls bit 0x04 in byte 3
        val action = listOf(
            SnifferFrame(1, 0x10L, 20, ByteArray(20).apply { this[0] = 0x5A; this[1] = 0x10; this[2] = 0 }),
            SnifferFrame(1, 0x11L, 20, ByteArray(20).apply { this[0] = 0x5A; this[1] = 0x11; this[3] = 0x04 })
        )
        val diffs = SignalDiffAnalyzer.analyzeDiffs(base, action)
        assertTrue(diffs.any { it.frameId == 0x11L && it.byteIdx == 3 && it.bitmask == 0x04 && it.confidence == "EVENT FRAME" })
    }
}
