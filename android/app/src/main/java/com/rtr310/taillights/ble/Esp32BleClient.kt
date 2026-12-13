package com.rtr310.taillights.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import com.rtr310.taillights.model.EventConfigState
import com.rtr310.taillights.model.LEDS_PER_SIDE
import com.rtr310.taillights.model.MasterState
import com.rtr310.taillights.model.SegmentState
import com.rtr310.taillights.model.SignalConfigState
import com.rtr310.taillights.model.SignalRuleState
import com.rtr310.taillights.model.SignalSourceMode
import com.rtr310.taillights.model.SnifferFrame
import com.rtr310.taillights.model.StripTarget
import com.rtr310.taillights.model.TelemetryStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.zip.CRC32

object BleUuids {
    val SERVICE: UUID     = UUID.fromString("72743331-0001-4000-8000-00805f9b34fb")
    val CHAR_CMD: UUID    = UUID.fromString("72743331-0002-4000-8000-00805f9b34fb")
    val CHAR_STATUS: UUID = UUID.fromString("72743331-0003-4000-8000-00805f9b34fb")
    val CHAR_SNIFF: UUID  = UUID.fromString("72743331-0004-4000-8000-00805f9b34fb")
    val CHAR_OTA: UUID    = UUID.fromString("72743331-0005-4000-8000-00805f9b34fb")
    val CHAR_SYNC: UUID   = UUID.fromString("72743331-0006-4000-8000-00805f9b34fb")
    val CCCD: UUID        = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    val TVS_CLUSTER: UUID = UUID.fromString("5456534d-5647-5341-5342-454e544f5251")
}

enum class ConnectionState { DISCONNECTED, SCANNING, CONNECTING, CONNECTED }

data class DiscoveredDevice(
    val name: String,
    val address: String,
    val rssi: Int,
    val isTvsBike: Boolean = false
)

data class OtaProgressState(
    val inProgress: Boolean = false,
    val progressPct: Int = 0,
    val statusText: String = "Idle",
    val error: Boolean = false
)

private data class QueuedCmd(
    val payload: ByteArray,
    val withResponse: Boolean
)

