package com.rtr310.taillights.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rtr310.taillights.engine.SimulatedTailFrame
import com.rtr310.taillights.model.EffectsCatalog
import com.rtr310.taillights.model.EventConfigState
import com.rtr310.taillights.model.MasterState
import com.rtr310.taillights.model.SignalConfigState
import com.rtr310.taillights.model.SignalSourceMode
import com.rtr310.taillights.model.TelemetryStatus
import com.rtr310.taillights.ui.components.CockpitSectionHeader
import com.rtr310.taillights.ui.components.CockpitValueBadge
import com.rtr310.taillights.ui.components.FluidModeTile
import com.rtr310.taillights.ui.components.FluidPillSwitch
import com.rtr310.taillights.ui.components.FluidTrackSlider
import com.rtr310.taillights.ui.components.HairlineDivider
import com.rtr310.taillights.ui.components.MachinedCard
import com.rtr310.taillights.ui.components.Rtr310TailVisualizer
import com.rtr310.taillights.ui.components.SlidingChoicePill
import com.rtr310.taillights.ui.components.springClickable
import com.rtr310.taillights.ui.theme.AppColors
import com.rtr310.taillights.ui.theme.AppFonts

@Composable
fun CockpitScreen(
    master: MasterState,
    events: EventConfigState,
    signals: SignalConfigState,
    telemetry: TelemetryStatus,
    simFrame: SimulatedTailFrame,
    testOverrideMask: Int,
    onSetPower: (Boolean) -> Unit,
    onToggleTest: (Int) -> Unit,
    onUpdateMaster: (MasterState, Boolean) -> Unit,
    onUpdateEvents: (EventConfigState, Boolean) -> Unit,
    onUpdateSignals: (SignalConfigState) -> Unit,
    onApplyProfile: (MasterState, EventConfigState) -> Unit,
    onOpenRgbTab: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // 1. Hero Tail Stage + Open Hairline Telemetry Strip (unboxed into canvas)
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Rtr310TailVisualizer(
                frame = simFrame,
                masterPowerOn = master.powerOn,
                testOverrideMask = testOverrideMask,
                onToggleTest = onToggleTest
            )

            OpenTelemetryStrip(telemetry = telemetry, signals = signals)
        }

        // 2. Quick Riding Scenes (1-tap horizontal rail)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(title = "Riding presets")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ScenePill("Street safe", "Dim red run", AppColors.Emerald) {
                    onApplyProfile(
                        master.copy(powerOn = true, brightness = 190),
                        events.copy(rideSafeEnabled = true, rideSafeMode = 0, brakeStyle = 1, turnStyle = 0, brakeTurnSplit = true)
                    )
                }
                ScenePill("Track F1", "F1 strobe + fast", AppColors.RacingRed) {
                    onApplyProfile(
                        master.copy(powerOn = true, brightness = 255),
                        events.copy(rideSafeEnabled = true, rideSafeMode = 1, brakeStyle = 1, turnStyle = 0, turnSpeed = 235, brakeTurnSplit = true)
                    )
                }
                ScenePill("Show mode", "Cyber sweep", AppColors.PrimaryAccent) {
                    val s0 = master.segments[0].copy(enabled = true, effectId = 35, paletteId = 2)
                    onApplyProfile(
                        master.copy(powerOn = true, brightness = 220, segments = listOf(s0) + master.segments.drop(1)),
                        events.copy(rideSafeEnabled = false, brakeStyle = 0, turnStyle = 0, welcomeStyle = 1)
                    )
                }
                ScenePill("Signals only", "Stealth ambient off", AppColors.NeonCyan) {
                    onApplyProfile(
                        master.copy(powerOn = false),
                        events.copy(rideSafeEnabled = true, rideSafeMode = 1, brakeStyle = 0, turnStyle = 0)
                    )
                }
            }
        }

        // 3. Tail Strips Primary Control Group
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Tail strips",
                trailing = {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(AppColors.CardDark)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        PowerPill("On", master.powerOn, AppColors.VoltLime) { onSetPower(true) }
                        PowerPill("Off", !master.powerOn, AppColors.RacingRed) { onSetPower(false) }
                    }
                }
            )
            MachinedCard(accentGlow = if (master.powerOn) AppColors.VoltLime else null) {
                FluidTrackSlider(
                    label = "Brightness",
                    value = master.brightness,
                    minVal = 15,
                    maxVal = 255,
                    accent = AppColors.VoltLime,
                    unitSuffix = "%",
                    labelWidth = 86.dp
                ) { v -> onUpdateMaster(master.copy(brightness = v), false) }

                HairlineDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .springClickable { onOpenRgbTab() }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("Effects and colors", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (master.powerOn) EffectsCatalog.nameOf(master.segments[0].effectId)
                            else "Ambient off (signals active)",
                            color = AppColors.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Open Studio", color = AppColors.NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Rounded.ChevronRight, null, tint = AppColors.NeonCyan, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // 4. Turn Signals & Hazard Group
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Turn signals",
                trailing = {
                    CockpitValueBadge(
                        text = when (events.turnStyle) {
                            0 -> "Sequential"
                            1 -> "Solid flash"
                            2 -> "Dual chase"
                            else -> "3-bar wipe"
                        },
                        accent = AppColors.MotoAmber
                    )
                }
            )
            MachinedCard(accentGlow = if (simFrame.leftActive || simFrame.rightActive || simFrame.hazardActive) AppColors.MotoAmber else null) {
                val turnModes = listOf(
                    Triple(0, "Sequential", "17-LED flow"),
                    Triple(1, "Solid flash", "Simultaneous"),
                    Triple(2, "Dual chase", "Twin pulse"),
                    Triple(3, "3-bar wipe", "Triple sweep")
                )
                turnModes.chunked(2).forEach { rowItems ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { (idx, title, subtitle) ->
                            FluidModeTile(
                                title = title,
                                subtitle = subtitle,
                                selected = events.turnStyle == idx,
                                accent = AppColors.MotoAmber,
                                modifier = Modifier.weight(1f)
                            ) { onUpdateEvents(events.copy(turnStyle = idx), true) }
                        }
                    }
                }

                HairlineDivider()

                FluidTrackSlider("Sweep speed", events.turnSpeed, 0, 255, AppColors.MotoAmber, "%") { v ->
                    onUpdateEvents(events.copy(turnSpeed = v), false)
                }
                FluidTrackSlider("Turn power", events.turnBrightness, 40, 255, AppColors.MotoAmber, "%") { v ->
                    onUpdateEvents(events.copy(turnBrightness = v), false)
                }

                HairlineDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Amber shade", color = AppColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        listOf(
                            0xFFFF5500.toInt(),
                            0xFFFF6A00.toInt(),
                            0xFFFF9000.toInt(),
                            0xFFFFB800.toInt()
                        ).forEach { col ->
                            SwatchCircle(col, events.turnColor == col) {
                                onUpdateEvents(events.copy(turnColor = col), true)
                            }
                        }
                    }
                }

                HairlineDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("Smart brake split", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Turning side sweeps amber while opposite holds brake red", color = AppColors.TextSecondary, fontSize = 11.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    FluidPillSwitch(
                        checked = events.brakeTurnSplit,
                        onCheckedChange = { onUpdateEvents(events.copy(brakeTurnSplit = it), true) },
                        activeColor = AppColors.MotoAmber
                    )
                }

                HairlineDivider()

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Hazard pattern", color = AppColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(AppColors.BgObsidian)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        listOf("Sequential", "Flash", "Center-out").forEachIndexed { idx, name ->
                            SlidingChoicePill(name, events.hazardStyle == idx, AppColors.MotoAmber, Modifier.weight(1f)) {
                                onUpdateEvents(events.copy(hazardStyle = idx), true)
                            }
                        }
                    }
                }
            }
        }

        // 5. Brake Light Group
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Brake light",
                trailing = {
                    CockpitValueBadge(
                        text = when (events.brakeStyle) {
                            0 -> "Solid red"
                            1 -> "F1 strobe"
                            2 -> "Pulse"
                            else -> "Center slam"
                        },
                        accent = AppColors.RacingRed
                    )
                }
            )
            MachinedCard(accentGlow = if (simFrame.brakeActive) AppColors.RacingRed else null) {
                val brakeModes = listOf(
                    Triple(0, "Solid red", "Constant"),
                    Triple(1, "F1 strobe", "4-flash burst"),
                    Triple(2, "Pulse", "Smooth breath"),
                    Triple(3, "Center slam", "Converge inwards")
                )
                brakeModes.chunked(2).forEach { rowItems ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { (idx, title, subtitle) ->
                            FluidModeTile(
                                title = title,
                                subtitle = subtitle,
                                selected = events.brakeStyle == idx,
                                accent = AppColors.RacingRed,
                                modifier = Modifier.weight(1f)
                            ) { onUpdateEvents(events.copy(brakeStyle = idx), true) }
                        }
                    }
                }

                HairlineDivider()

                FluidTrackSlider("Brake power", events.brakeBrightness, 50, 255, AppColors.RacingRed, "%") { v ->
                    onUpdateEvents(events.copy(brakeBrightness = v), false)
                }

                HairlineDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Brake color", color = AppColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        listOf(
                            0xFFFF0000.toInt(),
                            0xFFFF1A24.toInt(),
                            0xFFD50000.toInt(),
                            0xFFFF3D00.toInt()
                        ).forEach { col ->
                            SwatchCircle(col, events.brakeColor == col) {
                                onUpdateEvents(events.copy(brakeColor = col), true)
                            }
                        }
                    }
                }
            }
        }

        // 6. Riding Safety & Bike Signal Source
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Safety and signal bus",
                subtitle = "Bike target: TVSRTR310FIB0737"
            )
            MachinedCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("Ride-safe street mode", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Switches ambient RGB to street-safe above ${events.rideSafeSpeedKph} km/h", color = AppColors.TextSecondary, fontSize = 11.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    FluidPillSwitch(
                        checked = events.rideSafeEnabled,
                        onCheckedChange = { onUpdateEvents(events.copy(rideSafeEnabled = it), true) },
                        activeColor = AppColors.Emerald
                    )
                }

                AnimatedVisibility(
                    visible = events.rideSafeEnabled,
                    enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(AppColors.BgObsidian)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        SlidingChoicePill("Dim red running", events.rideSafeMode == 0, AppColors.Emerald, Modifier.weight(1f)) {
                            onUpdateEvents(events.copy(rideSafeMode = 0), true)
                        }
                        SlidingChoicePill("Off (signals only)", events.rideSafeMode == 1, AppColors.Emerald, Modifier.weight(1f)) {
                            onUpdateEvents(events.copy(rideSafeMode = 1), true)
                        }
                    }
                }

                HairlineDivider()

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Signal mode", color = AppColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(AppColors.BgObsidian)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        SignalSourceMode.uiModes.forEach { src ->
                            val shortLabel = when (src) {
                                SignalSourceMode.DEMO -> "Bench test"
                                else -> "Phone bridge"
                            }
                            val isSelected = if (src == SignalSourceMode.DEMO) {
                                signals.sourceMode == SignalSourceMode.DEMO
                            } else {
                                signals.sourceMode != SignalSourceMode.DEMO
                            }
                            SlidingChoicePill(shortLabel, isSelected, AppColors.VoltLime, Modifier.weight(1f)) {
                                onUpdateSignals(signals.copy(sourceMode = src))
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun OpenTelemetryStrip(telemetry: TelemetryStatus, signals: SignalConfigState) {
    val targetRpm = (telemetry.rpm / 12000f).coerceIn(0f, 1f)
    val rpmProgress by animateFloatAsState(
        targetValue = targetRpm,
        animationSpec = tween(160),
        label = "rpmBar"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OpenMetricCell("${telemetry.speedKph}", "km/h", Modifier.weight(1f))
            VerticalHairline()
            OpenMetricCell("${telemetry.rpm}", "rpm", Modifier.weight(1f))
            VerticalHairline()
            OpenMetricCell(
                if (telemetry.batteryVolts > 0f) "%.1fV".format(telemetry.batteryVolts) else "--",
                "battery",
                Modifier.weight(1f)
            )
            VerticalHairline()
            OpenMetricCell(
                if (telemetry.sideStand) "Down" else "Up",
                "stand",
                Modifier.weight(1f),
                highlight = if (telemetry.sideStand) AppColors.MotoAmber else AppColors.Emerald
            )
        }

        // Delicate full-width tachometer line
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .clip(CircleShape)
                .background(AppColors.CardDark)
        ) {
            if (rpmProgress > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(rpmProgress)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                rpmProgress > 0.82f -> AppColors.RacingRed
                                rpmProgress > 0.62f -> AppColors.MotoAmber
                                else -> AppColors.PrimaryAccent
                            }
                        )
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = when {
                    telemetry.clusterConnected -> "Phone bridge BLE live"
                    signals.hasPinnedMac -> "Cluster MAC pinned"
                    else -> "Phone bridge ready"
                },
                color = if (telemetry.clusterConnected) AppColors.Emerald else AppColors.TextSecondary,
                fontSize = 11.sp
            )
            Text(
                text = if (telemetry.bleFps > 0) "${telemetry.bleFps} Hz stream" else "BLE standby",
                color = if (telemetry.bleFps > 0) AppColors.NeonCyan else AppColors.TextSecondary,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun VerticalHairline() {
    Box(
        modifier = Modifier
            .width(0.6.dp)
            .height(26.dp)
            .background(Color.White.copy(alpha = 0.08f))
    )
}

@Composable
private fun OpenMetricCell(value: String, label: String, modifier: Modifier, highlight: Color = Color.White) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = value,
            color = highlight,
            fontFamily = AppFonts.DisplayBold,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
        Text(
            text = label,
            color = AppColors.TextSecondary,
            fontFamily = AppFonts.UiSans,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun ScenePill(
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(13.dp))
            .background(AppColors.CardDark)
            .border(0.75.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(13.dp))
            .springClickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(title, color = Color.White, fontFamily = AppFonts.UiSans, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = accent, fontFamily = AppFonts.UiSans, fontSize = 10.sp)
    }
}

