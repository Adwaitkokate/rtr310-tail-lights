package com.rtr310.taillights.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rtr310.taillights.ble.BikeBridgeState
import com.rtr310.taillights.learner.LearnedCandidate
import com.rtr310.taillights.model.PitwallLiveState
import com.rtr310.taillights.model.SignalConfigState
import com.rtr310.taillights.model.SignalRuleState
import com.rtr310.taillights.model.SignalSlot
import com.rtr310.taillights.model.SnifferFrame
import com.rtr310.taillights.model.SnifferIdRow
import com.rtr310.taillights.model.TelemetryStatus
import com.rtr310.taillights.ui.components.CockpitSectionHeader
import com.rtr310.taillights.ui.components.CockpitValueBadge
import com.rtr310.taillights.ui.components.FluidPillSwitch
import com.rtr310.taillights.ui.components.HairlineDivider
import com.rtr310.taillights.ui.components.MachinedCard
import com.rtr310.taillights.ui.components.springClickable
import com.rtr310.taillights.ui.theme.AppColors
import com.rtr310.taillights.ui.theme.AppFonts
import com.rtr310.taillights.viewmodel.LearnerStage
import kotlinx.coroutines.delay

private data class ByteInspectSelection(
    val row: SnifferIdRow,
    val byteIdx: Int
)

private data class PitwallBitTarget(
    val frameId: Long,
    val byteIdx: Int,
    val currentByteVal: Int,
    val initialBit: Int
)

