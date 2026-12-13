package com.rtr310.taillights.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rtr310.taillights.ble.BikeBridgeBleClient
import com.rtr310.taillights.ble.BikeBridgeService
import com.rtr310.taillights.ble.BikeBridgeState
import com.rtr310.taillights.ble.ConnectionState
import com.rtr310.taillights.ble.DiscoveredDevice
import com.rtr310.taillights.ble.Esp32BleClient
import com.rtr310.taillights.ble.OtaProgressState
import com.rtr310.taillights.learner.LearnedCandidate
import com.rtr310.taillights.learner.SignalLearnerEngine
import com.rtr310.taillights.model.PitwallLiveState
import com.rtr310.taillights.model.EventConfigState
import com.rtr310.taillights.model.MasterState
import com.rtr310.taillights.model.PresetEntry
import com.rtr310.taillights.model.SegmentState
import com.rtr310.taillights.model.SignalActionEvent
import com.rtr310.taillights.model.SignalConfigState
import com.rtr310.taillights.model.SignalRuleState
import com.rtr310.taillights.model.SignalSlot
import com.rtr310.taillights.model.SignalSourceMode
import com.rtr310.taillights.model.SnifferFrame
import com.rtr310.taillights.model.SnifferIdRow
import com.rtr310.taillights.model.TelemetryStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.rtr310.taillights.storage.LocalPresetStore
import com.rtr310.taillights.ui.theme.AppColors
import com.rtr310.taillights.ui.theme.AppThemePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class MainNavTab(val label: String) {
    COCKPIT("Signals"),
    RGB("RGB FX"),
    LEARNER("Learner"),
    TEST("Test"),
    SETUP("Setup")
}

enum class RgbSubTab(val label: String) {
    EFFECTS("Effects"),
    COLOR("Color"),
    SEGMENTS("Segments"),
    PRESETS("Presets")
}

enum class LearnerStage { IDLE, BASELINE, ACTION, REVIEW }

class TailLightViewModel(application: Application) : AndroidViewModel(application) {

    val ble = Esp32BleClient(application)
    val bikeBridge = BikeBridgeBleClient(application)
    private val learner = SignalLearnerEngine(application)
    private val presetStore = LocalPresetStore(application)

    private val _mainTab = MutableStateFlow(MainNavTab.COCKPIT)
    val mainTab: StateFlow<MainNavTab> = _mainTab.asStateFlow()

    private val _rgbSubTab = MutableStateFlow(RgbSubTab.EFFECTS)
    val rgbSubTab: StateFlow<RgbSubTab> = _rgbSubTab.asStateFlow()

    private val _master = MutableStateFlow(MasterState())
    val master: StateFlow<MasterState> = _master.asStateFlow()

    private val _selectedSegmentIdx = MutableStateFlow(0)
    val selectedSegmentIdx: StateFlow<Int> = _selectedSegmentIdx.asStateFlow()

    private val _events = MutableStateFlow(EventConfigState())
    val events: StateFlow<EventConfigState> = _events.asStateFlow()

    private val _signals = MutableStateFlow(SignalConfigState())
    val signals: StateFlow<SignalConfigState> = _signals.asStateFlow()

    private val _testOverrideMask = MutableStateFlow(0)
    val testOverrideMask: StateFlow<Int> = _testOverrideMask.asStateFlow()

    private val _presets = MutableStateFlow(presetStore.loadPresets())
    val presets: StateFlow<List<PresetEntry>> = _presets.asStateFlow()

    private val _appTheme = MutableStateFlow(AppThemePreset.fromId(presetStore.getThemeId()))
    val appTheme: StateFlow<AppThemePreset> = _appTheme.asStateFlow()

    private val _playlistActive = MutableStateFlow(false)
    val playlistActive: StateFlow<Boolean> = _playlistActive.asStateFlow()

    private val _playlistIntervalSec = MutableStateFlow(8)
    val playlistIntervalSec: StateFlow<Int> = _playlistIntervalSec.asStateFlow()

    // Signal Learner State
    private val _learnerStage = MutableStateFlow(LearnerStage.IDLE)
    val learnerStage: StateFlow<LearnerStage> = _learnerStage.asStateFlow()

    private val _learnerTargetSlot = MutableStateFlow(SignalSlot.BLE_FRONT_BRAKE)
    val learnerTargetSlot: StateFlow<SignalSlot> = _learnerTargetSlot.asStateFlow()

