package com.rtr310.taillights.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rtr310.taillights.ble.BikeBridgeState
import com.rtr310.taillights.ble.DiscoveredDevice
import com.rtr310.taillights.ble.OtaProgressState
import com.rtr310.taillights.model.EventConfigState
import com.rtr310.taillights.model.MasterState
import com.rtr310.taillights.model.SignalConfigState
import com.rtr310.taillights.model.TelemetryStatus
import com.rtr310.taillights.ui.components.CockpitSectionHeader
import com.rtr310.taillights.ui.components.CockpitValueBadge
import com.rtr310.taillights.ui.components.FluidPillSwitch
import com.rtr310.taillights.ui.components.FluidTrackSlider
import com.rtr310.taillights.ui.components.HairlineDivider
import com.rtr310.taillights.ui.components.MachinedCard
import com.rtr310.taillights.ui.components.SlidingChoicePill
import com.rtr310.taillights.ui.components.springClickable
import com.rtr310.taillights.ui.theme.AppColors
import com.rtr310.taillights.ui.theme.AppFonts
import com.rtr310.taillights.ui.theme.AppThemePreset

@Composable
fun SetupOtaScreen(
    master: MasterState,
    events: EventConfigState,
    signals: SignalConfigState,
    telemetry: TelemetryStatus,
    nearbyDevices: List<DiscoveredDevice>,
    scanningNearby: Boolean,
    otaProgress: OtaProgressState,
    isConnected: Boolean,
    bridgeState: BikeBridgeState,
    bridgeDetail: String,
    bridgeRxCount: Long,
    keepBridgeInBg: Boolean,
    savedSecurityPin: String,
    authErrorMsg: String?,
    testOverrideMask: Int,
    currentTheme: AppThemePreset,
    onSelectTheme: (AppThemePreset) -> Unit,
    onUpdateMaster: (MasterState, Boolean) -> Unit,
    onUpdateEvents: (EventConfigState, Boolean) -> Unit,
    onUpdateSignals: (SignalConfigState) -> Unit,
    onTogglePhoneBridge: (Boolean) -> Unit,
    onToggleBleSignalSlots: (List<Int>, Boolean) -> Unit,
    onToggleKeepBridgeBg: (Boolean) -> Unit,
    onToggleTestMode: (Boolean) -> Unit,
    onToggleTest: (Int) -> Unit,
    onScanNearbyBle: () -> Unit,
    onApplySecurity: (Int, Boolean, String) -> Unit,
    onStartOta: (Uri) -> Unit,
    onSystemAction: (Int) -> Unit
) {
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) selectedUri = uri
    }
    var macInput by remember {
        mutableStateOf(formatMac(signals.clusterMac))
    }
    LaunchedEffect(signals.clusterMac, signals.hasPinnedMac) {
        if (signals.hasPinnedMac) {
            macInput = formatMac(signals.clusterMac)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // 0. Portable Test Mode (Single NeoPixel on ESP32 Pin 2)
        val effBrake = telemetry.frontBrake || telemetry.rearBrake || ((testOverrideMask and 0x01) != 0)
        val effHazard = telemetry.hazard || ((testOverrideMask and 0x08) != 0)
        val effLeft = !effHazard && (telemetry.leftInd || ((testOverrideMask and 0x02) != 0))
        val effRight = !effHazard && (telemetry.rightInd || ((testOverrideMask and 0x04) != 0))
        val livePin2Color = when {
            effHazard -> AppColors.MotoAmber
            effBrake -> AppColors.RacingRed
            effLeft || effRight -> AppColors.MotoAmber
            telemetry.clusterConnected || bridgeState == BikeBridgeState.STREAMING -> AppColors.Emerald
            isConnected -> AppColors.NeonCyan
            else -> Color(0xFF2B6DFF)
        }
        val livePin2Label = when {
            effHazard -> "Amber fast blink — Hazard active"
            effBrake && (effLeft || effRight) -> "Red / Amber alternating — Brake + Turn"
            effBrake -> "Solid Red — Brake light active"
            effLeft -> "Amber 1x beat — Left indicator"
            effRight -> "Amber 2x pulse — Right indicator"
            telemetry.clusterConnected || bridgeState == BikeBridgeState.STREAMING -> "Solid Emerald Green — Bike linked!"
            isConnected -> "Cyan — App connected, awaiting Phone Bridge"
            else -> "Blue breathing — Standby"
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Test mode",
                subtitle = "Single NeoPixel on ESP32 Pin 2 (GPIO 2)",
                trailing = {
                    CockpitValueBadge(
                        text = if (telemetry.testMode) "Pin 2 active" else "Temporary",
                        accent = if (telemetry.testMode) AppColors.Emerald else AppColors.TextSecondary
                    )
                }
            )
            MachinedCard(accentGlow = if (telemetry.testMode) livePin2Color else null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Test mode (Single NeoPixel on Pin 2)", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Carry only ESP32 + USB power cable + 1 WS2812B LED on GPIO 2 to verify bike connection & signals",
                            color = AppColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    FluidPillSwitch(
                        checked = telemetry.testMode,
                        onCheckedChange = { onToggleTestMode(it) },
                        activeColor = AppColors.Emerald
                    )
                }

                AnimatedVisibility(visible = telemetry.testMode) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HairlineDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(AppColors.BgObsidian)
                                .padding(horizontal = 11.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(livePin2Color)
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text("Live Pin 2 LED preview", color = AppColors.TextSecondary, fontSize = 10.sp)
                                Text(livePin2Label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Blue breath = Scanning bike  •  Cyan = Handshaking", color = AppColors.TextSecondary, fontSize = 10.sp)
                            Text("Solid Green = Bike connected  •  Red = Brake", color = AppColors.TextSecondary, fontSize = 10.sp)
                            Text("1x Amber = Left  •  2x Amber = Right  •  Fast = Hazard", color = AppColors.TextSecondary, fontSize = 10.sp)
                            Text("Saved in ESP32 flash — stays active when unplugged for power-bank testing.", color = AppColors.Emerald, fontSize = 10.sp)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(
                                Triple("Brake", 0x01, AppColors.RacingRed),
                                Triple("Left", 0x02, AppColors.MotoAmber),
                                Triple("Right", 0x04, AppColors.MotoAmber),
                                Triple("Hazard", 0x08, AppColors.MotoAmber)
                            ).forEach { (label, bit, col) ->
                                val active = (testOverrideMask and bit) != 0
                                SlidingChoicePill(
                                    label = label,
                                    selected = active,
                                    accent = col,
                                    modifier = Modifier.weight(1f)
                                ) { onToggleTest(bit) }
                            }
                        }
                    }
                }
            }
        }

        // 1. App Appearance
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Appearance",
                subtitle = "${currentTheme.title} — ${currentTheme.subtitle}"
            )
            MachinedCard {
                AppThemePreset.entries.chunked(2).forEach { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowPresets.forEach { preset ->
                            val selected = preset == currentTheme
                            val bgCol by animateColorAsState(
                                if (selected) preset.primaryAccent.copy(alpha = 0.14f) else AppColors.BgObsidian,
                                tween(200),
                                label = "thBg"
                            )
                            val brdCol by animateColorAsState(
                                if (selected) preset.primaryAccent.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.06f),
                                tween(200),
                                label = "thBrd"
                            )
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bgCol)
                                    .border(if (selected) 1.dp else 0.6.dp, brdCol, RoundedCornerShape(12.dp))
                                    .springClickable { onSelectTheme(preset) }
                                    .padding(horizontal = 11.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(preset.primaryAccent)
                                ) {
                                    if (selected) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = preset.onPrimaryAccent,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = preset.title,
                                        color = if (selected) Color.White else AppColors.TextPrimary,
                                        fontFamily = AppFonts.UiSans,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = preset.subtitle,
                                        color = AppColors.TextSecondary,
                                        fontSize = 10.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Phone Bridge (TVSRTR310FIB0737 -> Phone -> ESP32)
        var showMacTools by remember { mutableStateOf(false) }
        val bridgeRunning = bridgeState != BikeBridgeState.OFF && bridgeState != BikeBridgeState.ERROR
        val turnRulesOn = signals.rules.getOrNull(2)?.enabled == true ||
            signals.rules.getOrNull(3)?.enabled == true ||
            signals.rules.getOrNull(4)?.enabled == true
        val brakeRule0 = signals.rules.getOrNull(0)
        val brakeRule1 = signals.rules.getOrNull(1)
        val brakeRulesOn = brakeRule0?.enabled == true || brakeRule1?.enabled == true
        val brakeMapped = (brakeRule0?.mask ?: 0) != 0 || (brakeRule1?.mask ?: 0) != 0
        val standRuleOn = signals.rules.getOrNull(5)?.enabled == true
        val killRuleOn = signals.rules.getOrNull(6)?.enabled == true

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Phone bridge",
                subtitle = "Phone reads TVSRTR310FIB0737 & relays to ESP32",
                trailing = {
                    val linked = telemetry.clusterConnected || bridgeState == BikeBridgeState.STREAMING
                    CockpitValueBadge(
                        text = when {
                            bridgeState == BikeBridgeState.STREAMING -> "Live ${telemetry.bleFps} Hz"
                            bridgeRunning -> bridgeState.name.lowercase().replaceFirstChar { it.uppercase() }
                            telemetry.clusterConnected -> "Linked ${telemetry.bleFps} Hz"
                            else -> "Bridge off"
                        },
                        accent = if (linked) AppColors.Emerald else if (bridgeRunning) AppColors.NeonCyan else AppColors.TextSecondary
                    )
                }
            )
            MachinedCard(accentGlow = if (telemetry.clusterConnected || bridgeState == BikeBridgeState.STREAMING) AppColors.Emerald else null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Phone BLE Bridge to TVSRTR310", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (bridgeRunning) bridgeDetail else "Connects or co-listens with your bike's Bluetooth cluster",
                            color = if (bridgeState == BikeBridgeState.STREAMING) AppColors.Emerald else AppColors.TextSecondary,
                            fontSize = 11.sp
                        )
                        if (bridgeState != BikeBridgeState.OFF) {
                            Text(
                                text = "Relayed $bridgeRxCount bike frames to ESP32",
                                color = AppColors.NeonCyan,
                                fontSize = 10.sp
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    FluidPillSwitch(
                        checked = bridgeRunning,
                        onCheckedChange = { onTogglePhoneBridge(it) },
                        activeColor = AppColors.Emerald
                    )
                }

                HairlineDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Keep bridge active when screen off", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("Runs background service so signals route with phone in pocket", color = AppColors.TextSecondary, fontSize = 10.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    FluidPillSwitch(
                        checked = keepBridgeInBg,
                        onCheckedChange = onToggleKeepBridgeBg,
                        activeColor = AppColors.Emerald
                    )
                }

                HairlineDivider()
                Text(
                    text = "Signals relayed via phone bridge",
                    color = AppColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Indicators & hazard (BLE)", color = AppColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    FluidPillSwitch(
                        checked = turnRulesOn,
                        onCheckedChange = { onToggleBleSignalSlots(listOf(2, 3, 4), it) },
                        activeColor = AppColors.MotoAmber
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Brake light (BLE)", color = AppColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            CockpitValueBadge(
                                text = if (brakeMapped) "Mapped" else "Map in Pitwall",
                                accent = if (brakeMapped) AppColors.Emerald else AppColors.MotoAmber
                            )
                        }
                        if (!brakeMapped) {
                            Text("Open Pitwall/Learner tab to 1-tap map Front & Rear Brake bits", color = AppColors.TextSecondary, fontSize = 10.sp)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    FluidPillSwitch(
                        checked = brakeRulesOn,
                        onCheckedChange = { onToggleBleSignalSlots(listOf(0, 1), it) },
                        activeColor = AppColors.RacingRed
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Kill switch / Side stand (BLE)", color = AppColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    FluidPillSwitch(
                        checked = standRuleOn || killRuleOn,
                        onCheckedChange = { onToggleBleSignalSlots(listOf(5, 6), it) },
                        activeColor = AppColors.NeonCyan
                    )
                }

                HairlineDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .springClickable { showMacTools = !showMacTools }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (signals.hasPinnedMac) "Cluster MAC pinned (${formatMac(signals.clusterMac)})" else "Cluster MAC & nearby Bluetooth scan",
                        color = AppColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (showMacTools) "Hide" else "Edit / Scan",
                        color = AppColors.NeonCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                AnimatedVisibility(visible = showMacTools) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = macInput,
                            onValueChange = { macInput = it.uppercase() },
                            singleLine = true,
                            label = { Text("Cluster MAC address", fontSize = 11.sp) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AppColors.VoltLime,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                                focusedContainerColor = AppColors.BgObsidian,
                                unfocusedContainerColor = AppColors.BgObsidian,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedLabelColor = AppColors.VoltLime
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val parsed = parseMac(macInput)
                            Button(
                                onClick = {
                                    if (parsed != null) {
                                        onUpdateSignals(signals.copy(hasPinnedMac = true, clusterMac = parsed))
                                    }
                                },
                                enabled = parsed != null,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppColors.VoltLime,
                                    contentColor = AppColors.OnVolt
                                ),
                                shape = RoundedCornerShape(11.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("Pin MAC", fontFamily = AppFonts.UiSans, fontSize = 12.sp, fontWeight = FontWeight.Bold) }

                            Button(
                                onClick = {
                                    onUpdateSignals(signals.copy(hasPinnedMac = false))
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppColors.CardElevated,
                                    contentColor = if (!signals.hasPinnedMac) AppColors.NeonCyan else AppColors.TextPrimary
                                ),
                                shape = RoundedCornerShape(11.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("Auto match", fontFamily = AppFonts.UiSans, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                        }

                        Button(
                            onClick = onScanNearbyBle,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppColors.BgObsidian,
                                contentColor = AppColors.NeonCyan
                            ),
                            shape = RoundedCornerShape(11.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.BluetoothSearching, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (scanningNearby) "Scanning for TVSRTR310FIB0737..." else "Scan nearby Bluetooth devices",
                                fontFamily = AppFonts.UiSans,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        AnimatedVisibility(
                            visible = nearbyDevices.isNotEmpty(),
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                nearbyDevices.take(6).forEach { dev ->
                                    val isExactMyBike = dev.name.equals("TVSRTR310FIB0737", ignoreCase = true)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(if (dev.isTvsBike) AppColors.VoltLime.copy(alpha = 0.12f) else AppColors.BgObsidian)
                                            .springClickable {
                                                macInput = dev.address
                                                parseMac(dev.address)?.let { bytes ->
                                                    onUpdateSignals(signals.copy(hasPinnedMac = true, clusterMac = bytes))
                                                }
                                            }
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text(dev.name, color = Color.White, fontFamily = AppFonts.UiSans, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                if (isExactMyBike) {
                                                    CockpitValueBadge("Your bike", AppColors.Emerald)
                                                } else if (dev.isTvsBike) {
                                                    CockpitValueBadge("TVS cluster", AppColors.VoltLime)
                                                }
                                            }
                                            Text(dev.address, color = AppColors.TextSecondary, fontSize = 10.sp, fontFamily = AppFonts.TelemetryMono)
                                        }
                                        Text("${dev.rssi} dBm", color = AppColors.NeonCyan, fontFamily = AppFonts.TelemetryMono, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2B. Controller Access Security Mode
        var secModeDraft by remember(telemetry.securityMode) { mutableStateOf(telemetry.securityMode.coerceIn(0, 2)) }
        var stealthDraft by remember(telemetry.stealthEnabled) { mutableStateOf(telemetry.stealthEnabled) }
        var pinDraft by remember(savedSecurityPin) {
            mutableStateOf(if (savedSecurityPin == "000000") "" else savedSecurityPin)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Controller security",
                subtitle = "Who can connect & control RTR310-TailLED",
                trailing = {
                    val secText = when (telemetry.securityMode) {
                        2 -> if (telemetry.stealthEnabled) "Owner + Stealth" else "This phone only"
                        1 -> if (telemetry.stealthEnabled) "PIN + Stealth" else "PIN locked"
                        else -> if (telemetry.stealthEnabled) "Stealth open" else "Open"
                    }
                    CockpitValueBadge(
                        text = secText,
                        accent = if (telemetry.securityMode > 0) AppColors.Emerald else AppColors.TextSecondary
                    )
                }
            )
            MachinedCard(accentGlow = if (telemetry.securityMode == 2) AppColors.Emerald else null) {
                if (!authErrorMsg.isNullOrBlank()) {
                    Text(
                        text = authErrorMsg,
                        color = AppColors.RacingRed,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Open", "PIN Lock", "This Phone").forEachIndexed { idx, label ->
                        SlidingChoicePill(
                            label = label,
                            selected = secModeDraft == idx,
                            accent = if (idx == 2) AppColors.Emerald else AppColors.PrimaryAccent,
                            modifier = Modifier.weight(1f)
                        ) {
                            secModeDraft = idx
                        }
                    }
                }

                Text(
                    text = when (secModeDraft) {
                        2 -> "Exclusive owner key: only this phone's 128-bit secret can unlock commands & OTA. Strangers are auto-disconnected."
                        1 -> "6-digit PIN required: blocks unauthorized apps & OTA unless your controller PIN is supplied."
                        else -> "Open access: any phone running the app can connect without authentication."
                    },
                    color = AppColors.TextSecondary,
                    fontSize = 11.sp
                )

                HairlineDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Stealth BLE name", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("Hide \"RTR310-TailLED\" from public Bluetooth scans", color = AppColors.TextSecondary, fontSize = 10.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    FluidPillSwitch(
                        checked = stealthDraft,
                        onCheckedChange = { stealthDraft = it },
                        activeColor = AppColors.NeonCyan
                    )
                }

                AnimatedVisibility(visible = secModeDraft == 1) {
                    OutlinedTextField(
                        value = pinDraft,
                        onValueChange = { v -> pinDraft = v.filter { it.isDigit() }.take(6) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = { Text("Controller 6-digit PIN (e.g. 246810)", fontSize = 11.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AppColors.Emerald,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                            focusedContainerColor = AppColors.BgObsidian,
                            unfocusedContainerColor = AppColors.BgObsidian,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedLabelColor = AppColors.Emerald
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                val pinValidForMode = secModeDraft != 1 || (pinDraft.length == 6 && pinDraft != "000000")
                Button(
                    onClick = {
                        val effectivePin = if (secModeDraft == 1) pinDraft else savedSecurityPin
                        onApplySecurity(secModeDraft, stealthDraft, effectivePin)
                    },
                    enabled = isConnected && telemetry.sessionAuthed && pinValidForMode,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (secModeDraft == 2) AppColors.Emerald else AppColors.VoltLime,
                        contentColor = AppColors.BgObsidian
                    ),
                    shape = RoundedCornerShape(11.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = when (secModeDraft) {
                            2 -> "Lock controller to this phone"
                            1 -> "Save PIN lock"
                            else -> "Apply open security"
                        },
                        fontFamily = AppFonts.UiSans,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    "Emergency reset: hold the ESP32 BOOT button (GPIO 0) for 4 seconds to reset access lock back to Open.",
                    color = AppColors.TextSecondary,
                    fontSize = 10.sp
                )
            }
        }

        // 3. LED Calibration & Startup
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(title = "Strip hardware")
            MachinedCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Reverse left (LH) strip", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    FluidPillSwitch(
                        checked = master.flipLH,
                        onCheckedChange = { onUpdateMaster(master.copy(flipLH = it), true) },
                        activeColor = AppColors.NeonCyan
                    )
                }
                HairlineDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Reverse right (RH) strip", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    FluidPillSwitch(
                        checked = master.flipRH,
                        onCheckedChange = { onUpdateMaster(master.copy(flipRH = it), true) },
                        activeColor = AppColors.NeonCyan
                    )
                }

                HairlineDivider()

                SetupIntSlider("Power limit", master.maxCurrentMa, 600, 2500, AppColors.VoltLime, " mA") {
                    onUpdateMaster(master.copy(maxCurrentMa = it), false)
                }
                SetupIntSlider("Turn hold delay", events.indicatorHoldMs, 300, 1200, AppColors.MotoAmber, " ms") {
                    onUpdateEvents(events.copy(indicatorHoldMs = it), false)
                }

                HairlineDivider()

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Startup animation", color = AppColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Off", "Knight", "RTR wakeup", "Rainbow").forEachIndexed { idx, label ->
                            ChoiceChip(label, events.welcomeStyle == idx) {
                                onUpdateEvents(events.copy(welcomeStyle = idx), true)
                            }
                        }
                    }
                }

                HairlineDivider()

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onSystemAction(1) },
                        enabled = isConnected,
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.CardElevated),
                        shape = RoundedCornerShape(11.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Test startup", color = AppColors.NeonCyan, fontFamily = AppFonts.UiSans, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }

                    Button(
                        onClick = { onSystemAction(2) },
                        enabled = isConnected,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF331419)),
                        shape = RoundedCornerShape(11.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Reset defaults", color = AppColors.RacingRed, fontFamily = AppFonts.UiSans, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }

        // 4. Wireless Firmware Update
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(
                title = "Firmware update",
                subtitle = "Current ${telemetry.fwVersion} (${telemetry.freeHeapKb} KB free)"
            )
            MachinedCard(accentGlow = if (otaProgress.inProgress) AppColors.NeonCyan else null) {
                Text(
                    selectedUri?.lastPathSegment ?: "No .bin firmware file chosen",
                    color = if (selectedUri != null) AppColors.NeonCyan else AppColors.TextSecondary,
                    fontSize = 12.sp,
                    fontFamily = AppFonts.TelemetryMono,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppColors.BgObsidian)
                        .padding(horizontal = 11.dp, vertical = 9.dp)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { picker.launch(arrayOf("application/octet-stream", "*/*")) },
                        enabled = !otaProgress.inProgress,
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.CardElevated),
                        shape = RoundedCornerShape(11.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Choose .bin", color = Color.White, fontFamily = AppFonts.UiSans, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }

                    Button(
                        onClick = { selectedUri?.let(onStartOta) },
                        enabled = isConnected && selectedUri != null && !otaProgress.inProgress,
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.VoltLime, contentColor = AppColors.OnVolt),
                        shape = RoundedCornerShape(11.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Install via BLE", fontFamily = AppFonts.UiSans, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }

                AnimatedVisibility(
                    visible = otaProgress.inProgress || otaProgress.progressPct > 0 || otaProgress.error,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { (otaProgress.progressPct / 100f).coerceIn(0f, 1f) },
                            color = if (otaProgress.error) AppColors.RacingRed else AppColors.NeonCyan,
                            trackColor = AppColors.BgObsidian,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                        Text(
                            otaProgress.statusText,
                            color = if (otaProgress.error) AppColors.RacingRed else AppColors.Emerald,
                            fontSize = 11.sp
                        )
                    }
                }

                Button(
                    onClick = { onSystemAction(3) },
                    enabled = isConnected && !otaProgress.inProgress,
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.BgObsidian),
                    shape = RoundedCornerShape(11.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Restart controller", color = AppColors.TextSecondary, fontFamily = AppFonts.UiSans, fontSize = 12.sp) }
            }
        }

        // 5. Controller Pinout Reference
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CockpitSectionHeader(title = "Hardware wiring")
            MachinedCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("GPIO 18 -> Left 17-LED strip DIN (330 ohm resistor)", color = AppColors.TextSecondary, fontSize = 11.sp, fontFamily = AppFonts.TelemetryMono)
                    Text("GPIO 19 -> Right 17-LED strip DIN (330 ohm resistor)", color = AppColors.TextSecondary, fontSize = 11.sp, fontFamily = AppFonts.TelemetryMono)
                    Text("GPIO 2  -> Single NeoPixel DIN (Test mode diode)", color = AppColors.TextSecondary, fontSize = 11.sp, fontFamily = AppFonts.TelemetryMono)
                    Spacer(Modifier.height(2.dp))
                    Text("Powered via 5V USB / buck; receives bike signals wirelessly via Phone Bridge.", color = AppColors.Emerald, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun SetupIntSlider(
    label: String,
    value: Int,
    minVal: Int,
    maxVal: Int,
    accent: Color,
    unit: String,
    onChanged: (Int) -> Unit
) {
    FluidTrackSlider(
        label = label,
        value = value,
        minVal = minVal,
        maxVal = maxVal,
        accent = accent,
        unitSuffix = unit,
        labelWidth = 104.dp,
        onChanged = onChanged
    )
}

private fun formatMac(bytes: ByteArray): String {
    if (bytes.size < 6) return "00:00:00:00:00:00"
    return bytes.take(6).joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
}

private fun parseMac(text: String): ByteArray? {
    val clean = text.trim().replace("-", ":").split(":")
    if (clean.size != 6) return null
    val out = ByteArray(6)
    for (i in 0 until 6) {
        val v = clean[i].toIntOrNull(16) ?: return null
        if (v !in 0..255) return null
        out[i] = v.toByte()
    }
    return out
}