@Composable
fun SignalLearnerScreen(
    stage: LearnerStage,
    targetSlot: SignalSlot,
    ttsEnabled: Boolean,
    progressText: String,
    candidates: List<LearnedCandidate>,
    signalConfig: SignalConfigState,
    telemetry: TelemetryStatus,
    pitwall: PitwallLiveState,
    bridgeState: BikeBridgeState,
    bridgeDetail: String,
    snifferFeed: List<SnifferFrame>,
    snifferTable: List<SnifferIdRow>,
    snifferStreamActive: Boolean,
    snifferPaused: Boolean,
    noiseFilterActive: Boolean,
    noiseCapturing: Boolean,
    onTogglePhoneBridge: (Boolean) -> Unit,
    onResetPitwallWatch: () -> Unit,
    onSelectTarget: (SignalSlot) -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onStartGuidedLearn: () -> Unit,
    onStopLearner: () -> Unit,
    onApplyCandidate: (LearnedCandidate) -> Unit,
    onAssignManualRule: (SignalSlot, Long, Int, Int, Int, Boolean) -> Unit,
    onUpdateRule: (SignalRuleState) -> Unit,
    onToggleSnifferMonitor: (Boolean) -> Unit,
    onToggleSnifferPaused: () -> Unit,
    onToggleNoiseFilter: (Boolean) -> Unit,
    onClearSniffer: () -> Unit,
    onOpenTestTab: () -> Unit
) {
    var inspectedByte by remember { mutableStateOf<ByteInspectSelection?>(null) }
    var pitwallPickBit by remember { mutableStateOf<PitwallBitTarget?>(null) }
    var showRawLog by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(snifferStreamActive, pitwall.rxCount11) {
        if (snifferStreamActive || bridgeState == BikeBridgeState.STREAMING) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(250)
            }
        } else {
            nowMs = System.currentTimeMillis()
        }
    }

    val bridgeRunning = bridgeState != BikeBridgeState.OFF && bridgeState != BikeBridgeState.ERROR
    val bleSlots = remember { SignalSlot.entries.filter { !it.isCan } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // 1. Live Pitwall Monitor (Direct 5A 11 real-time actuation inside app)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Live pitwall (0x5A BLE)",
                subtitle = if (pitwall.hasFrame11) "${pitwall.rxCount11} 0x11 switch frames" else bridgeDetail,
                trailing = {
                    CockpitValueBadge(
                        text = when {
                            bridgeState == BikeBridgeState.STREAMING -> "Phone live"
                            bridgeRunning -> "Connecting"
                            else -> "Bridge off"
                        },
                        accent = if (bridgeState == BikeBridgeState.STREAMING) AppColors.Emerald else AppColors.MotoAmber
                    )
                }
            )
            MachinedCard(accentGlow = if (bridgeState == BikeBridgeState.STREAMING) AppColors.Emerald else null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (bridgeRunning) bridgeDetail else "Connect / co-listen to TVSRTR310FIB0737",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Speed ${pitwall.speedKph} kph  •  ${pitwall.rpm} RPM  •  ${if (pitwall.batteryVolts > 0f) "%.1fV".format(pitwall.batteryVolts) else "--"}",
                            color = AppColors.TextSecondary,
                            fontFamily = AppFonts.TelemetryMono,
                            fontSize = 10.sp
                        )
                    }
                    ChoiceChip(if (bridgeRunning) "Stop" else "Start", bridgeRunning) {
                        onTogglePhoneBridge(!bridgeRunning)
                    }
                }

                HairlineDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("0x5A 0x11 Byte[3] — Brake / Kill / Switch Bits", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (pitwall.hasFrame11) {
                                "0x%02X (%s) — tap any changed bit to assign".format(
                                    pitwall.byte3,
                                    pitwall.byte3.toString(2).padStart(8, '0')
                                )
                            } else {
                                "Waiting for 0x5A 0x11 frames from cluster..."
                            },
                            color = AppColors.NeonCyan,
                            fontFamily = AppFonts.TelemetryMono,
                            fontSize = 10.sp
                        )
                    }
                    if (pitwall.changedMaskByte3 != 0) {
                        Text(
                            "Reset",
                            color = AppColors.MotoAmber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.springClickable { onResetPitwallWatch() }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (b in 7 downTo 0) {
                        val bitMask = 1 shl b
                        val isOne = (pitwall.byte3 and bitMask) != 0
                        val changed = (pitwall.changedMaskByte3 and bitMask) != 0
                        val bgCol = when {
                            changed && isOne -> AppColors.Emerald.copy(alpha = 0.28f)
                            changed -> AppColors.MotoAmber.copy(alpha = 0.24f)
                            isOne -> AppColors.NeonCyan.copy(alpha = 0.16f)
                            else -> AppColors.BgObsidian
                        }
                        val brdCol = when {
                            changed -> AppColors.Emerald
                            isOne -> AppColors.NeonCyan.copy(alpha = 0.55f)
                            else -> Color.White.copy(alpha = 0.08f)
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(bgCol)
                                .border(if (changed) 1.2.dp else 0.7.dp, brdCol, RoundedCornerShape(8.dp))
                                .springClickable {
                                    pitwallPickBit = PitwallBitTarget(0x11L, 3, pitwall.byte3, b)
                                }
                                .padding(vertical = 6.dp)
                        ) {
                            Text("b$b", color = AppColors.TextSecondary, fontSize = 9.sp, fontFamily = AppFonts.TelemetryMono)
                            Text(
                                text = if (isOne) "1" else "0",
                                color = if (changed) AppColors.Emerald else if (isOne) AppColors.NeonCyan else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = AppFonts.TelemetryMono
                            )
                            val tag = when (b) {
                                7 -> "KILL"
                                6 -> "STND"
                                1 -> "BRK"
                                else -> "·"
                            }
                            Text(
                                text = tag,
                                color = if (b == 1 || b == 6 || b == 7) AppColors.TextSecondary else AppColors.TextSecondary.copy(alpha = 0.35f),
                                fontSize = 7.sp,
                                fontFamily = AppFonts.TelemetryMono
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppColors.BgObsidian)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val indText = when (pitwall.byte12) {
                        0x01 -> "RIGHT (01)"
                        0x02 -> "LEFT (02)"
                        0x03 -> "HAZARD (03)"
                        else -> "OFF (%02X)".format(pitwall.byte12)
                    }
                    Text(
                        "Byte[12] Turn: $indText",
                        color = if (pitwall.byte12 in 1..3) AppColors.MotoAmber else AppColors.TextSecondary,
                        fontFamily = AppFonts.TelemetryMono,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Byte[17] Mode: 0x%02X".format(pitwall.byte17),
                        color = AppColors.TextSecondary,
                        fontFamily = AppFonts.TelemetryMono,
                        fontSize = 11.sp
                    )
                }

                if (pitwall.recentEvents.isNotEmpty()) {
                    HairlineDivider()
                    Text("Live 0x5A 0x11 delta tape:", color = AppColors.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        pitwall.recentEvents.take(6).forEach { ev ->
                            Text(
                                text = ev,
                                color = AppColors.Emerald,
                                fontFamily = AppFonts.TelemetryMono,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }

        // 2. Fixed Guided BLE Capture (Reads Phone Bridge directly at 50 Hz)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Guided BLE capture",
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CockpitValueBadge(targetSlot.label.removePrefix("BLE "), AppColors.NeonCyan)
                        Text(
                            text = "Test tab ->",
                            color = AppColors.VoltLime,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.springClickable { onOpenTestTab() }
                        )
                    }
                }
            )
            MachinedCard(
                accentGlow = when (stage) {
                    LearnerStage.BASELINE -> AppColors.NeonCyan
                    LearnerStage.ACTION -> AppColors.MotoAmber
                    LearnerStage.REVIEW -> AppColors.Emerald
                    LearnerStage.IDLE -> null
                }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    bleSlots.forEach { slot ->
                        val mapped = signalConfig.rules.getOrNull(slot.index)?.enabled == true
                        val rawLbl = slot.label.removePrefix("BLE ")
                        ChoiceChip(
                            label = if (mapped) "$rawLbl ✓" else rawLbl,
                            selected = slot == targetSlot
                        ) { onSelectTarget(slot) }
                    }
                }

                HairlineDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.RecordVoiceOver, null, tint = AppColors.NeonCyan, modifier = Modifier.size(18.dp))
                        Text("Spoken voice prompts", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    FluidPillSwitch(
                        checked = ttsEnabled,
                        onCheckedChange = onToggleTts,
                        activeColor = AppColors.NeonCyan
                    )
                }

                val bannerCol = when (stage) {
                    LearnerStage.BASELINE -> AppColors.NeonCyan
                    LearnerStage.ACTION -> AppColors.MotoAmber
                    LearnerStage.REVIEW -> AppColors.Emerald
                    LearnerStage.IDLE -> AppColors.TextSecondary
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(bannerCol.copy(alpha = 0.12f))
                        .padding(12.dp)
                ) {
                    Text(progressText, color = bannerCol, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }

                val running = stage == LearnerStage.BASELINE || stage == LearnerStage.ACTION
                Button(
                    onClick = { if (running) onStopLearner() else onStartGuidedLearn() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (running) AppColors.RacingRed else AppColors.VoltLime,
                        contentColor = if (running) Color.White else AppColors.OnVolt
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(if (running) Icons.Rounded.Stop else Icons.Rounded.AutoFixHigh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(
                        if (running) "Stop capture" else "Start guided capture (3s idle + 4s hold)",
                        fontFamily = AppFonts.UiSans,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 3. Detected Transitions
        AnimatedVisibility(
            visible = candidates.isNotEmpty(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CockpitSectionHeader(
                    title = "Detected bit & byte changes",
                    subtitle = "Tap Save, then verify live in Test tab"
                )
                MachinedCard(accentGlow = AppColors.Emerald) {
                    candidates.take(10).forEachIndexed { idx, cand ->
                        if (idx > 0) HairlineDivider()
                        val bitIdx = if (cand.isSingleBit) Integer.numberOfTrailingZeros(cand.bitmask) else -1
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    buildString {
                                        append("BLE 0x${cand.frameId.toString(16).uppercase()}")
                                        append(" byte[${cand.byteIdx}]")
                                        if (bitIdx in 0..7) append(" bit $bitIdx")
                                    },
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = AppFonts.TelemetryMono
                                )
                                Text(
                                    "${cand.confidence} (${cand.activePct}%)  0x%02X -> 0x%02X  mask 0x%02X".format(
                                        cand.baselineValue, cand.activeValue, cand.bitmask
                                    ),
                                    color = AppColors.NeonCyan,
                                    fontSize = 11.sp,
                                    fontFamily = AppFonts.TelemetryMono
                                )
                            }
                            Button(
                                onClick = { onApplyCandidate(cand) },
                                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Emerald),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = Color.Black, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Save", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        // 4. Live Grouped BLE 0x5A Matrix
        val tableRowsForBle = snifferTable.filter { it.busType == 1 }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Live 0x5A frame matrix",
                subtitle = "${tableRowsForBle.size} BLE frame IDs — tap any glowing byte to map",
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        ChoiceChip(if (snifferStreamActive) "Stop" else "Start", snifferStreamActive) {
                            onToggleSnifferMonitor(!snifferStreamActive)
                        }
                        if (snifferStreamActive) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(AppColors.CardDark)
                                    .border(0.6.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(9.dp))
                                    .springClickable { onToggleSnifferPaused() }
                                    .padding(7.dp)
                            ) {
                                Icon(
                                    if (snifferPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                    null,
                                    tint = AppColors.NeonCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Text(
                            "Clear",
                            color = AppColors.TextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .springClickable { onClearSniffer() }
                                .padding(horizontal = 4.dp)
                        )
                    }
                }
            )
            MachinedCard(accentGlow = if (snifferStreamActive || bridgeState == BikeBridgeState.STREAMING) AppColors.NeonCyan else null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (noiseCapturing) "Sampling idle chatter (2.5s)..." else "Mute idle spinning bytes",
                            color = if (noiseCapturing) AppColors.MotoAmber else AppColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Dims RPM/speed counters so brake & switch bytes glow cleanly",
                            color = AppColors.TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    FluidPillSwitch(
                        checked = noiseFilterActive,
                        onCheckedChange = { onToggleNoiseFilter(it) },
                        activeColor = AppColors.MotoAmber
                    )
                }

                HairlineDivider()

                if (tableRowsForBle.isEmpty()) {
                    Text(
                        text = "Start Phone Bridge above to view live 0x5A 0x10 / 0x11 / 0x18 bytes immediately.",
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        tableRowsForBle.take(16).forEachIndexed { idx, row ->
                            if (idx > 0) HairlineDivider()
                            val recentRow = row.byteChangedAtMs.any { t -> (nowMs - t) < 1600L }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "0x5A 0x${row.frameId.toString(16).uppercase().padStart(2, '0')} (${row.dlc}B)",
                                        color = if (recentRow) AppColors.MotoAmber else Color.White,
                                        fontFamily = AppFonts.TelemetryMono,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${row.rxCount} rx",
                                        color = AppColors.TextSecondary,
                                        fontFamily = AppFonts.TelemetryMono,
                                        fontSize = 10.sp
                                    )
                                }

                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    val len = minOf(row.dlc, row.data.size)
                                    for (bIdx in 0 until len) {
                                        val isNoisy = (row.noisyByteMask and (1 shl bIdx)) != 0
                                        val justChanged = (nowMs - row.byteChangedAtMs[bIdx]) < 1600L
                                        val bg = when {
                                            justChanged -> AppColors.MotoAmber.copy(alpha = 0.24f)
                                            isNoisy -> AppColors.BgObsidian.copy(alpha = 0.55f)
                                            else -> AppColors.BgObsidian
                                        }
                                        val brd = if (justChanged) AppColors.MotoAmber else Color.White.copy(alpha = 0.08f)
                                        val txtCol = when {
                                            justChanged -> AppColors.MotoAmber
                                            isNoisy -> AppColors.TextSecondary.copy(alpha = 0.55f)
                                            else -> AppColors.NeonCyan
                                        }
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(bg)
                                                .border(0.7.dp, brd, RoundedCornerShape(8.dp))
                                                .springClickable { inspectedByte = ByteInspectSelection(row, bIdx) }
                                                .padding(horizontal = 7.dp, vertical = 4.dp)
                                        ) {
                                            Text("[$bIdx]", color = AppColors.TextSecondary, fontSize = 8.sp, fontFamily = AppFonts.TelemetryMono)
                                            Text(
                                                "%02X".format(row.data[bIdx].toInt() and 0xFF),
                                                color = txtCol,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = AppFonts.TelemetryMono
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (snifferFeed.isNotEmpty()) {
                    HairlineDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .springClickable { showRawLog = !showRawLog },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Raw chronological frames (${snifferFeed.size})", color = AppColors.TextSecondary, fontSize = 11.sp)
                        Text(if (showRawLog) "Hide" else "Show", color = AppColors.NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    AnimatedVisibility(visible = showRawLog) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            snifferFeed.take(16).forEach { f ->
                                Text(
                                    text = "BLE 0x${f.frameId.toString(16).uppercase().padStart(2, '0')}: ${f.hexPayload()}",
                                    color = AppColors.TextSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = AppFonts.TelemetryMono
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Saved BLE Mappings
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(title = "Saved BLE mappings")
            MachinedCard {
                val bleRules = signalConfig.rules.filter { !SignalSlot.byIndex(it.slot).isCan }
                bleRules.forEachIndexed { idx, rule ->
                    if (idx > 0) HairlineDivider()
                    val slot = SignalSlot.byIndex(rule.slot)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(slot.label.removePrefix("BLE "), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (rule.mask != 0) {
                                    "0x5A 0x${rule.frameId.toString(16).uppercase()} [${rule.byteIdx}] & 0x%02X == 0x%02X".format(
                                        rule.mask, rule.matchVal
                                    ) + if (rule.invert) " (INV)" else ""
                                } else "Not mapped",
                                color = if (rule.enabled) AppColors.NeonCyan else AppColors.TextSecondary,
                                fontSize = 11.sp,
                                fontFamily = AppFonts.TelemetryMono
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (rule.mask != 0) {
                                ChoiceChip("Inv", rule.invert) {
                                    onUpdateRule(rule.copy(invert = !rule.invert))
                                }
                            }
                            FluidPillSwitch(
                                checked = rule.enabled,
                                onCheckedChange = { onUpdateRule(rule.copy(enabled = it)) },
                                activeColor = AppColors.Emerald
                            )
                        }
                    }
                }
            }
        }
    }

    // Quick Pitwall Bit Assignment Dialog
    pitwallPickBit?.let { pick ->
        val bitMask = 1 shl pick.initialBit
        val curIsOne = (pick.currentByteVal and bitMask) != 0
        var chosenSlot by remember(pick) { mutableStateOf(SignalSlot.BLE_FRONT_BRAKE) }
        var matchOne by remember(pick) { mutableStateOf(curIsOne) }
        var invertRule by remember(pick) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { pitwallPickBit = null },
            containerColor = AppColors.CardDark,
            title = {
                Text(
                    "Assign 0x5A 0x11 byte[${pick.byteIdx}] bit ${pick.initialBit}",
                    color = Color.White,
                    fontFamily = AppFonts.TelemetryMono,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Mask: 0x%02X  •  Current state: ${if (curIsOne) "1" else "0"}".format(bitMask),
                        color = AppColors.NeonCyan,
                        fontFamily = AppFonts.TelemetryMono,
                        fontSize = 12.sp
                    )
                    Text("Control:", color = AppColors.TextSecondary, fontSize = 11.sp)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            SignalSlot.BLE_FRONT_BRAKE,
                            SignalSlot.BLE_REAR_BRAKE,
                            SignalSlot.BLE_KILL_SW,
                            SignalSlot.BLE_SIDE_STAND,
                            SignalSlot.BLE_LEFT_IND,
                            SignalSlot.BLE_RIGHT_IND,
                            SignalSlot.BLE_HAZARD
                        ).forEach { s ->
                            ChoiceChip(s.label.removePrefix("BLE "), chosenSlot == s) { chosenSlot = s }
                        }
                    }

                    Text("Active when bit equals:", color = AppColors.TextSecondary, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip("Bit = 1 (0x%02X)".format(bitMask), matchOne) {
                            matchOne = true
                            invertRule = false
                        }
                        ChoiceChip("Bit = 0 (0x00)", !matchOne) {
                            matchOne = false
                            invertRule = false
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val matchVal = if (matchOne) bitMask else 0
                    onAssignManualRule(chosenSlot, pick.frameId, pick.byteIdx, bitMask, matchVal, invertRule)
                    pitwallPickBit = null
                }) {
                    Text("Save & Sync ESP32", color = AppColors.Emerald, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pitwallPickBit = null }) {
                    Text("Cancel", color = AppColors.TextSecondary)
                }
            }
        )
    }

    // Matrix Byte Inspector Dialog
    inspectedByte?.let { sel ->
        val byteVal = sel.row.data[sel.byteIdx].toInt() and 0xFF
        var chosenBit by remember(sel) { mutableIntStateOf(-1) }
        var chosenInvert by remember(sel) { mutableStateOf(false) }
        var chosenSlot by remember(sel) { mutableStateOf(targetSlot) }

        AlertDialog(
            onDismissRequest = { inspectedByte = null },
            containerColor = AppColors.CardDark,
            title = {
                Text(
                    "0x5A 0x${sel.row.frameId.toString(16).uppercase()} byte[${sel.byteIdx}] = 0x%02X".format(byteVal),
                    color = Color.White,
                    fontFamily = AppFonts.TelemetryMono,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Binary: ${byteVal.toString(2).padStart(8, '0')}  (Tap bit 7..0 or full byte)",
                        color = AppColors.NeonCyan,
                        fontFamily = AppFonts.TelemetryMono,
                        fontSize = 11.sp
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ChoiceChip("All (0xFF)", chosenBit == -1) { chosenBit = -1 }
                        for (b in 7 downTo 0) {
                            val isOn = (byteVal and (1 shl b)) != 0
                            ChoiceChip("b$b=${if (isOn) 1 else 0}", chosenBit == b) { chosenBit = b }
                        }
                    }

                    Text("Assign to control:", color = AppColors.TextSecondary, fontSize = 11.sp)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        bleSlots.forEach { s ->
                            ChoiceChip(s.label.removePrefix("BLE "), chosenSlot == s) {
                                chosenSlot = s
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Invert (active when != current)", color = AppColors.TextPrimary, fontSize = 12.sp)
                        FluidPillSwitch(chosenInvert, onCheckedChange = { chosenInvert = it }, activeColor = AppColors.MotoAmber)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val mask = if (chosenBit in 0..7) (1 shl chosenBit) else 0xFF
                    val match = byteVal and mask
                    onAssignManualRule(chosenSlot, sel.row.frameId, sel.byteIdx, mask, match, chosenInvert)
                    inspectedByte = null
                }) {
                    Text("Save Rule", color = AppColors.Emerald, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedByte = null }) {
                    Text("Close", color = AppColors.TextSecondary)
                }
            }
        )
    }
}