    private val _learnerBusMode = MutableStateFlow(1)
    val learnerBusMode: StateFlow<Int> = _learnerBusMode.asStateFlow()

    private val _learnerTtsEnabled = MutableStateFlow(true)
    val learnerTtsEnabled: StateFlow<Boolean> = _learnerTtsEnabled.asStateFlow()

    private val _learnerProgressText = MutableStateFlow("Connect bike via Phone Bridge, watch Pitwall bits below, or capture a switch")
    val learnerProgressText: StateFlow<String> = _learnerProgressText.asStateFlow()

    private val _pitwallLive = MutableStateFlow(PitwallLiveState())
    val pitwallLive: StateFlow<PitwallLiveState> = _pitwallLive.asStateFlow()

    private val _learnedCandidates = MutableStateFlow<List<LearnedCandidate>>(emptyList())
    val learnedCandidates: StateFlow<List<LearnedCandidate>> = _learnedCandidates.asStateFlow()

    private val _snifferFeed = MutableStateFlow<List<SnifferFrame>>(emptyList())
    val snifferFeed: StateFlow<List<SnifferFrame>> = _snifferFeed.asStateFlow()

    private val _snifferTable = MutableStateFlow<List<SnifferIdRow>>(emptyList())
    val snifferTable: StateFlow<List<SnifferIdRow>> = _snifferTable.asStateFlow()

    private val _snifferStreamActive = MutableStateFlow(false)
    val snifferStreamActive: StateFlow<Boolean> = _snifferStreamActive.asStateFlow()

    private val _noiseFilterActive = MutableStateFlow(false)
    val noiseFilterActive: StateFlow<Boolean> = _noiseFilterActive.asStateFlow()

    private val _noiseCapturing = MutableStateFlow(false)
    val noiseCapturing: StateFlow<Boolean> = _noiseCapturing.asStateFlow()

    private val _signalEventLog = MutableStateFlow<List<SignalActionEvent>>(emptyList())
    val signalEventLog: StateFlow<List<SignalActionEvent>> = _signalEventLog.asStateFlow()

    private val _verifiedSignals = MutableStateFlow<Set<String>>(emptySet())
    val verifiedSignals: StateFlow<Set<String>> = _verifiedSignals.asStateFlow()

    private val _snifferPaused = MutableStateFlow(false)
    val snifferPaused: StateFlow<Boolean> = _snifferPaused.asStateFlow()

    private val _brakeStartMs = MutableStateFlow(0L)
    val brakeStartMs: StateFlow<Long> = _brakeStartMs.asStateFlow()

    val connState: StateFlow<ConnectionState> = ble.connState
    val connectedDevice: StateFlow<DiscoveredDevice?> = ble.connectedDevice
    val discoveredDevices: StateFlow<List<DiscoveredDevice>> = ble.discoveredDevices
    val allNearbyDevices: StateFlow<List<DiscoveredDevice>> = ble.allNearbyDevices
    val scanningNearby: StateFlow<Boolean> = ble.scanningNearby
    val scanStatusMsg: StateFlow<String?> = ble.scanStatusMsg
    val telemetry: StateFlow<TelemetryStatus> = ble.status
    val otaProgress: StateFlow<OtaProgressState> = ble.otaProgress
    val bridgeState: StateFlow<BikeBridgeState> = bikeBridge.bridgeState
    val bridgeDetail: StateFlow<String> = bikeBridge.statusDetail
    val bridgeRxCount: StateFlow<Long> = bikeBridge.rxCount
    val authNeedsPin: StateFlow<Boolean> = ble.authNeedsPin
    val authErrorMsg: StateFlow<String?> = ble.authErrorMsg

    private val _keepBridgeInBg = MutableStateFlow(presetStore.getKeepBridgeInBg())
    val keepBridgeInBg: StateFlow<Boolean> = _keepBridgeInBg.asStateFlow()

    private val _phoneBridgeAuto = MutableStateFlow(presetStore.getPhoneBridgeAuto())
    val phoneBridgeAuto: StateFlow<Boolean> = _phoneBridgeAuto.asStateFlow()

    private val _savedSecurityPin = MutableStateFlow(presetStore.getSecurityPin())
    val savedSecurityPin: StateFlow<String> = _savedSecurityPin.asStateFlow()

