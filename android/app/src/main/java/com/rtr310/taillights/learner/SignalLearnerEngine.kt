package com.rtr310.taillights.learner

import android.content.Context
import android.speech.tts.TextToSpeech
import com.rtr310.taillights.model.SignalRuleState
import com.rtr310.taillights.model.SignalSlot
import com.rtr310.taillights.model.SnifferFrame
import java.util.Locale

data class LearnedCandidate(
    val busType: Int, // 1=BLE, 2=CAN
    val frameId: Long,
    val byteIdx: Int,
    val bitmask: Int,
    val baselineValue: Int,
    val activeValue: Int,
    val confidence: String,
    val isSingleBit: Boolean,
    val activePct: Int = 100
) {
    fun toSignalRule(slot: SignalSlot): SignalRuleState = SignalRuleState(
        slot = slot.index,
        enabled = true,
        byteIdx = byteIdx,
        mask = bitmask,
        matchVal = activeValue and bitmask,
        invert = false,
        frameId = frameId
    )
}

object SignalDiffAnalyzer {
    /**
     * Bit-by-bit + whole-byte transition analyzer for both BLE and OBD CAN frames.
     * Detects steady holds, pulsing turn indicators, active-low switches, and bits
     * tucked inside bytes shared with rolling alive counters.
     */
    fun analyzeDiffs(
        baselineFrames: List<SnifferFrame>,
        actionFrames: List<SnifferFrame>
    ): List<LearnedCandidate> {
        if (baselineFrames.isEmpty() || actionFrames.isEmpty()) return emptyList()

        val baseById = baselineFrames.groupBy { it.busType to it.frameId }
        val actById = actionFrames.groupBy { it.busType to it.frameId }
        val results = mutableListOf<LearnedCandidate>()

        for ((key, actList) in actById) {
            val baseList = baseById[key]
            val (busType, frameId) = key
            if (baseList == null) {
                // Frame ID only appeared during the action (event-driven packet)
                val maxDlc = actList.maxOf { it.dlc }
                for (byteIdx in 0 until maxDlc) {
                    if (busType == 1 && (byteIdx == 0 || byteIdx == 1 || byteIdx == 18 || byteIdx == 19)) continue
                    val modeVal = mostCommonByte(actList, byteIdx)
                    if (modeVal != 0) {
                        results.add(
                            LearnedCandidate(
                                busType = busType,
                                frameId = frameId,
                                byteIdx = byteIdx,
                                bitmask = if (modeVal.countOneBits() == 1) modeVal else 0xFF,
                                baselineValue = 0,
                                activeValue = modeVal,
                                confidence = "EVENT FRAME",
                                isSingleBit = (modeVal.countOneBits() == 1),
                                activePct = 100
                            )
                        )
                    }
                }
                continue
            }
            val maxDlc = minOf(baseList.maxOf { it.dlc }, actList.maxOf { it.dlc })

            for (byteIdx in 0 until maxDlc) {
                if (busType == 1 && (byteIdx == 0 || byteIdx == 1 || byteIdx == 18 || byteIdx == 19)) continue

                var foundBitInByte = false
                for (bit in 0..7) {
                    val bitMask = 1 shl bit
                    val baseOnes = baseList.count { (it.data[byteIdx].toInt() and bitMask) != 0 }
                    val actOnes = actList.count { (it.data[byteIdx].toInt() and bitMask) != 0 }
                    val baseFrac = baseOnes.toFloat() / baseList.size
                    val actFrac = actOnes.toFloat() / actList.size

                    // Case 1: Active-high bit toggle (even a single brief pulse or steady hold)
                    if ((baseOnes == 0 && actOnes > 0) || (baseFrac <= 0.18f && actFrac >= 0.28f)) {
                        val pct = (actFrac * 100f).toInt().coerceIn(1, 100)
                        val conf = if (actFrac >= 0.80f) "EXACT BIT" else "PULSE BIT"
                        val baseMode = mostCommonByte(baseList, byteIdx) and bitMask.inv()
                        results.add(
                            LearnedCandidate(
                                busType = busType,
                                frameId = frameId,
                                byteIdx = byteIdx,
                                bitmask = bitMask,
                                baselineValue = baseMode,
                                activeValue = baseMode or bitMask,
                                confidence = conf,
                                isSingleBit = true,
                                activePct = pct
                            )
                        )
                        foundBitInByte = true
                    } else if ((baseOnes == baseList.size && actOnes < actList.size) || (baseFrac >= 0.82f && actFrac <= 0.72f)) {
                        // Case 2: Active-low bit toggle (was idle 1, pulled to 0 on action)
                        val offPct = ((1f - actFrac) * 100f).toInt().coerceIn(1, 100)
                        val conf = if (actFrac <= 0.20f) "EXACT BIT (LOW)" else "PULSE BIT (LOW)"
                        val baseMode = mostCommonByte(baseList, byteIdx) or bitMask
                        results.add(
                            LearnedCandidate(
                                busType = busType,
                                frameId = frameId,
                                byteIdx = byteIdx,
                                bitmask = bitMask,
                                baselineValue = baseMode,
                                activeValue = baseMode and bitMask.inv(),
                                confidence = conf,
                                isSingleBit = true,
                                activePct = offPct
                            )
                        )
                        foundBitInByte = true
                    }
                }

                // Multi-bit / modal byte state transition (e.g. byte[12] 0x00 -> 0x03 or byte[3] enum)
                if (!foundBitInByte) {
                    val baseMode = mostCommonByte(baseList, byteIdx)
                    val actCounts = actList.groupingBy { it.data[byteIdx].toInt() and 0xFF }.eachCount()
                    val nonBase = actCounts.entries.filter { it.key != baseMode }.maxByOrNull { it.value }
                    val baseSet = baseList.map { it.data[byteIdx].toInt() and 0xFF }.toSet()
                    val actSet = actCounts.keys
                    if (nonBase != null && baseSet.size <= 6 && actSet.size <= 6) {
                        val pct = ((nonBase.value.toFloat() / actList.size) * 100f).toInt().coerceIn(0, 100)
                        if (pct >= 20) {
                            val conf = if (baseSet.size == 1 && actSet.size == 1) "EXACT BYTE" else "STATE CHANGE"
                            results.add(
                                LearnedCandidate(
                                    busType = busType,
                                    frameId = frameId,
                                    byteIdx = byteIdx,
                                    bitmask = 0xFF,
                                    baselineValue = baseMode,
                                    activeValue = nonBase.key,
                                    confidence = conf,
                                    isSingleBit = false,
                                    activePct = pct
                                )
                            )
                        }
                    }
                }
            }
        }

        return results
            .distinctBy { listOf(it.busType, it.frameId, it.byteIdx, it.bitmask, it.activeValue and it.bitmask) }
            .sortedWith(
                compareBy<LearnedCandidate> {
                    when (it.confidence) {
                        "EXACT BIT" -> 0
                        "EXACT BIT (LOW)" -> 1
                        "PULSE BIT", "PULSE BIT (LOW)" -> 2
                        "EXACT BYTE" -> 3
                        else -> 4
                    }
                }
                    .thenByDescending { it.activePct }
                    .thenBy { it.frameId }
                    .thenBy { it.byteIdx }
            )
    }

