package com.rtr310.taillights.ble

import java.security.MessageDigest
import java.util.Calendar
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Codec and AES-CTR challenge solver for TVS Apache RTR 310 / SmartXonnect BLE (20-byte frames).
 */
object TvsProtocolCodec {

    private const val XOR_KEY = 0xEA

    private val AES_KEY_OFFICIAL = byteArrayOf(
        0x7A, 0xA3.toByte(), 0x20, 0x4D, 0x16, 0x1D, 0xB5.toByte(), 0x25,
        0xF4.toByte(), 0xEB.toByte(), 0x20, 0x4F, 0xBC.toByte(), 0xD7.toByte(), 0x3D, 0xD4.toByte()
    )

    fun computeChecksum(frame: ByteArray): Int {
        if (frame.size < 18) return 0
        var sum = 0
        for (i in 0..17) {
            sum += frame[i].toInt() and 0xFF
        }
        return (255 - (sum and 0xFF)) and 0xFF
    }

    fun descrambleCopy(raw: ByteArray): ByteArray {
        val out = raw.copyOf()
        val end = minOf(18, out.size - 1)
        for (i in 2..end) {
            out[i] = ((out[i].toInt() and 0xFF) xor XOR_KEY).toByte()
        }
        return out
    }

    fun decodeToPlain20(raw: ByteArray): ByteArray {
        val plain = ByteArray(20)
        val descr = ByteArray(20)
        val cpy = minOf(20, raw.size)
        System.arraycopy(raw, 0, plain, 0, cpy)
        System.arraycopy(raw, 0, descr, 0, cpy)
        val end = minOf(18, cpy - 1)
        for (i in 2..end) {
            descr[i] = ((descr[i].toInt() and 0xFF) xor XOR_KEY).toByte()
        }
        val plainChkOk = (plain[18].toInt() and 0xFF) == computeChecksum(plain)
        val descrChkOk = (descr[18].toInt() and 0xFF) == computeChecksum(descr)
        return when {
            plainChkOk && !descrChkOk -> plain
            !descrChkOk && (plain[18].toInt() and 0xFF) == 0 && (raw.getOrNull(18)?.toInt()?.and(0xFF) ?: 0) != XOR_KEY -> plain
            else -> descr
        }
    }

    fun batteryPercentToBars(batteryPct: Int): Int {
        val clamped = batteryPct.coerceIn(0, 100)
        return when {
            clamped >= 80 -> 4
            clamped >= 55 -> 3
            clamped >= 30 -> 2
            clamped >= 10 -> 1
            else -> 0
        }
    }

    fun buildKeepaliveFrame(
        batteryPct: Int = 85,
        signalBars: Int = 4,
        calendar: Calendar = Calendar.getInstance(),
        networkType: Int = 4,
        xorObfuscated: Boolean = true,
        withChecksum: Boolean = true
    ): ByteArray {
        val frame = ByteArray(20)
        val battBars = batteryPercentToBars(batteryPct)
        val sig = signalBars.coerceIn(0, 4)

        val hour12 = calendar.get(Calendar.HOUR).let { if (it == 0) 12 else it }
        val minute = calendar.get(Calendar.MINUTE)
        val second = calendar.get(Calendar.SECOND)
        val amPm = if (calendar.get(Calendar.AM_PM) == Calendar.PM) 1 else 0
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val month = calendar.get(Calendar.MONTH) + 1
        val year = calendar.get(Calendar.YEAR) % 100

        frame[0] = 0x5B
        frame[1] = 0x4A
        frame[2] = ((sig shl 4) or battBars).toByte()
        frame[6] = hour12.toByte()
        frame[7] = minute.toByte()
        frame[8] = second.toByte()
        frame[9] = amPm.toByte()
        frame[11] = networkType.toByte()
        frame[12] = day.toByte()
        frame[13] = month.toByte()
        frame[14] = year.toByte()
        frame[18] = if (withChecksum) computeChecksum(frame).toByte() else 0x00
        frame[19] = 0xFF.toByte()

        if (xorObfuscated) {
            for (i in 2..18) {
                frame[i] = ((frame[i].toInt() and 0xFF) xor XOR_KEY).toByte()
            }
        }
        return frame
    }