@Composable
private fun PowerPill(label: String, selected: Boolean, activeColor: Color, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) activeColor else Color.Transparent, tween(180), label = "pwrBg")
    val txt by animateColorAsState(
        targetValue = if (selected) {
            if (activeColor == AppColors.VoltLime) AppColors.OnVolt else Color.White
        } else AppColors.TextSecondary,
        animationSpec = tween(180),
        label = "pwrTxt"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .springClickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = txt,
            fontFamily = AppFonts.UiSans,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun SwatchCircle(argb: Int, selected: Boolean, onClick: () -> Unit) {
    val brd by animateColorAsState(if (selected) Color.White else Color.White.copy(alpha = 0.16f), tween(180), label = "swBrd")
    Box(
        modifier = Modifier
            .size(25.dp)
            .clip(CircleShape)
            .background(Color(argb))
            .border(if (selected) 2.2.dp else 0.75.dp, brd, CircleShape)
            .springClickable(pressedScale = 0.88f, onClick = onClick)
    )
}

@Composable
fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) AppColors.VoltLime.copy(alpha = 0.16f) else AppColors.CardElevated, tween(180), label = "chBg")
    val brd by animateColorAsState(if (selected) AppColors.VoltLime.copy(alpha = 0.55f) else Color.Transparent, tween(180), label = "chBrd")
    val txt by animateColorAsState(if (selected) AppColors.VoltLime else AppColors.TextSecondary, tween(180), label = "chTxt")
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(0.8.dp, brd, RoundedCornerShape(10.dp))
            .springClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            fontFamily = AppFonts.UiSans,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = txt,
            maxLines = 1
        )
    }
}
