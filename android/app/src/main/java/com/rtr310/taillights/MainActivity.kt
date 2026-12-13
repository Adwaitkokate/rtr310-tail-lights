package com.rtr310.taillights

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Traffic
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import com.rtr310.taillights.ble.BikeBridgeState
import com.rtr310.taillights.ble.DiscoveredDevice
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rtr310.taillights.ble.ConnectionState
import com.rtr310.taillights.engine.LedPreviewEngine
import com.rtr310.taillights.ui.components.springClickable
import com.rtr310.taillights.ui.screens.CockpitScreen
import com.rtr310.taillights.ui.screens.RgbStudioScreen
import com.rtr310.taillights.ui.screens.SetupOtaScreen
import com.rtr310.taillights.ui.screens.SignalLearnerScreen
import com.rtr310.taillights.ui.screens.TestBenchScreen
import com.rtr310.taillights.ui.theme.AppColors
import com.rtr310.taillights.ui.theme.AppFonts
import com.rtr310.taillights.ui.theme.AppThemePreset
import com.rtr310.taillights.ui.theme.RTR310Theme
import com.rtr310.taillights.viewmodel.MainNavTab
import com.rtr310.taillights.viewmodel.TailLightViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Rtr310RootApp()
        }
    }
}

@Composable
fun Rtr310RootApp(vm: TailLightViewModel = viewModel()) {
    val appTheme by vm.appTheme.collectAsState()
    val mainTab by vm.mainTab.collectAsState()
    val rgbSubTab by vm.rgbSubTab.collectAsState()
    val master by vm.master.collectAsState()
    val segIdx by vm.selectedSegmentIdx.collectAsState()
    val events by vm.events.collectAsState()
    val signals by vm.signals.collectAsState()
    val connState by vm.connState.collectAsState()
    val connectedDev by vm.connectedDevice.collectAsState()
    val discovered by vm.discoveredDevices.collectAsState()
    val allNearby by vm.allNearbyDevices.collectAsState()
    val scanningNearby by vm.scanningNearby.collectAsState()
    val scanStatusMsg by vm.scanStatusMsg.collectAsState()
    val telemetry by vm.telemetry.collectAsState()
    val testMask by vm.testOverrideMask.collectAsState()
    val presets by vm.presets.collectAsState()
    val playlistActive by vm.playlistActive.collectAsState()
    val playlistSec by vm.playlistIntervalSec.collectAsState()
    val brakeStartMs by vm.brakeStartMs.collectAsState()
    val otaProgress by vm.otaProgress.collectAsState()
    val bridgeState by vm.bridgeState.collectAsState()
    val bridgeDetail by vm.bridgeDetail.collectAsState()
    val bridgeRxCount by vm.bridgeRxCount.collectAsState()
    val keepBridgeInBg by vm.keepBridgeInBg.collectAsState()
    val savedSecurityPin by vm.savedSecurityPin.collectAsState()
    val authNeedsPin by vm.authNeedsPin.collectAsState()
    val authErrorMsg by vm.authErrorMsg.collectAsState()

    val learnerStage by vm.learnerStage.collectAsState()
    val learnerSlot by vm.learnerTargetSlot.collectAsState()
    val learnerBus by vm.learnerBusMode.collectAsState()
    val learnerTts by vm.learnerTtsEnabled.collectAsState()
    val learnerText by vm.learnerProgressText.collectAsState()
    val candidates by vm.learnedCandidates.collectAsState()
    val snifferFeed by vm.snifferFeed.collectAsState()
    val snifferTable by vm.snifferTable.collectAsState()
    val snifferStreamActive by vm.snifferStreamActive.collectAsState()
    val snifferPaused by vm.snifferPaused.collectAsState()
    val noiseFilterActive by vm.noiseFilterActive.collectAsState()
    val noiseCapturing by vm.noiseCapturing.collectAsState()
    val signalEventLog by vm.signalEventLog.collectAsState()
    val verifiedSignals by vm.verifiedSignals.collectAsState()
    val pitwallLive by vm.pitwallLive.collectAsState()

    val context = LocalContext.current
    var showScanDialog by remember { mutableStateOf(false) }
    var showAllBle by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var pendingPermAction by remember { mutableStateOf(0) } // 0=ESP scan, 1=Bike nearby scan, 2=Phone bridge, 3=Launch auto-bridge

    val perms = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.all { it }) {
            when (pendingPermAction) {
                0 -> {
                    vm.ble.startScan(autoConnectIfFound = false)
                    showScanDialog = true
                }
                1 -> vm.ble.startNearbyDiscovery()
                2 -> vm.setPhoneBridgeEnabled(true)
                3 -> vm.ensureAutoConnectOnLaunch()
            }
        }
    }

    LaunchedEffect(Unit) {
        val allGranted = perms.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (allGranted) {
            vm.ensureAutoConnectOnLaunch()
        } else {
            pendingPermAction = 3
            permLauncher.launch(perms)
        }
    }

    fun launchBleScan() {
        val allGranted = perms.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (allGranted) {
            vm.ble.startScan(autoConnectIfFound = false)
            showScanDialog = true
        } else {
            pendingPermAction = 0
            permLauncher.launch(perms)
        }
    }

    fun launchNearbyBikeScan() {
        val allGranted = perms.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (allGranted) {
            vm.ble.startNearbyDiscovery()
        } else {
            pendingPermAction = 1
            permLauncher.launch(perms)
        }
    }

    fun togglePhoneBridgeWithPerm(enable: Boolean) {
        if (!enable) {
            vm.setPhoneBridgeEnabled(false)
            return
        }
        val allGranted = perms.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (allGranted) {
            vm.setPhoneBridgeEnabled(true)
        } else {
            pendingPermAction = 2
            permLauncher.launch(perms)
        }
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameMillis {
                nowMs = System.currentTimeMillis()
            }
        }
    }

    val effBrake = telemetry.frontBrake || telemetry.rearBrake || ((testMask and 0x01) != 0)
    val effHazard = telemetry.hazard || ((testMask and 0x08) != 0)
    val effLeft = !effHazard && (telemetry.leftInd || ((testMask and 0x02) != 0))
    val effRight = !effHazard && (telemetry.rightInd || ((testMask and 0x04) != 0))

    val simFrame = LedPreviewEngine.simulateTail(
        master = master,
        events = events,
        nowMs = nowMs,
        brake = effBrake,
        left = effLeft,
        right = effRight,
        hazard = effHazard,
        rideSafe = telemetry.rideSafeLocked,
        brakeStartMs = brakeStartMs
    )

    val animatedBg by animateColorAsState(AppColors.BgObsidian, tween(280), label = "rootBg")
    val animatedPrimary by animateColorAsState(AppColors.PrimaryAccent, tween(280), label = "rootPrimary")
    val animatedCardDark by animateColorAsState(AppColors.CardDark, tween(280), label = "rootCard")

    RTR310Theme(theme = appTheme) {
        Scaffold(
        containerColor = animatedBg,
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(animatedBg)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Subtle Apache Racing Wing Emblem
                        Canvas(modifier = Modifier.size(width = 20.dp, height = 22.dp)) {
                            val w = size.width
                            val h = size.height
                            val cols = listOf(animatedPrimary, Color.White.copy(alpha = 0.85f), AppColors.SecondaryAccent)
                            cols.forEachIndexed { i, c ->
                                val xOff = i * (w * 0.28f)
                                val p = Path().apply {
                                    moveTo(xOff + w * 0.26f, 0f)
                                    lineTo(xOff + w * 0.44f, 0f)
                                    lineTo(xOff + w * 0.18f, h)
                                    lineTo(xOff, h)
                                    close()
                                }
                                drawPath(p, color = c)
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "Apache RTR 310",
                                color = Color.White,
                                fontFamily = AppFonts.DisplayBold,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (connState == ConnectionState.CONNECTED) AppColors.Emerald else AppColors.TextSecondary)
                                )
                                Text(
                                    text = when (connState) {
                                        ConnectionState.CONNECTED -> buildString {
                                            append(
                                                if (bridgeState == BikeBridgeState.STREAMING) {
                                                    "Connected (Phone bike bridge)"
                                                } else {
                                                    "Connected (${telemetry.activeSource.label})"
                                                }
                                            )
                                            if (telemetry.testMode) append(" · Test Mode")
                                        }
                                        ConnectionState.CONNECTING -> "Pairing with controller..."
                                        ConnectionState.SCANNING -> "Scanning nearby devices..."
                                        ConnectionState.DISCONNECTED -> "Offline bench preview"
                                    },
                                    color = if (connState == ConnectionState.CONNECTED) AppColors.Emerald else AppColors.TextSecondary,
                                    fontFamily = AppFonts.UiSans,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(AppColors.CardDark)
                                .border(0.6.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                                .springClickable { showThemeDialog = true }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = "App Theme",
                                tint = animatedPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        val bleCol by animateColorAsState(
                            targetValue = when (connState) {
                                ConnectionState.CONNECTED -> AppColors.Emerald
                                ConnectionState.SCANNING, ConnectionState.CONNECTING -> AppColors.NeonCyan
                                ConnectionState.DISCONNECTED -> animatedPrimary
                            },
                            animationSpec = tween(220),
                            label = "bleBtnCol"
                        )
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(bleCol.copy(alpha = 0.16f))
                                .border(0.75.dp, bleCol.copy(alpha = 0.55f), CircleShape)
                                .springClickable {
                                    if (connState == ConnectionState.CONNECTED) {
                                        vm.ble.disconnect()
                                    } else {
                                        launchBleScan()
                                    }
                                }
                                .padding(horizontal = 13.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = when (connState) {
                                    ConnectionState.CONNECTED -> Icons.Rounded.BluetoothConnected
                                    ConnectionState.SCANNING -> Icons.AutoMirrored.Rounded.BluetoothSearching
                                    else -> Icons.Rounded.Bluetooth
                                },
                                contentDescription = "BLE",
                                tint = bleCol,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = when (connState) {
                                    ConnectionState.CONNECTED -> "Connected"
                                    ConnectionState.SCANNING -> "Scanning"
                                    ConnectionState.CONNECTING -> "Pairing"
                                    ConnectionState.DISCONNECTED -> "Connect"
                                },
                                color = Color.White,
                                fontFamily = AppFonts.UiSans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.6.dp)
                        .background(Color.White.copy(alpha = 0.06f))
                )
            }
        },
        bottomBar = {
            // Calm OLED Bottom Navigation Bar (5 tabs)
            val items = listOf(
                Triple(MainNavTab.COCKPIT, "Signals", Icons.Rounded.Traffic),
                Triple(MainNavTab.RGB, "Studio", Icons.Rounded.AutoAwesome),
                Triple(MainNavTab.LEARNER, "Pitwall", Icons.Rounded.AutoFixHigh),
                Triple(MainNavTab.TEST, "Test", Icons.Rounded.Science),
                Triple(MainNavTab.SETUP, "Setup", Icons.Rounded.Settings)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(animatedBg)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.6.dp)
                        .background(Color.White.copy(alpha = 0.06f))
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items.forEach { (tab, label, icon) ->
                        val selected = mainTab == tab
                        val pillBg by animateColorAsState(
                            targetValue = if (selected) AppColors.CardElevated else Color.Transparent,
                            animationSpec = tween(180),
                            label = "navBg"
                        )
                        val contentCol by animateColorAsState(
                            targetValue = if (selected) animatedPrimary else AppColors.TextSecondary,
                            animationSpec = tween(180),
                            label = "navCol"
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(pillBg)
                                .springClickable(pressedScale = 0.94f) { vm.setMainTab(tab) }
                                .padding(vertical = 6.dp)
                        ) {
                            Icon(icon, contentDescription = label, tint = contentCol, modifier = Modifier.size(19.dp))
                            Text(
                                text = label,
                                color = if (selected) Color.White else AppColors.TextSecondary,
                                fontFamily = AppFonts.UiSans,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            AnimatedContent(
                targetState = mainTab,
                transitionSpec = {
                    (fadeIn(tween(210)) + slideInVertically(tween(210)) { it / 28 }) togetherWith
                        fadeOut(tween(140))
                },
                label = "mainTabTransition"
            ) { currentTab ->
            when (currentTab) {
                MainNavTab.COCKPIT -> CockpitScreen(
                    master = master,
                    events = events,
                    signals = signals,
                    telemetry = telemetry,
                    simFrame = simFrame,
                    testOverrideMask = testMask,
                    onSetPower = vm::setPower,
                    onToggleTest = vm::toggleTestOverride,
                    onUpdateMaster = vm::updateMaster,
                    onUpdateEvents = vm::updateEvents,
                    onUpdateSignals = vm::updateSignalConfig,
                    onApplyProfile = { m, e ->
                        vm.updateMaster(m, true)
                        m.segments.forEachIndexed { i, s -> vm.updateSegmentAt(i, s, true) }
                        vm.updateEvents(e, true)
                    },
                    onOpenRgbTab = { vm.setMainTab(MainNavTab.RGB) }
                )
                MainNavTab.RGB -> RgbStudioScreen(
                    subTab = rgbSubTab,
                    onSelectSubTab = vm::setRgbSubTab,
                    master = master,
                    selectedSegIdx = segIdx,
                    simFrame = simFrame,
                    testOverrideMask = testMask,
                    presets = presets,
                    playlistActive = playlistActive,
                    playlistIntervalSec = playlistSec,
                    nowMs = nowMs,
                    onToggleTest = vm::toggleTestOverride,
                    onSelectSegment = vm::selectSegment,
                    onUpdateMaster = vm::updateMaster,
                    onUpdateActiveSegment = vm::updateActiveSegment,
                    onUpdateSegmentAt = vm::updateSegmentAt,
                    onApplyPreset = vm::applyPreset,
                    onSaveNewPreset = { name -> vm.saveCurrentAsPreset(name) },
                    onToggleFavorite = vm::togglePresetFavorite,
                    onDeletePreset = vm::deletePreset,
                    onTogglePlaylist = vm::togglePlaylist,
                    onPlaylistIntervalChange = vm::setPlaylistInterval
                )
                MainNavTab.LEARNER -> SignalLearnerScreen(
                    stage = learnerStage,
                    targetSlot = learnerSlot,
                    ttsEnabled = learnerTts,
                    progressText = learnerText,
                    candidates = candidates,
                    signalConfig = signals,
                    telemetry = telemetry,
                    pitwall = pitwallLive,
                    bridgeState = bridgeState,
                    bridgeDetail = bridgeDetail,
                    snifferFeed = snifferFeed,
                    snifferTable = snifferTable,
                    snifferStreamActive = snifferStreamActive,
                    snifferPaused = snifferPaused,
                    noiseFilterActive = noiseFilterActive,
                    noiseCapturing = noiseCapturing,
                    onTogglePhoneBridge = { en -> togglePhoneBridgeWithPerm(en) },
                    onResetPitwallWatch = vm::resetPitwallBitWatch,
                    onSelectTarget = vm::setLearnerTargetSlot,
                    onToggleTts = vm::setLearnerTts,
                    onStartGuidedLearn = vm::startGuidedLearn,
                    onStopLearner = vm::stopSniffer,
                    onApplyCandidate = vm::applyLearnedCandidate,
                    onAssignManualRule = vm::assignManualRule,
                    onUpdateRule = vm::updateSignalRule,
                    onToggleSnifferMonitor = vm::toggleSnifferMonitor,
                    onToggleSnifferPaused = vm::toggleSnifferPaused,
                    onToggleNoiseFilter = vm::toggleNoiseFilter,
                    onClearSniffer = vm::clearSnifferFeed,
                    onOpenTestTab = { vm.setMainTab(MainNavTab.TEST) }
                )
                MainNavTab.TEST -> TestBenchScreen(
                    telemetry = telemetry,
                    signals = signals,
                    simFrame = simFrame,
                    masterPowerOn = master.powerOn,
                    testOverrideMask = testMask,
                    verifiedSignals = verifiedSignals,
                    eventLog = signalEventLog,
                    isConnected = connState == ConnectionState.CONNECTED,
                    onToggleTest = vm::toggleTestOverride,
                    onToggleTestMode = vm::setTestMode,
                    onClearVerification = vm::clearTestVerification,
                    onOpenLearner = { vm.setMainTab(MainNavTab.LEARNER) }
                )
                MainNavTab.SETUP -> SetupOtaScreen(
                    master = master,
                    events = events,
                    signals = signals,
                    telemetry = telemetry,
                    nearbyDevices = allNearby,
                    scanningNearby = scanningNearby,
                    otaProgress = otaProgress,
                    isConnected = connState == ConnectionState.CONNECTED,
                    bridgeState = bridgeState,
                    bridgeDetail = bridgeDetail,
                    bridgeRxCount = bridgeRxCount,
                    keepBridgeInBg = keepBridgeInBg,
                    savedSecurityPin = savedSecurityPin,
                    authErrorMsg = authErrorMsg,
                    testOverrideMask = testMask,
                    currentTheme = appTheme,
                    onSelectTheme = vm::setAppTheme,
                    onUpdateMaster = vm::updateMaster,
                    onUpdateEvents = vm::updateEvents,
                    onUpdateSignals = vm::updateSignalConfig,
                    onTogglePhoneBridge = { en -> togglePhoneBridgeWithPerm(en) },
                    onToggleBleSignalSlots = vm::toggleBleSignalSlots,
                    onToggleKeepBridgeBg = vm::setKeepBridgeInBg,
                    onToggleTestMode = vm::setTestMode,
                    onToggleTest = vm::toggleTestOverride,
                    onScanNearbyBle = { launchNearbyBikeScan() },
                    onApplySecurity = vm::applyControllerSecurity,
                    onStartOta = vm::startBleOtaFromUri,
                    onSystemAction = { act -> vm.ble.sendSystemAction(act) }
                )
            }
            }
        }
    }

    if (showScanDialog) {
        val listToShow = if (showAllBle) allNearby else discovered
        AlertDialog(
            onDismissRequest = {
                vm.ble.stopScan()
                showScanDialog = false
            },
            containerColor = AppColors.CardDark,
            title = { Text("Select RTR 310 ESP32", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showAllBle) "All Nearby BLE (${allNearby.size})" else "RTR310 Matches (${discovered.size})",
                            color = AppColors.TextSecondary,
                            fontSize = 11.sp
                        )
                        Text(
                            text = if (showAllBle) "Filter RTR310" else "Show All (${allNearby.size})",
                            color = AppColors.NeonCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { showAllBle = !showAllBle }
                        )
                    }
                    if (scanStatusMsg != null) {
                        Text(scanStatusMsg!!, color = AppColors.RacingRed, fontSize = 11.sp)
                    }
                    if (listToShow.isEmpty()) {
                        Text(
                            if (connState == ConnectionState.SCANNING) "Scanning for RTR310-TailLED..." else "No matching ESP32 found. Tap Show All or Rescan.",
                            color = AppColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    } else {
                        listToShow.take(10).forEach { dev ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(AppColors.BgObsidian.copy(alpha = 0.78f))
                                    .border(0.85.dp, AppColors.CardBorder, RoundedCornerShape(13.dp))
                                    .springClickable {
                                        vm.connectDevice(dev)
                                        showScanDialog = false
                                    }
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(dev.name, color = Color.White, fontFamily = AppFonts.DisplayBold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(dev.address, color = AppColors.TextSecondary, fontFamily = AppFonts.TelemetryMono, fontSize = 10.sp)
                                }
                                Text("${dev.rssi} dBm", color = AppColors.NeonCyan, fontFamily = AppFonts.TelemetryMono, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.ble.startScan(false) }) {
                    Text("Rescan", color = AppColors.NeonCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    vm.ble.stopScan()
                    showScanDialog = false
                }) { Text("Close", color = AppColors.TextSecondary) }
            }
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            containerColor = AppColors.CardDark,
            title = { Text("Select App Theme", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppThemePreset.entries.forEach { preset ->
                        val selected = preset == appTheme
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) preset.primaryAccent.copy(alpha = 0.16f) else preset.cardElevated)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) preset.primaryAccent else preset.cardBorder,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    vm.setAppTheme(preset)
                                    showThemeDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(preset.primaryAccent)
                                ) {
                                    if (selected) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = preset.onPrimaryAccent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                Column {
                                    Text(preset.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(preset.subtitle, color = AppColors.TextSecondary, fontSize = 10.sp)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(preset.primaryAccent))
                                Box(Modifier.size(10.dp).clip(CircleShape).background(preset.secondaryAccent))
                                Box(Modifier.size(10.dp).clip(CircleShape).background(preset.tertiaryAccent))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) {
                    Text("Done", color = AppColors.PrimaryAccent, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    var espPinInput by remember { mutableStateOf("") }
    if (authNeedsPin && connState == ConnectionState.CONNECTED) {
        AlertDialog(
            onDismissRequest = { vm.ble.disconnect() },
            containerColor = AppColors.CardDark,
            title = { Text("Unlock Tail Controller", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "This RTR310-TailLED controller is PIN protected. Enter your 6-digit access PIN.",
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = espPinInput,
                        onValueChange = { v -> espPinInput = v.filter { it.isDigit() }.take(6) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = { Text("6-digit Controller PIN") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AppColors.Emerald,
                            unfocusedBorderColor = AppColors.CardBorder,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedLabelColor = AppColors.Emerald,
                            unfocusedLabelColor = AppColors.TextSecondary
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = espPinInput.length == 6,
                    onClick = {
                        vm.submitAccessPin(espPinInput)
                        espPinInput = ""
                    }
                ) {
                    Text("Unlock", color = AppColors.Emerald, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.ble.disconnect() }) {
                    Text("Cancel", color = AppColors.TextSecondary)
                }
            }
        )
    }
    }
}
