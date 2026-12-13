package com.rtr310.taillights.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rtr310.taillights.engine.SimulatedTailFrame
import com.rtr310.taillights.model.SignalActionEvent
import com.rtr310.taillights.model.SignalConfigState
import com.rtr310.taillights.model.SignalSlot
import com.rtr310.taillights.model.TelemetryStatus
import com.rtr310.taillights.ui.components.CockpitSectionHeader
import com.rtr310.taillights.ui.components.CockpitValueBadge
import com.rtr310.taillights.ui.components.FluidPillSwitch
import com.rtr310.taillights.ui.components.HairlineDivider
import com.rtr310.taillights.ui.components.MachinedCard
import com.rtr310.taillights.ui.components.Rtr310TailVisualizer
import com.rtr310.taillights.ui.components.SlidingChoicePill
import com.rtr310.taillights.ui.components.springClickable
import com.rtr310.taillights.ui.theme.AppColors
import com.rtr310.taillights.ui.theme.AppFonts

@Composable
fun TestBenchScreen(
    telemetry: TelemetryStatus,
    signals: SignalConfigState,
    simFrame: SimulatedTailFrame,
    masterPowerOn: Boolean,
    testOverrideMask: Int,
    verifiedSignals: Set<String>,
    eventLog: List<SignalActionEvent>,
    isConnected: Boolean,
    onToggleTest: (Int) -> Unit,
    onToggleTestMode: (Boolean) -> Unit,
    onClearVerification: () -> Unit,
    onOpenLearner: () -> Unit
) {
    fun ruleText(bleSlot: SignalSlot): String {
        val r = signals.rules.getOrNull(bleSlot.index)
        return if (r != null && r.enabled) {
            "0x${r.frameId.toString(16).uppercase()}[${r.byteIdx}] & 0x%02X".format(r.mask) + if (r.invert) " INV" else ""
        } else {
            "Not mapped"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // 1. Live Bike Tail & Bus Mirror
        Rtr310TailVisualizer(
            frame = simFrame,
            masterPowerOn = masterPowerOn,
            testOverrideMask = testOverrideMask,
            onToggleTest = onToggleTest
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(AppColors.CardDark)
                .border(0.6.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MetricMini("MODE", if (telemetry.clusterConnected) "Bridge Live" else telemetry.activeSource.label, if (telemetry.clusterConnected) AppColors.Emerald else AppColors.TextSecondary)
            MetricMini("BLE", "${telemetry.bleFps} Hz", if (telemetry.bleFps > 0) AppColors.NeonCyan else AppColors.TextSecondary)
            MetricMini("SPEED", "${telemetry.speedKph} kph", Color.White)
            MetricMini("RPM", "${telemetry.rpm}", AppColors.VoltLime)
        }

        // 2. Live Learned Action Tiles (reflect actual decoded bike signals immediately)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Live bike control check",
                subtitle = "${verifiedSignals.size}/6 verified from bike bus",
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Map in Learner",
                            color = AppColors.NeonCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.springClickable { onOpenLearner() }
                        )
                        Icon(
                            Icons.Rounded.DeleteSweep,
                            contentDescription = "Reset verified checks",
                            tint = AppColors.TextSecondary,
                            modifier = Modifier
                                .size(18.dp)
                                .springClickable { onClearVerification() }
                        )
                    }
                }
            )

            val cards = listOf(
                TestSignalItem("FRONT_BRAKE", "Front Brake", telemetry.frontBrake, AppColors.RacingRed, ruleText(SignalSlot.BLE_FRONT_BRAKE)),
                TestSignalItem("REAR_BRAKE", "Rear Brake", telemetry.rearBrake, AppColors.RacingRed, ruleText(SignalSlot.BLE_REAR_BRAKE)),
                TestSignalItem("LEFT", "Left Turn", telemetry.leftInd, AppColors.MotoAmber, ruleText(SignalSlot.BLE_LEFT_IND)),
                TestSignalItem("RIGHT", "Right Turn", telemetry.rightInd, AppColors.MotoAmber, ruleText(SignalSlot.BLE_RIGHT_IND)),
                TestSignalItem("HAZARD", "Hazard", telemetry.hazard, AppColors.MotoAmber, ruleText(SignalSlot.BLE_HAZARD)),
                TestSignalItem("KILL", "Kill Switch", telemetry.killSwitch, AppColors.NeonCyan, ruleText(SignalSlot.BLE_KILL_SW))
            )

            cards.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { item ->
                        val verified = verifiedSignals.contains(item.key)
                        val bg by animateColorAsState(
                            if (item.active) item.accent.copy(alpha = 0.20f) else AppColors.CardDark,
                            tween(140),
                            label = "tstBg"
                        )
                        val brd by animateColorAsState(
                            when {
                                item.active -> item.accent
                                verified -> AppColors.Emerald.copy(alpha = 0.55f)
                                else -> Color.White.copy(alpha = 0.06f)
                            },
                            tween(140),
                            label = "tstBrd"
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(13.dp))
                                .background(bg)
                                .border(if (item.active) 1.2.dp else 0.7.dp, brd, RoundedCornerShape(13.dp))
                                .padding(11.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.label,
                                    color = if (item.active) Color.White else AppColors.TextPrimary,
                                    fontFamily = AppFonts.UiSans,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (item.active) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(item.accent)
                                    )
                                } else if (verified) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = "Verified",
                                        tint = AppColors.Emerald,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            Text(
                                text = when {
                                    item.active -> "ACTIVE NOW"
                                    verified -> "Verified ✓"
                                    else -> item.ruleSummary
                                },
                                color = when {
                                    item.active -> item.accent
                                    verified -> AppColors.Emerald
                                    item.ruleSummary == "Not mapped" -> AppColors.TextSecondary
                                    else -> AppColors.NeonCyan
                                },
                                fontFamily = if (item.active || verified) AppFonts.UiSans else AppFonts.TelemetryMono,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 3. Hardware Output & Bench Trigger
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Output check",
                subtitle = if (telemetry.testMode) "GPIO 2 single NeoPixel active" else "Full 17x2 tail strips",
                trailing = {
                    if (testOverrideMask != 0) {
                        Text(
                            "Clear bench",
                            color = AppColors.RacingRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.springClickable { onToggleTest(0) }
                        )
                    }
                }
            )
            MachinedCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Pin 2 NeoPixel Test mode", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Mirror brake & turn signals to single GPIO 2 RGB diode", color = AppColors.TextSecondary, fontSize = 10.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    FluidPillSwitch(
                        checked = telemetry.testMode,
                        onCheckedChange = { if (isConnected) onToggleTestMode(it) },
                        activeColor = AppColors.Emerald
                    )
                }

                HairlineDivider()

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        Triple("Brake", 0x01, AppColors.RacingRed),
                        Triple("Left", 0x02, AppColors.MotoAmber),
                        Triple("Right", 0x04, AppColors.MotoAmber),
                        Triple("Hazard", 0x08, AppColors.MotoAmber)
                    ).forEach { (lbl, bit, col) ->
                        SlidingChoicePill(
                            label = lbl,
                            selected = (testOverrideMask and bit) != 0,
                            accent = col,
                            modifier = Modifier.weight(1f)
                        ) { onToggleTest(bit) }
                    }
                }
            }
        }

        // 4. Timestamped Live Signal Action Log
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Signal event log",
                subtitle = "Confirms learned BLE 0x5A rules trigger accurately",
                trailing = {
                    if (eventLog.isNotEmpty()) {
                        Text(
                            "Clear",
                            color = AppColors.TextSecondary,
                            fontSize = 11.sp,
                            modifier = Modifier.springClickable { onClearVerification() }
                        )
                    }
                }
            )
            MachinedCard {
                if (eventLog.isEmpty()) {
                    Text(
                        text = if (isConnected) {
                            "Waiting for lever/switch activity. Squeeze front/rear brake or toggle indicators on your bike."
                        } else {
                            "Connect to RTR310-TailLED to watch live bike events."
                        },
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        eventLog.take(15).forEachIndexed { idx, ev ->
                            if (idx > 0) HairlineDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(ev.timeLabel, color = AppColors.TextSecondary, fontFamily = AppFonts.TelemetryMono, fontSize = 10.sp)
                                    CockpitValueBadge(ev.sourceLabel, if (ev.sourceLabel == "CAN") AppColors.Emerald else AppColors.NeonCyan)
                                    Text(
                                        text = "${ev.signalName} ${if (ev.active) "ON" else "OFF"}",
                                        color = if (ev.active) Color.White else AppColors.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = if (ev.active) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                }
                                Text(ev.ruleSummary, color = AppColors.NeonCyan, fontFamily = AppFonts.TelemetryMono, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class TestSignalItem(
    val key: String,
    val label: String,
    val active: Boolean,
    val accent: Color,
    val ruleSummary: String
)

@Composable
private fun MetricMini(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = AppColors.TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Medium)
        Text(value, color = color, fontFamily = AppFonts.TelemetryMono, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