    private var masterDebounceJob: Job? = null
    private var segDebounceJob: Job? = null
    private var eventDebounceJob: Job? = null
    private var playlistJob: Job? = null
    private var learnerJob: Job? = null
    private var noiseJob: Job? = null
    private val snifferRowMap = LinkedHashMap<Pair<Int, Long>, SnifferIdRow>()
    private var lastFrame11Bytes: ByteArray? = null
    private var lastTableEmitMs = 0L
    private var nextEventId = 1L
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    init {
        AppColors.applyTheme(_appTheme.value)
        ble.setCredentials(presetStore.getOrCreateOwnerKey(), _savedSecurityPin.value)
        viewModelScope.launch {
            bikeBridge.bridgeState.collect { st ->
                val active = st != BikeBridgeState.OFF && st != BikeBridgeState.ERROR
                if (active && _keepBridgeInBg.value) {
                    BikeBridgeService.startOrUpdate(getApplication(), bikeBridge.statusDetail.value)
                } else {
                    BikeBridgeService.stop(getApplication())
                }
            }
        }
        viewModelScope.launch {
            bikeBridge.statusDetail.collect { detail ->
                val st = bikeBridge.bridgeState.value
                val active = st != BikeBridgeState.OFF && st != BikeBridgeState.ERROR
                if (active && _keepBridgeInBg.value) {
                    BikeBridgeService.startOrUpdate(getApplication(), detail)
                }
            }
        }
        viewModelScope.launch {
            ble.syncedMaster.collect { _master.value = it }
        }
        viewModelScope.launch {
            ble.syncedEvents.collect { _events.value = it }
        }
        viewModelScope.launch {
            ble.syncedSignals.collect { _signals.value = it }
        }
        viewModelScope.launch {
            ble.connState.collect { st ->
                if (st == ConnectionState.CONNECTED) {
                    ble.connectedDevice.value?.address?.let { addr ->
                        if (addr.isNotBlank()) presetStore.saveLastEspMac(addr)
                    }
                    if (_phoneBridgeAuto.value) {
                        delay(300)
                        if (ble.connState.value == ConnectionState.CONNECTED) {
                            ble.sendSystemAction(5)
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            bikeBridge.bikeFrames.collect { frame ->
                val d = frame.data
                if (d.size >= 19) {
                    when (frame.frameId.toInt()) {
                        0x11 -> {
                            val b3 = d[3].toInt() and 0xFF
                            val b12 = d[12].toInt() and 0xFF
                            val b17 = d[17].toInt() and 0xFF
                            val cur = _pitwallLive.value
                            val delta = if (cur.hasFrame11) (cur.byte3 xor b3) else 0
                            val prevArr = lastFrame11Bytes
                            var nextEvents = cur.recentEvents
                            if (prevArr != null) {
                                val changedParts = mutableListOf<String>()
                                for (idx in 2..17) {
                                    val ov = prevArr[idx].toInt() and 0xFF
                                    val nv = d[idx].toInt() and 0xFF
                                    if (ov != nv) {
                                        changedParts.add("[$idx] %02X->%02X".format(ov, nv))
                                    }
                                }
                                if (changedParts.isNotEmpty()) {
                                    val line = "${timeFmt.format(Date())}  0x11 ${changedParts.joinToString("  ")}"
                                    nextEvents = (listOf(line) + nextEvents).take(12)
                                }
                            }
                            lastFrame11Bytes = d.copyOf()
                            val batV = d[6].toInt() and 0xFF
                            _pitwallLive.value = cur.copy(
                                hasFrame11 = true,
                                byte3 = b3,
                                byte12 = b12,
                                byte17 = b17,
                                changedMaskByte3 = cur.changedMaskByte3 or delta,
                                rxCount11 = cur.rxCount11 + 1L,
                                batteryVolts = if (batV > 0) batV.toFloat() else cur.batteryVolts,
                                recentEvents = nextEvents
                            )
                        }
                        0x10 -> {
                            val spd = d[2].toInt() and 0xFF
                            val rpm = ((d[16].toInt() and 0xFF) shl 8) or (d[17].toInt() and 0xFF)
                            _pitwallLive.value = _pitwallLive.value.copy(speedKph = spd, rpm = rpm)
                        }
                        0x18 -> {
                            val dv = d[11].toInt() and 0xFF
                            if (dv > 0) _pitwallLive.value = _pitwallLive.value.copy(batteryVolts = dv / 10f)
                        }
                    }
                }
                if (!_snifferPaused.value && (_snifferStreamActive.value || _mainTab.value == MainNavTab.LEARNER)) {
                    _snifferFeed.value = (listOf(frame) + _snifferFeed.value).take(80)
                    updateSnifferTable(frame)
                }
                when (_learnerStage.value) {
                    LearnerStage.BASELINE -> learner.recordBaselineFrame(frame)
                    LearnerStage.ACTION -> learner.recordActionFrame(frame)
                    else -> {}
                }
            }
        }
        viewModelScope.launch {
            ble.snifferFrames.collect { frame ->
                if (bikeBridge.bridgeState.value == BikeBridgeState.STREAMING) return@collect
                if (!_snifferPaused.value) {
                    _snifferFeed.value = (listOf(frame) + _snifferFeed.value).take(80)
                    updateSnifferTable(frame)
                }
                when (_learnerStage.value) {
                    LearnerStage.BASELINE -> learner.recordBaselineFrame(frame)
                    LearnerStage.ACTION -> learner.recordActionFrame(frame)
                    else -> {}
                }
            }
        }
        viewModelScope.launch {
            var prevBrake = false
            var prevFront = false
            var prevRear = false
            var prevLeft = false
            var prevRight = false
            var prevHaz = false
            var prevStand = false
            var prevKill = false
            var initialized = false
            ble.status.collect { st ->
                val br = st.frontBrake || st.rearBrake || ((_testOverrideMask.value and 0x01) != 0)
                if (br && !prevBrake) _brakeStartMs.value = System.currentTimeMillis()
                prevBrake = br

                val liveFront = st.frontBrake
                val liveRear = st.rearBrake
                val liveLeft = st.leftInd
                val liveRight = st.rightInd
                val liveHaz = st.hazard
                val liveStand = st.sideStand
                val liveKill = st.killSwitch

                if (!initialized) {
                    initialized = true
                } else {
                    val realBusActive = (_testOverrideMask.value == 0) &&
                        (st.clusterConnected || bikeBridge.bridgeState.value == BikeBridgeState.STREAMING || st.activeSource == SignalSourceMode.BLE_CLUSTER)
                    val srcLbl = when {
                        (_testOverrideMask.value != 0) -> "Bench"
                        bikeBridge.bridgeState.value == BikeBridgeState.STREAMING -> "Bridge"
                        st.clusterConnected || st.activeSource == SignalSourceMode.BLE_CLUSTER -> "BLE"
                        else -> st.activeSource.label
                    }
                    fun recordChange(key: String, label: String, nowOn: Boolean, slotBle: SignalSlot) {
                        val r = _signals.value.rules.getOrNull(slotBle.index)
                        val summary = if (r != null && r.enabled) {
                            "0x${r.frameId.toString(16).uppercase()}[${r.byteIdx}] & 0x%02X".format(r.mask)
                        } else if (_testOverrideMask.value != 0) {
                            "Manual bench override"
                        } else {
                            srcLbl
                        }
                        val entry = SignalActionEvent(
                            id = nextEventId++,
                            timeLabel = timeFmt.format(Date()),
                            sourceLabel = srcLbl,
                            signalName = label,
                            active = nowOn,
                            ruleSummary = summary
                        )
                        _signalEventLog.value = (listOf(entry) + _signalEventLog.value).take(30)
                        if (nowOn && realBusActive) {
                            _verifiedSignals.value = _verifiedSignals.value + key
                        }
                    }

                    if (liveFront != prevFront) recordChange("FRONT_BRAKE", "Front Brake", liveFront, SignalSlot.BLE_FRONT_BRAKE)
                    if (liveRear != prevRear) recordChange("REAR_BRAKE", "Rear Brake", liveRear, SignalSlot.BLE_REAR_BRAKE)
                    if (liveLeft != prevLeft) recordChange("LEFT", "Left Indicator", liveLeft, SignalSlot.BLE_LEFT_IND)
                    if (liveRight != prevRight) recordChange("RIGHT", "Right Indicator", liveRight, SignalSlot.BLE_RIGHT_IND)
                    if (liveHaz != prevHaz) recordChange("HAZARD", "Hazard", liveHaz, SignalSlot.BLE_HAZARD)
                    if (liveStand != prevStand) recordChange("STAND", "Side Stand", liveStand, SignalSlot.BLE_SIDE_STAND)
                    if (liveKill != prevKill) recordChange("KILL", "Kill Switch", liveKill, SignalSlot.BLE_KILL_SW)
                }

                prevFront = liveFront
                prevRear = liveRear
                prevLeft = liveLeft
                prevRight = liveRight
                prevHaz = liveHaz
                prevStand = liveStand
                prevKill = liveKill
            }
        }
    }

    fun setAppTheme(theme: AppThemePreset) {
        _appTheme.value = theme
        AppColors.applyTheme(theme)
        presetStore.saveThemeId(theme.id)
    }

    fun setMainTab(tab: MainNavTab) {
        if (_mainTab.value == MainNavTab.LEARNER && tab != MainNavTab.LEARNER) {
            stopSniffer()
        }
        _mainTab.value = tab
    }

    fun setRgbSubTab(tab: RgbSubTab) {
        _rgbSubTab.value = tab
    }

    fun selectSegment(index: Int) {
        _selectedSegmentIdx.value = index.coerceIn(0, 3)
    }

    fun setPower(on: Boolean) {
        updateMaster(_master.value.copy(powerOn = on), immediate = true)
    }

    fun togglePower() {
        setPower(!_master.value.powerOn)
    }

    fun updateMaster(newState: MasterState, immediate: Boolean = false) {
        _master.value = newState
        if (ble.connState.value != ConnectionState.CONNECTED) return
        masterDebounceJob?.cancel()
        if (immediate) {
            ble.sendMasterConfig(newState, withResponse = true)
        } else {
            masterDebounceJob = viewModelScope.launch {
                delay(45)
                ble.sendMasterConfig(newState, withResponse = false)
            }
        }
    }

    fun updateActiveSegment(transform: (SegmentState) -> SegmentState, immediate: Boolean = false) {
        val idx = _selectedSegmentIdx.value
        val cur = _master.value
        val updatedSeg = transform(cur.segments[idx])
        updateSegmentAt(idx, updatedSeg, immediate)
    }

    fun updateSegmentAt(idx: Int, seg: SegmentState, immediate: Boolean = false) {
        val cur = _master.value
        val list = cur.segments.toMutableList().apply { set(idx, seg) }
        _master.value = cur.copy(segments = list, activePresetId = 255)
        if (ble.connState.value != ConnectionState.CONNECTED) return

        segDebounceJob?.cancel()
        if (immediate) {
            ble.sendSegmentConfig(idx, seg, withResponse = true)
        } else {
            segDebounceJob = viewModelScope.launch {
                delay(45)
                ble.sendSegmentConfig(idx, seg, withResponse = false)
            }
        }
    }

    fun updateEvents(newEvents: EventConfigState, immediate: Boolean = false) {
        if (newEvents.brakeStyle != _events.value.brakeStyle) {
            _brakeStartMs.value = System.currentTimeMillis()
        }
        _events.value = newEvents
        if (ble.connState.value != ConnectionState.CONNECTED) return
        eventDebounceJob?.cancel()
        if (immediate) {
            ble.sendEventConfig(newEvents, withResponse = true)
        } else {
            eventDebounceJob = viewModelScope.launch {
                delay(45)
                ble.sendEventConfig(newEvents, withResponse = false)
            }
        }
    }

    fun updateSignalConfig(newSignals: SignalConfigState) {
        _signals.value = newSignals
        if (ble.connState.value == ConnectionState.CONNECTED) {
            ble.sendSignalConfig(newSignals)
        }
    }

    fun updateSignalRule(rule: SignalRuleState) {
        val list = _signals.value.rules.toMutableList()
        if (rule.slot in list.indices) {
            list[rule.slot] = rule
            _signals.value = _signals.value.copy(rules = list)
            if (ble.connState.value == ConnectionState.CONNECTED) {
                ble.sendSignalRule(rule)
            }
        }
    }

    fun toggleTestOverride(bitMask: Int) {
        val cur = _testOverrideMask.value
        val next = if (bitMask == 0) 0 else (cur xor bitMask)
        if ((next and 0x01) != 0 && (cur and 0x01) == 0) {
            _brakeStartMs.value = System.currentTimeMillis()
        }
        _testOverrideMask.value = next
        if (ble.connState.value == ConnectionState.CONNECTED) {
            ble.sendTestOverride(next)
        }
    }

    fun applyPreset(preset: PresetEntry) {
        val m = preset.master.copy(activePresetId = preset.id)
        _master.value = m
        if (ble.connState.value == ConnectionState.CONNECTED) {
            ble.sendMasterConfig(m, withResponse = true)
            m.segments.forEachIndexed { idx, seg ->
                ble.sendSegmentConfig(idx, seg, withResponse = true)
            }
        }
    }

    fun saveCurrentAsPreset(name: String, slotId: Int? = null) {
        val curList = _presets.value.toMutableList()
        val id = slotId ?: (0 until 16).firstOrNull { cand -> curList.none { it.id == cand } } ?: 0
        val entry = PresetEntry(id = id, name = name.ifBlank { "Preset ${id + 1}" }, master = _master.value.copy(activePresetId = id))
        val existingIdx = curList.indexOfFirst { it.id == id }
        if (existingIdx >= 0) curList[existingIdx] = entry else curList.add(entry)
        _presets.value = curList.sortedBy { it.id }
        presetStore.savePresets(_presets.value)
        if (ble.connState.value == ConnectionState.CONNECTED && id in 0..15) {
            ble.sendPresetAction(1, id, entry.name)
        }
    }

    fun togglePresetFavorite(id: Int) {
        _presets.value = _presets.value.map { if (it.id == id) it.copy(isFavorite = !it.isFavorite) else it }
        presetStore.savePresets(_presets.value)
    }

    fun deletePreset(id: Int) {
        _presets.value = _presets.value.filterNot { it.id == id }
        presetStore.savePresets(_presets.value)
        if (ble.connState.value == ConnectionState.CONNECTED && id in 0..15) {
            ble.sendPresetAction(2, id)
        }
    }

    fun setPlaylistInterval(sec: Int) {
        _playlistIntervalSec.value = sec.coerceIn(3, 60)
    }

    fun togglePlaylist() {
        if (_playlistActive.value) {
            playlistJob?.cancel()
            _playlistActive.value = false
        } else {
            val pool = _presets.value.filter { it.isFavorite }.ifEmpty { _presets.value }
            if (pool.isEmpty()) return
            _playlistActive.value = true
            playlistJob = viewModelScope.launch {
                var idx = 0
                while (_playlistActive.value && pool.isNotEmpty()) {
                    applyPreset(pool[idx % pool.size])
                    idx++
                    delay(_playlistIntervalSec.value * 1000L)
                }
            }
        }
    }

    fun setLearnerTargetSlot(slot: SignalSlot) {
        _learnerTargetSlot.value = slot
        _learnerBusMode.value = 1
    }

    fun resetPitwallBitWatch() {
        _pitwallLive.value = _pitwallLive.value.copy(changedMaskByte3 = 0, recentEvents = emptyList())
    }

    fun setLearnerBusMode(mode: Int) {
        _learnerBusMode.value = mode
        if (_snifferStreamActive.value && ble.connState.value == ConnectionState.CONNECTED) {
            ble.sendSnifferMode(mode)
        }
    }

    fun setLearnerTts(enabled: Boolean) {
        _learnerTtsEnabled.value = enabled
    }

    fun toggleSnifferMonitor(active: Boolean) {
        _snifferStreamActive.value = active
        if (ble.connState.value == ConnectionState.CONNECTED) {
            ble.sendSnifferMode(if (active) _learnerBusMode.value else 0)
        }
    }

    fun toggleSnifferPaused() {
        _snifferPaused.value = !_snifferPaused.value
    }

    fun clearSnifferFeed() {
        _snifferFeed.value = emptyList()
        snifferRowMap.clear()
        _snifferTable.value = emptyList()
        _noiseFilterActive.value = false
    }

    fun toggleNoiseFilter(enable: Boolean) {
        noiseJob?.cancel()
        if (!enable) {
            _noiseCapturing.value = false
            _noiseFilterActive.value = false
            snifferRowMap.replaceAll { _, row -> row.copy(noisyByteMask = 0) }
            emitSnifferTableNow()
            return
        }
        _noiseFilterActive.value = true
        _noiseCapturing.value = true
        if (!_snifferStreamActive.value && ble.connState.value == ConnectionState.CONNECTED) {
            toggleSnifferMonitor(true)
        }
        noiseJob = viewModelScope.launch {
            delay(2500)
            _noiseCapturing.value = false
        }
    }

    private fun updateSnifferTable(frame: SnifferFrame) {
        val now = frame.timestampMs
        val key = frame.busType to frame.frameId
        val prev = snifferRowMap[key]
        val changedTimes = prev?.byteChangedAtMs?.copyOf() ?: LongArray(20)
        var noisyMask = prev?.noisyByteMask ?: 0
        var nonNoisyChange = (prev == null)

        val checkLen = minOf(frame.dlc, frame.data.size, 20)
        if (prev != null) {
            for (i in 0 until checkLen) {
                val oldB = if (i < prev.data.size) prev.data[i] else 0
                if (oldB != frame.data[i]) {
                    if (_noiseCapturing.value) {
                        noisyMask = noisyMask or (1 shl i)
                    } else if ((noisyMask and (1 shl i)) == 0) {
                        changedTimes[i] = now
                        nonNoisyChange = true
                    }
                }
            }
        }

        snifferRowMap[key] = SnifferIdRow(
            busType = frame.busType,
            frameId = frame.frameId,
            dlc = frame.dlc,
            data = frame.data.copyOf(),
            byteChangedAtMs = changedTimes,
            rxCount = (prev?.rxCount ?: 0L) + 1L,
            lastSeenMs = now,
            noisyByteMask = noisyMask
        )

        if (nonNoisyChange || (now - lastTableEmitMs >= 130L)) {
            lastTableEmitMs = now
            emitSnifferTableNow()
        }
    }

    private fun emitSnifferTableNow() {
        val now = System.currentTimeMillis()
        _snifferTable.value = snifferRowMap.values.sortedWith(
            compareByDescending<SnifferIdRow> { row ->
                row.byteChangedAtMs.any { t -> (now - t) < 1600L }
            }.thenBy { it.busType }.thenBy { it.frameId }
        )
    }

    fun assignManualRule(slot: SignalSlot, frameId: Long, byteIdx: Int, mask: Int, matchVal: Int, invert: Boolean) {
        updateSignalRule(
            SignalRuleState(
                slot = slot.index,
                enabled = true,
                byteIdx = byteIdx.coerceIn(0, 19),
                mask = mask.coerceIn(1, 255),
                matchVal = matchVal and 0xFF,
                invert = invert,
                frameId = frameId
            )
        )
        _learnerProgressText.value = "Mapped ${slot.label} -> 0x${frameId.toString(16).uppercase()}[$byteIdx] & 0x%02X".format(mask)
    }

    fun clearTestVerification() {
        _signalEventLog.value = emptyList()
        _verifiedSignals.value = emptySet()
    }

    fun startGuidedLearn() {
        learnerJob?.cancel()
        learner.clear()
        _learnedCandidates.value = emptyList()
        _snifferPaused.value = false
        _learnerBusMode.value = 1

        if (bikeBridge.bridgeState.value == BikeBridgeState.OFF || bikeBridge.bridgeState.value == BikeBridgeState.ERROR) {
            togglePhoneBikeBridge(true)
        }
        if (ble.connState.value == ConnectionState.CONNECTED) {
            ble.sendSnifferMode(1)
        }

        learnerJob = viewModelScope.launch {
            if (bikeBridge.bridgeState.value != BikeBridgeState.STREAMING) {
                _learnerProgressText.value = "Waiting for Phone Bridge stream..."
                var waitMs = 0
                while (bikeBridge.bridgeState.value != BikeBridgeState.STREAMING && waitMs < 6000) {
                    delay(250)
                    waitMs += 250
                }
            }
            _learnerStage.value = LearnerStage.BASELINE
            _learnerProgressText.value = "Step 1/2: Keep switch RELEASED (3s)..."
            learner.speak("Recording idle baseline. Release controls.", _learnerTtsEnabled.value)
            repeat(6) {
                delay(500)
                _learnerProgressText.value = "Step 1/2: Recording idle baseline (${learner.baselineCount()} frames)..."
            }

            _learnerStage.value = LearnerStage.ACTION
            val actionLabel = _learnerTargetSlot.value.label.removePrefix("BLE ").removePrefix("CAN ")
            _learnerProgressText.value = "Step 2/2: HOLD $actionLabel steady NOW (4s)..."
            learner.speak("Hold $actionLabel now.", _learnerTtsEnabled.value)
            repeat(8) {
                delay(500)
                _learnerProgressText.value = "Step 2/2: Hold $actionLabel (${learner.actionCount()} frames)..."
            }

            _learnerStage.value = LearnerStage.REVIEW
            learner.speak("Release $actionLabel.", _learnerTtsEnabled.value)
            if (ble.connState.value == ConnectionState.CONNECTED) {
                ble.sendSnifferMode(0)
            }

            val baseN = learner.baselineCount()
            val actN = learner.actionCount()
            val diffs = learner.analyzeDiffs()
            val summary = learner.summarize()
            _learnedCandidates.value = diffs
            _learnerProgressText.value = when {
                baseN == 0 || actN == 0 -> "No BLE 0x5A frames arrived ($baseN base / $actN action). Check Phone Bridge status."
                diffs.isEmpty() -> "No change detected — $summary"
                else -> "Found ${diffs.size} candidate(s)! $summary"
            }
        }
    }

    fun stopSniffer() {
        learnerJob?.cancel()
        noiseJob?.cancel()
        _snifferStreamActive.value = false
        _noiseCapturing.value = false
        if (_learnerStage.value != LearnerStage.REVIEW) {
            _learnerStage.value = LearnerStage.IDLE
        }
        if (ble.connState.value == ConnectionState.CONNECTED) {
            ble.sendSnifferMode(0)
        }
    }

    fun applyLearnedCandidate(candidate: LearnedCandidate) {
        val rule = candidate.toSignalRule(_learnerTargetSlot.value)
        updateSignalRule(rule)
        _learnerProgressText.value = "Saved ${_learnerTargetSlot.value.label} → ID 0x${candidate.frameId.toString(16).uppercase()} byte[${candidate.byteIdx}] mask 0x${candidate.bitmask.toString(16).uppercase()}"
    }

    fun startBleOtaFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val bytes = runCatching {
                getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull() ?: return@launch
            ble.startBleOta(bytes)
        }
    }

    fun connectDevice(device: DiscoveredDevice) {
        presetStore.saveLastEspMac(device.address)
        ble.connect(device.address)
    }

    fun togglePhoneBikeBridge(enable: Boolean) {
        if (enable) {
            val sig = _signals.value
            val pinHex = if (sig.hasPinnedMac) {
                sig.clusterMac.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
            } else {
                null
            }
            bikeBridge.startBridge(pinHex) { frame ->
                ble.sendBridgeFrame(frame)
            }
        } else {
            bikeBridge.stopBridge()
            BikeBridgeService.stop(getApplication())
        }
    }

    fun ensureAutoConnectOnLaunch() {
        ble.startAutoWatch(presetStore.getLastEspMac())
        if (_phoneBridgeAuto.value) {
            val st = bikeBridge.bridgeState.value
            if (st == BikeBridgeState.OFF || st == BikeBridgeState.ERROR) {
                togglePhoneBikeBridge(true)
            }
        }
    }

    fun setPhoneBridgeEnabled(enable: Boolean) {
        _phoneBridgeAuto.value = enable
        presetStore.savePhoneBridgeAuto(enable)
        if (enable) {
            if (ble.connState.value == ConnectionState.CONNECTED) {
                ble.sendSystemAction(5)
            }
            updateSignalConfig(_signals.value.copy(sourceMode = SignalSourceMode.BLE_CLUSTER))
            togglePhoneBikeBridge(true)
        } else {
            togglePhoneBikeBridge(false)
        }
    }

    fun toggleBleSignalSlots(slots: List<Int>, enable: Boolean) {
        slots.forEach { slotIdx ->
            val cur = _signals.value.rules.getOrNull(slotIdx) ?: return@forEach
            updateSignalRule(cur.copy(enabled = enable))
        }
    }

    fun setKeepBridgeInBg(enabled: Boolean) {
        _keepBridgeInBg.value = enabled
        presetStore.saveKeepBridgeInBg(enabled)
        val st = bikeBridge.bridgeState.value
        val active = st != BikeBridgeState.OFF && st != BikeBridgeState.ERROR
        if (enabled && active) {
            BikeBridgeService.startOrUpdate(getApplication(), bikeBridge.statusDetail.value)
        } else {
            BikeBridgeService.stop(getApplication())
        }
    }

    fun submitAccessPin(pin: String) {
        val clean = pin.filter { it.isDigit() }.padEnd(6, '0').take(6)
        _savedSecurityPin.value = clean
        presetStore.saveSecurityPin(clean)
        ble.submitAccessPin(clean)
    }

    fun applyControllerSecurity(lockMode: Int, stealth: Boolean, pin6: String) {
        val clean = pin6.filter { it.isDigit() }.padEnd(6, '0').take(6)
        _savedSecurityPin.value = clean
        presetStore.saveSecurityPin(clean)
        val key = presetStore.getOrCreateOwnerKey()
        ble.setCredentials(key, clean)
        if (ble.connState.value == ConnectionState.CONNECTED) {
            ble.sendSecurityConfig(lockMode, stealth, clean, key)
        }
    }

    fun setTestMode(enabled: Boolean) {
        if (ble.connState.value == ConnectionState.CONNECTED) {
            ble.sendTestMode(enabled)
        }
    }

    override fun onCleared() {
        super.onCleared()
        learner.shutdown()
        bikeBridge.stopBridge()
        BikeBridgeService.stop(getApplication())
        ble.disconnect()
    }
}