    fun buildGreetingFrame(
        tag: String = "RTR310",
        xorObfuscated: Boolean = true,
        withChecksum: Boolean = true
    ): ByteArray {
        val frame = ByteArray(20)
        frame[0] = 0x5B
        frame[1] = 0x52
        val bytes = tag.toByteArray(Charsets.US_ASCII)
        val len = minOf(bytes.size, 16)
        System.arraycopy(bytes, 0, frame, 2, len)
        frame[18] = if (withChecksum) computeChecksum(frame).toByte() else 0x00
        frame[19] = 0xFF.toByte()

        if (xorObfuscated) {
            for (i in 2..18) {
                frame[i] = ((frame[i].toInt() and 0xFF) xor XOR_KEY).toByte()
            }
        }
        return frame
    }

    fun isChallengeFrame(raw: ByteArray): Boolean {
        if (raw.size < 19) return false
        val b0 = raw[0].toInt() and 0xFF
        val b1 = raw[1].toInt() and 0xFF
        return (b0 == 0x9B || b0 == 0x9A) && (b1 == 0xF2 || (b1 xor XOR_KEY) == 0xF2)
    }

    fun buildChallengeResponse(raw: ByteArray, defaultXor: Boolean = true): ByteArray {
        val padded = if (raw.size >= 20) raw.copyOf(20) else raw.copyOf(20)
        val descr = descrambleCopy(padded)

        val plainChk = padded.size >= 19 && (padded[18].toInt() and 0xFF) == computeChecksum(padded)
        val descrChk = descr.size >= 19 && (descr[18].toInt() and 0xFF) == computeChecksum(descr)
        val useXor = descrChk || (!plainChk && defaultXor)
        val challenge = if (useXor) descr else padded

        val iv = challenge.copyOfRange(2, 18)
        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(AES_KEY_OFFICIAL, "AES"), IvParameterSpec(iv))
        val out = cipher.doFinal(iv)

        val resp = ByteArray(20)
        resp[0] = 0x9A.toByte()
        resp[1] = 0xF1.toByte()
        System.arraycopy(out, 0, resp, 2, minOf(16, out.size))
        resp[18] = if (plainChk || descrChk || defaultXor) computeChecksum(resp).toByte() else 0x00
        resp[19] = 0xFF.toByte()

        if (useXor) {
            for (i in 2..18) {
                resp[i] = ((resp[i].toInt() and 0xFF) xor XOR_KEY).toByte()
            }
        }
        return resp
    }

    fun clusterDiagLabel(stage: Int): String = when (stage) {
        0 -> "ESP32 scanning for TVSRTR310FIB0737"
        1 -> "Cluster found, opening BLE link"
        2 -> "GATT connected, checking TVS services"
        3 -> "Securing & bonding BLE link"
        4 -> "Subscribed to TVS notify stream"
        5 -> "Keepalive sent (waiting bike RX)"
        6 -> "ESP32 <-> Bike stream active"
        7 -> "Enter 6-digit passkey shown on TFT"
        8 -> "TVS service UUID not found on target"
        9 -> "Phone bike bridge active"
        else -> "Stage $stage"
    }

    fun buildAuthDigest16(nonce8: ByteArray, secret: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(nonce8, 0, minOf(8, nonce8.size))
        md.update(secret)
        return md.digest().copyOfRange(0, 16)
    }

    fun buildAuthCommand(authType: Int, nonce8: ByteArray, secret: ByteArray): ByteArray {
        val digest = buildAuthDigest16(nonce8, secret)
        val pkt = ByteArray(18)
        pkt[0] = 0x0D
        pkt[1] = authType.toByte()
        System.arraycopy(digest, 0, pkt, 2, 16)
        return pkt
    }

    fun buildSetSecurityCommand(lockMode: Int, stealth: Boolean, pin6: String, ownerKey16: ByteArray): ByteArray {
        val pkt = ByteArray(25)
        pkt[0] = 0x0E
        pkt[1] = lockMode.coerceIn(0, 2).toByte()
        pkt[2] = if (stealth) 1 else 0
        val cleanPin = pin6.filter { it.isDigit() }.padEnd(6, '0').take(6)
        System.arraycopy(cleanPin.toByteArray(Charsets.US_ASCII), 0, pkt, 3, 6)
        System.arraycopy(ownerKey16.copyOf(16), 0, pkt, 9, 16)
        return pkt
    }
}