@SuppressLint("MissingPermission")
class Esp32BleClient(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val btAdapter: BluetoothAdapter? get() = btManager.adapter

    private val _connState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connState: StateFlow<ConnectionState> = _connState.asStateFlow()

    private val _connectedDevice = MutableStateFlow<DiscoveredDevice?>(null)
    val connectedDevice: StateFlow<DiscoveredDevice?> = _connectedDevice.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<DiscoveredDevice>> = _discoveredDevices.asStateFlow()

    private val _allNearbyDevices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val allNearbyDevices: StateFlow<List<DiscoveredDevice>> = _allNearbyDevices.asStateFlow()

    private val _scanStatusMsg = MutableStateFlow<String?>(null)
    val scanStatusMsg: StateFlow<String?> = _scanStatusMsg.asStateFlow()

    private val _scanningNearby = MutableStateFlow(false)
    val scanningNearby: StateFlow<Boolean> = _scanningNearby.asStateFlow()

    private val _status = MutableStateFlow(TelemetryStatus())
    val status: StateFlow<TelemetryStatus> = _status.asStateFlow()

    private val _syncedMaster = MutableSharedFlow<MasterState>(extraBufferCapacity = 4)
    val syncedMaster: SharedFlow<MasterState> = _syncedMaster.asSharedFlow()

    private val _syncedEvents = MutableSharedFlow<EventConfigState>(extraBufferCapacity = 4)
    val syncedEvents: SharedFlow<EventConfigState> = _syncedEvents.asSharedFlow()

    private val _syncedSignals = MutableSharedFlow<SignalConfigState>(extraBufferCapacity = 4)
    val syncedSignals: SharedFlow<SignalConfigState> = _syncedSignals.asSharedFlow()

    private val _syncedPresetMask = MutableStateFlow(0)
    val syncedPresetMask: StateFlow<Int> = _syncedPresetMask.asStateFlow()

    private val _snifferFrames = MutableSharedFlow<SnifferFrame>(extraBufferCapacity = 64)
    val snifferFrames: SharedFlow<SnifferFrame> = _snifferFrames.asSharedFlow()

    private val _otaProgress = MutableStateFlow(OtaProgressState())
    val otaProgress: StateFlow<OtaProgressState> = _otaProgress.asStateFlow()

    private val _authNeedsPin = MutableStateFlow(false)
    val authNeedsPin: StateFlow<Boolean> = _authNeedsPin.asStateFlow()

    private val _authErrorMsg = MutableStateFlow<String?>(null)
    val authErrorMsg: StateFlow<String?> = _authErrorMsg.asStateFlow()

    private var gatt: BluetoothGatt? = null
    private var cmdChar: BluetoothGattCharacteristic? = null
    private var otaChar: BluetoothGattCharacteristic? = null
    private var currentMtu: Int = 23

    private val gattOpMutex = Mutex()
    private val cmdQueue = Channel<QueuedCmd>(Channel.UNLIMITED)
    private var pendingWrite: CompletableDeferred<Int>? = null
    private var pendingDescWrite: CompletableDeferred<Int>? = null
    private var pendingOtaAck: CompletableDeferred<ByteArray>? = null
    private var scanJob: Job? = null
    private var autoWatchJob: Job? = null
    @Volatile
    private var autoWatchEnabled = false
    private var preferredWatchMac: String? = null
    @Volatile
    private var userCancelledWatch = false

    private var pendingMaster: MasterState? = null
    private var pendingSigCfg: SignalConfigState? = null

    private var ownerKeyBytes: ByteArray = ByteArray(16)
    private var savedPin: String = "000000"
    private var lastAuthNonceHex: String = ""
    private var lastSessionNonce: ByteArray = ByteArray(8)

    init {
        // Strict FIFO command writer so rapid buttons & sliders never collide on Android GATT
        scope.launch {
            for (cmd in cmdQueue) {
                if (_connState.value == ConnectionState.CONNECTED && cmdChar != null) {
                    writeChar(cmdChar, cmd.payload, withResponse = cmd.withResponse)
                }
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val dev = result.device ?: return
            val name = result.scanRecord?.deviceName ?: dev.name ?: "Unnamed"
            val addr = dev.address ?: return
            val hasTvsSvc = result.scanRecord?.serviceUuids?.any { it.uuid == BleUuids.TVS_CLUSTER } == true
            val isExactBike = name.equals("TVSRTR310FIB0737", ignoreCase = true)
            val isTvsBike = isExactBike ||
                hasTvsSvc ||
                name.startsWith("TVS", ignoreCase = true) ||
                name.contains("Apache", ignoreCase = true) ||
                (name.contains("RTR", ignoreCase = true) && !name.contains("TailLED", ignoreCase = true))
            val item = DiscoveredDevice(name, addr, result.rssi, isTvsBike)

            val allList = _allNearbyDevices.value.toMutableList()
            val allIdx = allList.indexOfFirst { it.address == addr }
            if (allIdx >= 0) allList[allIdx] = item else allList.add(item)
            _allNearbyDevices.value = allList.sortedWith(
                compareByDescending<DiscoveredDevice> { it.name.equals("TVSRTR310FIB0737", ignoreCase = true) }
                    .thenByDescending { it.isTvsBike }
                    .thenByDescending { it.rssi }
            )

            val hasCtrlUuid = result.scanRecord?.serviceUuids?.any { it.uuid == BleUuids.SERVICE } == true
            val isTarget = name.contains("TailLED", ignoreCase = true) || hasCtrlUuid
            if (!isTarget) return

            val displayItem = if (!name.contains("TailLED", ignoreCase = true) && hasCtrlUuid) {
                item.copy(name = "RTR310 Controller (Stealth)")
            } else {
                item
            }
            val list = _discoveredDevices.value.toMutableList()
            val idx = list.indexOfFirst { it.address == addr }
            if (idx >= 0) list[idx] = displayItem else list.add(displayItem)
            _discoveredDevices.value = list.sortedByDescending { it.rssi }
        }

        override fun onScanFailed(errorCode: Int) {
            _scanStatusMsg.value = "BLE Scan failed (code $errorCode). Ensure Bluetooth & Location are ON."
            _scanningNearby.value = false
            if (_connState.value == ConnectionState.SCANNING) {
                _connState.value = ConnectionState.DISCONNECTED
            }
        }
    }

    /**
     * Scans nearby BLE devices (including the TVS RTR 310 cluster) without dropping
     * an active ESP32 GATT link or altering connState.
     */
    fun startNearbyDiscovery() {
        val adapter = btAdapter
        if (adapter == null || !adapter.isEnabled) {
            _scanStatusMsg.value = "Bluetooth is turned OFF on this phone."
            return
        }
        stopScan()
        _scanStatusMsg.value = null
        _allNearbyDevices.value = emptyList()
        _scanningNearby.value = true

        val scanner = adapter.bluetoothLeScanner ?: run {
            _scanningNearby.value = false
            return
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        runCatching { scanner.startScan(null, settings, scanCallback) }
            .onFailure {
                _scanningNearby.value = false
                return
            }

        scanJob = scope.launch {
            delay(8000L)
            stopScan()
        }
    }

    fun startScan(autoConnectIfFound: Boolean = false) {
        val adapter = btAdapter
        if (adapter == null || !adapter.isEnabled) {
            _scanStatusMsg.value = "Bluetooth is turned OFF on this phone."
            _connState.value = ConnectionState.DISCONNECTED
            return
        }
        stopScan()
        _scanStatusMsg.value = null
        _discoveredDevices.value = emptyList()
        _allNearbyDevices.value = emptyList()
        _connState.value = ConnectionState.SCANNING

        val scanner = adapter.bluetoothLeScanner ?: run {
            _scanStatusMsg.value = "BLE Scanner unavailable."
            _connState.value = ConnectionState.DISCONNECTED
            return
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        runCatching { scanner.startScan(null, settings, scanCallback) }
            .onFailure { err ->
                _scanStatusMsg.value = "Scan error: ${err.message}"
                _connState.value = ConnectionState.DISCONNECTED
                return
            }

        scanJob = scope.launch {
            val deadline = System.currentTimeMillis() + 8000L
            while (System.currentTimeMillis() < deadline && _connState.value == ConnectionState.SCANNING) {
                if (autoConnectIfFound && _discoveredDevices.value.isNotEmpty()) {
                    val best = _discoveredDevices.value.maxByOrNull { it.rssi }
                    if (best != null) {
                        connect(best.address)
                        return@launch
                    }
                }
                delay(250)
            }
            stopScan()
            if (_connState.value == ConnectionState.SCANNING) {
                _connState.value = ConnectionState.DISCONNECTED
            }
        }
    }

    fun startAutoWatch(preferredMac: String?) {
        preferredWatchMac = preferredMac
        if (userCancelledWatch) return
        autoWatchEnabled = true
        if (autoWatchJob?.isActive == true) return
        autoWatchJob = scope.launch {
            while (isActive && autoWatchEnabled) {
                val adapter = btAdapter
                if (adapter == null || !adapter.isEnabled || _scanningNearby.value || _connState.value != ConnectionState.DISCONNECTED) {
                    delay(2_500L)
                    continue
                }
                val scanner = adapter.bluetoothLeScanner
                if (scanner == null) {
                    delay(4_000L)
                    continue
                }
                _discoveredDevices.value = emptyList()
                val settings = ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
                    .build()
                val started = runCatching {
                    scanner.startScan(null, settings, scanCallback)
                }.isSuccess
                if (started) {
                    val deadline = System.currentTimeMillis() + 4_000L
                    while (isActive && autoWatchEnabled && System.currentTimeMillis() < deadline &&
                        !_scanningNearby.value && _connState.value == ConnectionState.DISCONNECTED
                    ) {
                        val list = _discoveredDevices.value
                        val match = if (!preferredWatchMac.isNullOrBlank()) {
                            list.firstOrNull { it.address.equals(preferredWatchMac, ignoreCase = true) }
                                ?: list.maxByOrNull { it.rssi }
                        } else {
                            list.maxByOrNull { it.rssi }
                        }
                        if (match != null) {
                            runCatching { scanner.stopScan(scanCallback) }
                            connectInternal(match.address)
                            break
                        }
                        delay(250L)
                    }
                    if (!_scanningNearby.value && _connState.value == ConnectionState.DISCONNECTED) {
                        runCatching { scanner.stopScan(scanCallback) }
                    }
                }
                // 16s wait + 4s scan = 20s cycle (~1.5 scans/30s) -> leaves ample Android scan quota for BikeBridge
                delay(16_000L)
            }
        }
    }

    fun stopAutoWatch() {
        autoWatchEnabled = false
        autoWatchJob?.cancel()
        autoWatchJob = null
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        _scanningNearby.value = false
        runCatching { btAdapter?.bluetoothLeScanner?.stopScan(scanCallback) }
    }

    fun connect(address: String) {
        userCancelledWatch = false
        preferredWatchMac = address
        connectInternal(address)
    }

    private fun connectInternal(address: String) {
        stopScan()
        closeGattInternal()
        lastAuthNonceHex = ""
        _authNeedsPin.value = false
        _authErrorMsg.value = null
        val dev = runCatching { btAdapter?.getRemoteDevice(address) }.getOrNull() ?: return
        _connState.value = ConnectionState.CONNECTING
        _connectedDevice.value = DiscoveredDevice(dev.name ?: "RTR310-TailLED", address, -50)
        gatt = dev.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    fun setCredentials(ownerKey: ByteArray, pin: String) {
        ownerKeyBytes = ownerKey.copyOf(16)
        savedPin = pin
    }

    fun submitAccessPin(pin: String) {
        savedPin = pin
        if (lastSessionNonce.size == 8) {
            sendCommand(
                TvsProtocolCodec.buildAuthCommand(1, lastSessionNonce, pin.toByteArray(Charsets.US_ASCII)),
                withResponse = true
            )
        }
    }

    fun disconnect(stopAutoReconnect: Boolean = true) {
        if (stopAutoReconnect) {
            userCancelledWatch = true
            stopAutoWatch()
        }
        stopScan()
        closeGattInternal()
    }

    private fun closeGattInternal() {
        runCatching {
            gatt?.disconnect()
            gatt?.close()
        }
        gatt = null
        cmdChar = null
        otaChar = null
        _connState.value = ConnectionState.DISCONNECTED
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.requestMtu(256)
                g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                val curSt = _status.value
                if (curSt.securityMode != 0 && !curSt.sessionAuthed && _authErrorMsg.value == null) {
                    _authErrorMsg.value = if (curSt.securityMode == 2) {
                        "Locked to another owner phone (hold ESP32 BOOT 4s to reset)"
                    } else {
                        "Controller PIN incorrect or auth timed out"
                    }
                }
                _connState.value = ConnectionState.DISCONNECTED
                cmdChar = null
                otaChar = null
                runCatching { g.close() }
                if (gatt === g) gatt = null
                pendingWrite?.complete(-1)
                pendingDescWrite?.complete(-1)
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            currentMtu = if (status == BluetoothGatt.GATT_SUCCESS) mtu else 23
            g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                closeGattInternal()
                return
            }
            val svc = g.getService(BleUuids.SERVICE) ?: run {
                closeGattInternal()
                return
            }
            cmdChar = svc.getCharacteristic(BleUuids.CHAR_CMD)
            otaChar = svc.getCharacteristic(BleUuids.CHAR_OTA)
            val statusChar = svc.getCharacteristic(BleUuids.CHAR_STATUS)
            val sniffChar = svc.getCharacteristic(BleUuids.CHAR_SNIFF)
            val syncChar = svc.getCharacteristic(BleUuids.CHAR_SYNC)

            scope.launch {
                listOfNotNull(syncChar, statusChar, sniffChar, otaChar).forEach { ch ->
                    enableNotify(g, ch)
                }
                _connState.value = ConnectionState.CONNECTED
                sendCommand(byteArrayOf(0x09), withResponse = true) // CMD_REQUEST_SYNC
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            pendingWrite?.complete(status)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            pendingDescWrite?.complete(status)
        }

        @Suppress("DEPRECATION")
        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                handleNotify(c.uuid, c.value ?: return)
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            handleNotify(c.uuid, value)
        }
    }

    private suspend fun enableNotify(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
        gattOpMutex.withLock {
            g.setCharacteristicNotification(ch, true)
            val cccd = ch.getDescriptor(BleUuids.CCCD) ?: return
            val def = CompletableDeferred<Int>()
            pendingDescWrite = def
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                @Suppress("DEPRECATION")
                cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                g.writeDescriptor(cccd)
            }
            withTimeoutOrNull(1200) { def.await() }
            pendingDescWrite = null
        }
    }

    private fun handleNotify(uuid: UUID, bytes: ByteArray) {
        when (uuid) {
            BleUuids.CHAR_STATUS -> parseStatus(bytes)
            BleUuids.CHAR_SYNC -> parseSyncChunk(bytes)
            BleUuids.CHAR_SNIFF -> parseSniffer(bytes)
            BleUuids.CHAR_OTA -> pendingOtaAck?.complete(bytes)
        }
    }

    private suspend fun writeChar(ch: BluetoothGattCharacteristic?, payload: ByteArray, withResponse: Boolean = true): Boolean {
        val g = gatt ?: return false
        val target = ch ?: return false
        return gattOpMutex.withLock {
            val writeType = if (withResponse) {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            }

            repeat(3) { attempt ->
                val def = CompletableDeferred<Int>()
                pendingWrite = def
                val dispatched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val rc = g.writeCharacteristic(target, payload, writeType)
                    if (rc == BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY) {
                        pendingWrite = null
                        delay(25L * (attempt + 1))
                        return@repeat
                    }
                    rc == BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    target.writeType = writeType
                    @Suppress("DEPRECATION")
                    target.value = payload
                    @Suppress("DEPRECATION")
                    g.writeCharacteristic(target)
                }

                if (!dispatched) {
                    pendingWrite = null
                    delay(20)
                    return@repeat
                }

                val res = withTimeoutOrNull(1200) { def.await() }
                pendingWrite = null
                if (res == BluetoothGatt.GATT_SUCCESS) return@withLock true
                delay(20)
            }
            false
        }
    }

    fun sendCommand(payload: ByteArray, withResponse: Boolean = true) {
        cmdQueue.trySend(QueuedCmd(payload, withResponse))
    }

    // ========================================================================
    // Outbound Binary Encoders (matching AppConfig.h)
    // ========================================================================
    fun sendMasterConfig(m: MasterState, withResponse: Boolean = true) {
        val bb = ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(0x01)
        bb.put(if (m.powerOn) 1 else 0)
        bb.put(m.brightness.toByte())
        bb.put(m.segmentCount.coerceIn(1, 4).toByte())
        bb.putShort(m.maxCurrentMa.toShort())
        bb.put(if (m.flipLH) 1 else 0)
        bb.put(if (m.flipRH) 1 else 0)
        bb.put(m.activePresetId.toByte())
        sendCommand(bb.array(), withResponse)
    }

    fun sendSegmentConfig(index: Int, seg: SegmentState, withResponse: Boolean = true) {
        val bb = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(0x02)
        bb.put(index.toByte())
        putSegment(bb, seg)
        sendCommand(bb.array(), withResponse)
    }

    fun sendEventConfig(ev: EventConfigState, withResponse: Boolean = true) {
        val bb = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(0x03)
        bb.put(ev.brakeStyle.toByte())
        bb.put(ev.brakeBrightness.toByte())
        bb.putInt(ev.brakeColor and 0x00FFFFFF)
        bb.put(ev.turnStyle.toByte())
        bb.put(ev.turnSpeed.toByte())
        bb.put(ev.turnBrightness.toByte())
        bb.putInt(ev.turnColor and 0x00FFFFFF)
        bb.put(if (ev.brakeTurnSplit) 1 else 0)
        bb.put(ev.hazardStyle.toByte())
        bb.put(if (ev.rideSafeEnabled) 1 else 0)
        bb.put(ev.rideSafeMode.toByte())
        bb.put(ev.rideSafeSpeedKph.toByte())
        bb.put(ev.welcomeStyle.toByte())
        bb.putShort(ev.indicatorHoldMs.toShort())
        sendCommand(bb.array(), withResponse)
    }

    fun sendSignalConfig(cfg: SignalConfigState) {
        val bb = ByteBuffer.allocate(11).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(0x04)
        bb.put(cfg.sourceMode.code.toByte())
        bb.put(cfg.canBaud.toByte())
        bb.put(if (cfg.canSilent) 1 else 0)
        bb.put(if (cfg.hasPinnedMac) 1 else 0)
        bb.put(cfg.clusterMac.copyOf(6))
        sendCommand(bb.array(), withResponse = true)
    }

    fun sendSignalRule(rule: SignalRuleState) {
        val bb = ByteBuffer.allocate(11).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(0x05)
        bb.put(rule.slot.toByte())
        bb.put(if (rule.enabled) 1 else 0)
        bb.put(rule.byteIdx.toByte())
        bb.put(rule.mask.toByte())
        bb.put(rule.matchVal.toByte())
        bb.put(if (rule.invert) 1 else 0)
        bb.putInt(rule.frameId.toInt())
        sendCommand(bb.array(), withResponse = true)
    }

    fun sendPresetAction(action: Int, slot: Int, name: String = "") {
        val nameBytes = name.toByteArray(Charsets.UTF_8).take(18).toByteArray()
        val bb = ByteBuffer.allocate(3 + nameBytes.size)
        bb.put(0x06)
        bb.put(action.toByte())
        bb.put(slot.toByte())
        bb.put(nameBytes)
        sendCommand(bb.array(), withResponse = true)
    }

    fun sendTestOverride(mask: Int) {
        sendCommand(byteArrayOf(0x07, mask.toByte()), withResponse = true)
    }

    fun sendSnifferMode(mode: Int) {
        sendCommand(byteArrayOf(0x08, mode.toByte()), withResponse = true)
    }

    fun sendSystemAction(action: Int) {
        sendCommand(byteArrayOf(0x0A, action.toByte()), withResponse = true)
    }

    fun sendBridgeFrame(frame20: ByteArray) {
        if (_connState.value != ConnectionState.CONNECTED || frame20.size < 19) return
        val copyLen = minOf(20, frame20.size)
        val payload = ByteArray(1 + copyLen)
        payload[0] = 0x0B
        System.arraycopy(frame20, 0, payload, 1, copyLen)
        sendCommand(payload, withResponse = false)
    }

    fun sendBikePasskey(pin: Int) {
        val bb = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(0x0C)
        bb.putInt(pin)
        sendCommand(bb.array(), withResponse = true)
    }

    fun sendSecurityConfig(lockMode: Int, stealth: Boolean, pin6: String, ownerKey: ByteArray) {
        sendCommand(TvsProtocolCodec.buildSetSecurityCommand(lockMode, stealth, pin6, ownerKey), withResponse = true)
    }

    fun sendTestMode(enabled: Boolean) {
        sendCommand(byteArrayOf(0x0F, if (enabled) 1 else 0), withResponse = true)
    }

    private fun putSegment(bb: ByteBuffer, seg: SegmentState) {
        bb.put(if (seg.enabled) 1 else 0)
        bb.put(seg.start.coerceIn(0, LEDS_PER_SIDE - 1).toByte())
        bb.put(seg.stop.coerceIn(1, LEDS_PER_SIDE).toByte())
        bb.put(seg.stripTarget.code.toByte())
        bb.put(seg.effectId.toByte())
        bb.put(seg.paletteId.toByte())
        bb.put(seg.speed.toByte())
        bb.put(seg.intensity.toByte())
        bb.put(seg.brightness.toByte())
        bb.put(seg.direction.toByte())
        bb.putInt(seg.color1 and 0x00FFFFFF)
        bb.putInt(seg.color2 and 0x00FFFFFF)
        bb.putInt(seg.color3 and 0x00FFFFFF)
    }

    private fun readSegment(bb: ByteBuffer): SegmentState {
        val enabled = bb.get().toInt() != 0
        val start = bb.get().toInt() and 0xFF
        val stop = bb.get().toInt() and 0xFF
        val target = StripTarget.fromCode(bb.get().toInt() and 0xFF)
        val effect = bb.get().toInt() and 0xFF
        val pal = bb.get().toInt() and 0xFF
        val spd = bb.get().toInt() and 0xFF
        val intensity = bb.get().toInt() and 0xFF
        val br = bb.get().toInt() and 0xFF
        val dir = bb.get().toInt() and 0xFF
        val c1 = bb.int or 0xFF000000.toInt()
        val c2 = bb.int or 0xFF000000.toInt()
        val c3 = bb.int or 0xFF000000.toInt()
        return SegmentState(enabled, start, stop, target, effect, pal, spd, intensity, br, dir, c1, c2, c3)
    }

    private fun readRule(slot: Int, bb: ByteBuffer): SignalRuleState {
        val en = bb.get().toInt() != 0
        val bIdx = bb.get().toInt() and 0xFF
        val mask = bb.get().toInt() and 0xFF
        val mVal = bb.get().toInt() and 0xFF
        val inv = bb.get().toInt() != 0
        val fId = bb.int.toLong() and 0xFFFFFFFFL
        return SignalRuleState(slot, en, bIdx, mask, mVal, inv, fId)
    }

    private fun parseStatus(bytes: ByteArray) {
        if (bytes.size < 22) return
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val maj = bb.get().toInt() and 0xFF
        val min = bb.get().toInt() and 0xFF
        val pat = bb.get().toInt() and 0xFF
        val src = SignalSourceMode.fromCode(bb.get().toInt() and 0xFF)
        val clConn = bb.get().toInt() != 0
        val canAct = bb.get().toInt() != 0
        val flags = bb.get().toInt() and 0xFF
        val pwr = bb.get().toInt() != 0
        val br = bb.get().toInt() and 0xFF
        val preset = bb.get().toInt() and 0xFF
        val spd = bb.get().toInt() and 0xFF
        val rpm = bb.short.toInt() and 0xFFFF
        val thr = bb.get().toInt() and 0xFF
        val batt = (bb.get().toInt() and 0xFF) / 10f
        val canFps = bb.short.toInt() and 0xFFFF
        val bleFps = bb.short.toInt() and 0xFFFF
        val heap = bb.short.toInt() and 0xFFFF
        val sniff = bb.get().toInt() and 0xFF
        val diagStage = if (bytes.size >= 23) (bb.get().toInt() and 0xFF) else if (clConn) 6 else 0
        val needPin = if (bytes.size >= 24) (bb.get().toInt() != 0) else false
        val secMode = if (bytes.size >= 25) (bb.get().toInt() and 0xFF) else 0
        val stealth = if (bytes.size >= 26) (bb.get().toInt() != 0) else false
        val authed = if (bytes.size >= 27) (bb.get().toInt() != 0) else true
        val nonce = if (bytes.size >= 35) ByteArray(8).also { bb.get(it) } else ByteArray(8)
        val tMode = if (bytes.size >= 36) (bb.get().toInt() != 0) else false

        if (authed) {
            _authNeedsPin.value = false
            _authErrorMsg.value = null
        } else if (secMode != 0 && bytes.size >= 35) {
            lastSessionNonce = nonce
            val nonceHex = nonce.joinToString("") { "%02X".format(it.toInt() and 0xFF) }
            if (nonceHex != lastAuthNonceHex) {
                lastAuthNonceHex = nonceHex
                when (secMode) {
                    2 -> sendCommand(TvsProtocolCodec.buildAuthCommand(2, nonce, ownerKeyBytes), withResponse = true)
                    1 -> {
                        if (savedPin.length == 6 && savedPin != "000000") {
                            sendCommand(
                                TvsProtocolCodec.buildAuthCommand(1, nonce, savedPin.toByteArray(Charsets.US_ASCII)),
                                withResponse = true
                            )
                        } else {
                            _authNeedsPin.value = true
                        }
                    }
                }
            } else if (secMode == 1) {
                _authNeedsPin.value = true
            }
        }

        _status.value = TelemetryStatus(
            fwVersion = "v$maj.$min.$pat",
            activeSource = src,
            clusterConnected = clConn,
            canActive = canAct,
            frontBrake = (flags and 0x01) != 0,
            rearBrake = (flags and 0x02) != 0,
            leftInd = (flags and 0x04) != 0,
            rightInd = (flags and 0x08) != 0,
            hazard = (flags and 0x10) != 0,
            sideStand = (flags and 0x20) != 0,
            killSwitch = (flags and 0x40) != 0,
            rideSafeLocked = (flags and 0x80) != 0,
            powerOn = pwr,
            brightness = br,
            activePresetId = preset,
            speedKph = spd,
            rpm = rpm,
            throttlePct = thr,
            batteryVolts = batt,
            canFps = canFps,
            bleFps = bleFps,
            freeHeapKb = heap,
            snifferMode = sniff,
            clusterDiagStage = diagStage,
            bikePasskeyNeeded = needPin,
            securityMode = secMode,
            stealthEnabled = stealth,
            sessionAuthed = authed,
            testMode = tMode
        )
    }

    private fun parseSyncChunk(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        when (bb.get().toInt() and 0xFF) {
            0x10 -> if (bytes.size >= 53) {
                val pwr = bb.get().toInt() != 0
                val br = bb.get().toInt() and 0xFF
                val preset = bb.get().toInt() and 0xFF
                val segCount = bb.get().toInt() and 0xFF
                val maxMa = bb.short.toInt() and 0xFFFF
                val fL = bb.get().toInt() != 0
                val fR = bb.get().toInt() != 0
                val s0 = readSegment(bb)
                val s1 = readSegment(bb)
                pendingMaster = MasterState(pwr, br, preset, segCount, maxMa, fL, fR, listOf(s0, s1, SegmentState(), SegmentState()))
            }
            0x11 -> if (bytes.size >= 45) {
                val s2 = readSegment(bb)
                val s3 = readSegment(bb)
                pendingMaster?.let { m ->
                    val updated = m.copy(segments = listOf(m.segments[0], m.segments[1], s2, s3))
                    _syncedMaster.tryEmit(updated)
                }
            }
            0x12 -> if (bytes.size >= 22) {
                val bStyle = bb.get().toInt() and 0xFF
                val bBr = bb.get().toInt() and 0xFF
                val bCol = bb.int or 0xFF000000.toInt()
                val tStyle = bb.get().toInt() and 0xFF
                val tSpd = bb.get().toInt() and 0xFF
                val tBr = bb.get().toInt() and 0xFF
                val tCol = bb.int or 0xFF000000.toInt()
                val split = bb.get().toInt() != 0
                val hStyle = bb.get().toInt() and 0xFF
                val rsEn = bb.get().toInt() != 0
                val rsMode = bb.get().toInt() and 0xFF
                val rsSpd = bb.get().toInt() and 0xFF
                val wel = bb.get().toInt() and 0xFF
                val hold = bb.short.toInt() and 0xFFFF
                _syncedEvents.tryEmit(
                    EventConfigState(bStyle, bBr, bCol, tStyle, tSpd, tBr, tCol, split, hStyle, rsEn, rsMode, rsSpd, wel, hold)
                )
            }
            0x13 -> if (bytes.size >= 83) {
                val src = SignalSourceMode.fromCode(bb.get().toInt() and 0xFF)
                val baud = bb.get().toInt() and 0xFF
                val silent = bb.get().toInt() != 0
                val pinMac = bb.get().toInt() != 0
                val mac = ByteArray(6).also { bb.get(it) }
                val rules = MutableList(8) { idx -> readRule(idx, bb) }
                pendingSigCfg = SignalConfigState(src, baud, silent, pinMac, mac, rules)
            }
            0x14 -> if (bytes.size >= 66) {
                val tail = List(7) { idx -> readRule(8 + idx, bb) }
                val pMask = bb.short.toInt() and 0xFFFF
                _syncedPresetMask.value = pMask
                pendingSigCfg?.let { base ->
                    _syncedSignals.tryEmit(base.copy(rules = base.rules + tail))
                }
            }
        }
    }

    private fun parseSniffer(bytes: ByteArray) {
        if (bytes.size < 6) return
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val bus = bb.get().toInt() and 0xFF
        val id = bb.int.toLong() and 0xFFFFFFFFL
        val dlc = (bb.get().toInt() and 0xFF).coerceAtMost(20)
        val payload = ByteArray(dlc)
        val avail = (bytes.size - 6).coerceAtMost(dlc)
        bb.get(payload, 0, avail)
        _snifferFrames.tryEmit(SnifferFrame(bus, id, dlc, payload))
    }

    fun startBleOta(firmwareBytes: ByteArray) {
        scope.launch {
            if (_connState.value != ConnectionState.CONNECTED || otaChar == null) {
                _otaProgress.value = OtaProgressState(false, 0, "ESP32 not connected", true)
                return@launch
            }

            val crc = CRC32().apply { update(firmwareBytes) }.value
            val total = firmwareBytes.size
            _otaProgress.value = OtaProgressState(true, 0, "Starting BLE OTA ($total bytes)...")

            val beginAck = CompletableDeferred<ByteArray>()
            pendingOtaAck = beginAck
            val beginPkt = ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN)
                .put(0x01)
                .putInt(total)
                .putInt(crc.toInt())
                .array()
            if (!writeChar(otaChar, beginPkt, withResponse = true)) {
                _otaProgress.value = OtaProgressState(false, 0, "OTA begin write failed", true)
                return@launch
            }
            val ack1 = withTimeoutOrNull(4000) { beginAck.await() }
            if (ack1 == null || ack1.size < 2 || ack1[1].toInt() != 0) {
                _otaProgress.value = OtaProgressState(false, 0, "ESP32 rejected OTA begin", true)
                return@launch
            }

            val chunkPayloadSize = (currentMtu - 6).coerceIn(20, 200)
            var offset = 0
            while (offset < total) {
                val end = (offset + chunkPayloadSize).coerceAtMost(total)
                val slice = firmwareBytes.copyOfRange(offset, end)
                val pkt = ByteArray(1 + slice.size)
                pkt[0] = 0x02
                System.arraycopy(slice, 0, pkt, 1, slice.size)

                val ackStep = ((offset / chunkPayloadSize) % 16) == 0 || end == total
                if (!writeChar(otaChar, pkt, withResponse = ackStep)) {
                    _otaProgress.value = OtaProgressState(false, (offset * 100) / total, "BLE chunk write failed", true)
                    return@launch
                }
                offset = end
                val pct = ((offset.toLong() * 100L) / total).toInt()
                _otaProgress.value = OtaProgressState(true, pct, "Flashing firmware... $pct%")
                if (!ackStep) delay(6)
            }

            _otaProgress.value = OtaProgressState(true, 100, "Verifying CRC32 & rebooting...")
            val endAck = CompletableDeferred<ByteArray>()
            pendingOtaAck = endAck
            writeChar(otaChar, byteArrayOf(0x03), withResponse = true)
            val ack3 = withTimeoutOrNull(6000) { endAck.await() }
            pendingOtaAck = null

            if (ack3 != null && ack3.size >= 2 && ack3[1].toInt() == 0) {
                _otaProgress.value = OtaProgressState(false, 100, "OTA Complete! ESP32 rebooting...", false)
            } else {
                _otaProgress.value = OtaProgressState(false, 100, "CRC verification failed on ESP32", true)
            }
        }
    }
}