    fun summarizeComparison(baselineFrames: List<SnifferFrame>, actionFrames: List<SnifferFrame>): String {
        val baseCounts = baselineFrames.groupingBy { it.frameId }.eachCount().entries
            .sortedBy { it.key }.joinToString(", ") { "0x%02X(%d)".format(it.key, it.value) }
        val actCounts = actionFrames.groupingBy { it.frameId }.eachCount().entries
            .sortedBy { it.key }.joinToString(", ") { "0x%02X(%d)".format(it.key, it.value) }
        val base11 = baselineFrames.filter { it.frameId == 0x11L && it.data.size > 3 }
            .map { "%02X".format(it.data[3].toInt() and 0xFF) }.toSet().joinToString("/")
        val act11 = actionFrames.filter { it.frameId == 0x11L && it.data.size > 3 }
            .map { "%02X".format(it.data[3].toInt() and 0xFF) }.toSet().joinToString("/")
        return buildString {
            append("Base: ${baseCounts.ifEmpty { "none" }} | Hold: ${actCounts.ifEmpty { "none" }}")
            if (base11.isNotEmpty() || act11.isNotEmpty()) {
                append(" • 0x11[3] idle=[${base11.ifEmpty { "-" }}] hold=[${act11.ifEmpty { "-" }}]")
            }
        }
    }

    private fun mostCommonByte(frames: List<SnifferFrame>, byteIdx: Int): Int {
        return frames
            .groupingBy { it.data[byteIdx].toInt() and 0xFF }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key ?: 0
    }
}

/**
 * Guided signal capture & byte/bit diff engine with optional spoken TTS cues.
 */
class SignalLearnerEngine(context: Context) {

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val baselineFrames = mutableListOf<SnifferFrame>()
    private val actionFrames = mutableListOf<SnifferFrame>()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                ttsReady = true
            }
        }
    }

    fun speak(message: String, enabled: Boolean) {
        if (enabled && ttsReady) {
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "learner_cue")
        }
    }

    fun clear() {
        baselineFrames.clear()
        actionFrames.clear()
    }

    fun recordBaselineFrame(frame: SnifferFrame) {
        baselineFrames.add(frame)
    }

    fun recordActionFrame(frame: SnifferFrame) {
        actionFrames.add(frame)
    }

    fun baselineCount(): Int = baselineFrames.size
    fun actionCount(): Int = actionFrames.size

    fun analyzeDiffs(): List<LearnedCandidate> =
        SignalDiffAnalyzer.analyzeDiffs(baselineFrames, actionFrames)

    fun summarize(): String =
        SignalDiffAnalyzer.summarizeComparison(baselineFrames, actionFrames)

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
    }
}
