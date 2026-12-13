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
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.ParcelUuid
import android.os.SystemClock
import com.rtr310.taillights.model.SnifferFrame
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
import java.util.UUID

enum class BikeBridgeState {
    OFF,
    SCANNING,
    CONNECTING,
    HANDSHAKING,
    STREAMING,
    ERROR
}

/**
 * Connects Android directly to TVSRTR310FIB0737 so the TFT cluster displays
 * Bluetooth, phone battery, network, and clock while forwarding live 20-byte frames to ESP32.
 */
@SuppressLint("MissingPermission")
class BikeBridgeBleClient(private val context: Context) {

    companion object {
        val TVS_SERVICE: UUID = UUID.fromString("5456534d-5647-5341-5342-454e544f5251")
        val TVS_WRITE: UUID = UUID.fromString("00005352-0000-1000-8000-00805f9b34fb")
        val TVS_NOTIFY: UUID = UUID.fromString("00005354-0000-1000-8000-00805f9b34fb")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val btAdapter: BluetoothAdapter? get() = btManager.adapter

    private val _bridgeState = MutableStateFlow(BikeBridgeState.OFF)
    val bridgeState: StateFlow<BikeBridgeState> = _bridgeState.asStateFlow()

    private val _statusDetail = MutableStateFlow("Bridge off")
    val statusDetail: StateFlow<String> = _statusDetail.asStateFlow()

    private val _rxCount = MutableStateFlow(0L)
    val rxCount: StateFlow<Long> = _rxCount.asStateFlow()

    private val _bikeFrames = MutableSharedFlow<SnifferFrame>(extraBufferCapacity = 128)
    val bikeFrames: SharedFlow<SnifferFrame> = _bikeFrames.asSharedFlow()

    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var watchJob: Job? = null
    private var keepaliveJob: Job? = null
    private var silenceWatchJob: Job? = null
    private val gattMutex = Mutex()
    private var pendingWrite: CompletableDeferred<Int>? = null
    private var pendingDesc: CompletableDeferred<Int>? = null
    private var onFrameCallback: ((ByteArray) -> Unit)? = null
    private var lastPinnedMacHex: String? = null
    @Volatile
    private var desiredEnabled = false
    @Volatile
    private var isCoListenCandidate = false
    @Volatile
    private var lastRxElapsedMs = 0L
    private var rxSeenForConn = false
    private var passiveCoListen = false
    private var activeScanCb: ScanCallback? = null
    private var bondReceiver: BroadcastReceiver? = null

    private fun isBikeDevice(dev: BluetoothDevice, cleanPin: String?): Boolean {
        val nm = runCatching { dev.name }.getOrNull().orEmpty()
        if (nm.contains("TailLED", ignoreCase = true)) return false
        return (cleanPin != null && dev.address.equals(cleanPin, ignoreCase = true)) ||
            nm.equals("TVSRTR310FIB0737", ignoreCase = true) ||
            nm.startsWith("TVS", ignoreCase = true) ||
            nm.contains("RTR", ignoreCase = true)
    }

    fun startBridge(pinnedMacHex: String?, onBikeFrame: (ByteArray) -> Unit) {
        onFrameCallback = onBikeFrame
        lastPinnedMacHex = pinnedMacHex
        desiredEnabled = true

        // Avoid tearing down an already live connection if startBridge is called idempotently
        val st = _bridgeState.value
        if (gatt != null && (st == BikeBridgeState.CONNECTING || st == BikeBridgeState.HANDSHAKING || st == BikeBridgeState.STREAMING)) {
            return
        }

        launchWatchLoop(initialDelayMs = 0L)
    }

    private fun launchWatchLoop(initialDelayMs: Long = 0L) {
        watchJob?.cancel()
        watchJob = scope.launch {
            if (initialDelayMs > 0L) delay(initialDelayMs)
            while (isActive && desiredEnabled) {
                val adapter = btAdapter
                if (adapter == null || !adapter.isEnabled) {
                    _bridgeState.value = BikeBridgeState.SCANNING
                    _statusDetail.value = "Bluetooth OFF — auto-watch waiting..."
                    delay(3_000L)
                    continue
                }

                // If currently connected or connecting cleanly, wait without scanning
                val cur = _bridgeState.value
                if (gatt != null && (cur == BikeBridgeState.CONNECTING || cur == BikeBridgeState.HANDSHAKING || cur == BikeBridgeState.STREAMING)) {
                    delay(2_000L)
                    continue
                }

                val cleanPin = lastPinnedMacHex?.takeIf { it != "00:00:00:00:00:00" }
                rxSeenForConn = false
                passiveCoListen = false
                isCoListenCandidate = false
                lastRxElapsedMs = 0L

                // 1. Check already-active GATT connections on this phone (zero scan cost, catches active host links)
                val alreadyConnectedMatch = runCatching {
                    btManager.getConnectedDevices(BluetoothProfile.GATT).firstOrNull { isBikeDevice(it, cleanPin) }
                }.getOrNull()

                if (alreadyConnectedMatch != null) {
                    isCoListenCandidate = true
                    _rxCount.value = 0L
                    _bridgeState.value = BikeBridgeState.CONNECTING
                    _statusDetail.value = "Co-listening on active ${alreadyConnectedMatch.name ?: alreadyConnectedMatch.address}..."
                    connectToBikeDevice(alreadyConnectedMatch)
                    // Wait while GATT attempt proceeds (disconnect/failure restarts cycle)
                    delay(2_500L)
                    continue
                }

                // 2. Run a short 5s BLE scan while polling GATT every 1.5s for active phone links (~2.5 scans/30s max)
                val scanner = adapter.bluetoothLeScanner
                if (scanner == null) {
                    _bridgeState.value = BikeBridgeState.SCANNING
                    _statusDetail.value = "BLE scanner unavailable — retrying..."
                    delay(5_000L)
                    continue
                }

                _bridgeState.value = BikeBridgeState.SCANNING
                _statusDetail.value = "Auto-watch ON — waiting for TVSRTR310FIB0737..."
                val bondedBikeAddrs = runCatching {
                    adapter.bondedDevices?.filter { isBikeDevice(it, cleanPin) }?.map { it.address.uppercase() }.orEmpty().toSet()
                }.getOrDefault(emptySet())
                val scannedDevRef = java.util.concurrent.atomic.AtomicReference<BluetoothDevice?>(null)
                val scanFailedFlag = java.util.concurrent.atomic.AtomicBoolean(false)
                val cb = object : ScanCallback() {
                    override fun onScanResult(callbackType: Int, result: ScanResult) {
                        val dev = result.device ?: return
                        val nm = result.scanRecord?.deviceName ?: runCatching { dev.name }.getOrNull() ?: ""
                        if (nm.contains("TailLED", ignoreCase = true)) return

                        val uuids = result.scanRecord?.serviceUuids.orEmpty()
                        val matches = (cleanPin != null && dev.address.equals(cleanPin, ignoreCase = true)) ||
                            bondedBikeAddrs.contains(dev.address.uppercase()) ||
                            nm.equals("TVSRTR310FIB0737", ignoreCase = true) ||
                            uuids.contains(ParcelUuid(TVS_SERVICE)) ||
                            nm.startsWith("TVS", ignoreCase = true) ||
                            nm.contains("RTR", ignoreCase = true)

                        if (matches) {
                            scannedDevRef.compareAndSet(null, dev)
                        }
                    }

                    override fun onScanFailed(errorCode: Int) {
                        scanFailedFlag.set(true)
                    }
                }
                stopScanOnly()
                activeScanCb = cb
                runCatching {
                    scanner.startScan(
                        null,
                        ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
                        cb
                    )
                }.onFailure {
                    activeScanCb = null
                }

                // Poll active GATT connections while scanning in case bike silently stops advertising upon linking
                var attachedDev: BluetoothDevice? = null
                var elapsedMs = 0L
                while (isActive && desiredEnabled && elapsedMs < 5_000L && attachedDev == null && !scanFailedFlag.get()) {
                    val activeGatt = runCatching {
                        btManager.getConnectedDevices(BluetoothProfile.GATT).firstOrNull { isBikeDevice(it, cleanPin) }
                    }.getOrNull()
                    if (activeGatt != null) {
                        isCoListenCandidate = true
                        attachedDev = activeGatt
                        break
                    }
                    val found = scannedDevRef.get()
                    if (found != null) {
                        attachedDev = found
                        break
                    }
                    delay(500L)
                    elapsedMs += 500L
                }
                stopScanOnly()

                if (!desiredEnabled) break

                if (attachedDev != null) {
                    _rxCount.value = 0L
                    _bridgeState.value = BikeBridgeState.CONNECTING
                    val label = runCatching { attachedDev.name }.getOrNull()?.ifBlank { attachedDev.address } ?: attachedDev.address
                    _statusDetail.value = if (isCoListenCandidate) "Co-listening on active $label..." else "Connecting $label..."
                    connectToBikeDevice(attachedDev)
                    delay(2_500L)
                    continue
                }

                // Poll active GATT connections every 1.5s during cooldown (~3 scans / 30s max)
                for (i in 0 until 5) {
                    if (!isActive || !desiredEnabled) break
                    val activeGatt = runCatching {
                        btManager.getConnectedDevices(BluetoothProfile.GATT).firstOrNull { isBikeDevice(it, cleanPin) }
                    }.getOrNull()
                    if (activeGatt != null) {
                        isCoListenCandidate = true
                        _rxCount.value = 0L
                        _bridgeState.value = BikeBridgeState.CONNECTING
                        _statusDetail.value = "Co-listening on active ${activeGatt.name ?: activeGatt.address}..."
                        connectToBikeDevice(activeGatt)
                        break
                    }
                    delay(1_500L)
                }
            }
        }
    }

    fun stopBridge() {
        desiredEnabled = false
        watchJob?.cancel()
        watchJob = null
        stopScanOnly()
        keepaliveJob?.cancel()
        keepaliveJob = null
        silenceWatchJob?.cancel()
        silenceWatchJob = null
        onFrameCallback = null
        closeGattInternal()
        _bridgeState.value = BikeBridgeState.OFF
        _statusDetail.value = "Bridge off"
    }

    /**
     * Releases any GATT client held by this app and checks if another phone app still holds TVSRTR310.
     * Returns true if another app on the phone still has a GATT connection open to a TVS device.
     */
    suspend fun releaseForEspHandover(): Boolean {
        desiredEnabled = false
        watchJob?.cancel()
        watchJob = null
        stopScanOnly()
        keepaliveJob?.cancel()
        keepaliveJob = null
        silenceWatchJob?.cancel()
        silenceWatchJob = null
        onFrameCallback = null
        val hadGatt = gatt != null
        closeGattInternal()
        _bridgeState.value = BikeBridgeState.OFF
        if (hadGatt) {
            delay(500)
        }
        val stillConnectedTvs = runCatching {
            btManager.getConnectedDevices(BluetoothProfile.GATT).any { dev ->
                val nm = runCatching { dev.name }.getOrNull().orEmpty()
                !nm.contains("TailLED", ignoreCase = true) &&
                    (nm.startsWith("TVS", ignoreCase = true) || nm.contains("RTR", ignoreCase = true))
            }
        }.getOrDefault(false)
        _statusDetail.value = if (stillConnectedTvs) {
            "Close TVS Connect app on phone so bike advertises to ESP32"
        } else {
            "Phone link released — ESP32 scanning now"
        }
        return stillConnectedTvs
    }

    private fun stopScanOnly() {
        activeScanCb?.let { cb ->
            runCatching { btAdapter?.bluetoothLeScanner?.stopScan(cb) }
        }
        activeScanCb = null
    }

    private fun unregisterBondReceiver() {
        bondReceiver?.let { r -> runCatching { context.unregisterReceiver(r) } }
        bondReceiver = null
    }

    private fun closeGattInternal() {
        unregisterBondReceiver()
        pendingWrite?.complete(-1)
        pendingDesc?.complete(-1)
        writeChar = null
        val g = gatt
        gatt = null
        if (g != null) {
            runCatching { g.disconnect() }
            runCatching { g.close() }
        }
    }

    private fun connectToBikeDevice(device: BluetoothDevice) {
        gatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } else {
            @Suppress("DEPRECATION")
            device.connectGatt(context, false, gattCallback)
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                _bridgeState.value = BikeBridgeState.HANDSHAKING
                _statusDetail.value = "Discovering TVS GATT services..."
                g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                // Call discoverServices() immediately — 20-byte 0x5A frames do not need >23 MTU, avoiding Samsung co-listen MTU hangs
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                keepaliveJob?.cancel()
                silenceWatchJob?.cancel()
                writeChar = null
                runCatching { g.close() }
                if (gatt === g) gatt = null
                if (desiredEnabled) {
                    _bridgeState.value = BikeBridgeState.SCANNING
                    _statusDetail.value = "Waiting for TVSRTR310FIB0737 (code $status)..."
                    if (watchJob?.isActive != true) {
                        launchWatchLoop(initialDelayMs = 2_000L)
                    }
                } else if (_bridgeState.value != BikeBridgeState.OFF) {
                    _bridgeState.value = BikeBridgeState.ERROR
                    _statusDetail.value = "Bike cluster disconnected (status $status)"
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                if (desiredEnabled) {
                    closeGattInternal()
                    _bridgeState.value = BikeBridgeState.SCANNING
                    _statusDetail.value = "Service discovery ($status) — retrying..."
                    if (watchJob?.isActive != true) launchWatchLoop(initialDelayMs = 2_500L)
                } else {
                    _bridgeState.value = BikeBridgeState.ERROR
                    _statusDetail.value = "Service discovery failed ($status)"
                }
                return
            }
            val svc = g.getService(TVS_SERVICE) ?: g.services.firstOrNull { s ->
                s.getCharacteristic(TVS_WRITE) != null && s.getCharacteristic(TVS_NOTIFY) != null
            }
            val wChar = svc?.getCharacteristic(TVS_WRITE)
            val nChar = svc?.getCharacteristic(TVS_NOTIFY)
            if (svc == null || wChar == null || nChar == null) {
                if (desiredEnabled) {
                    closeGattInternal()
                    _bridgeState.value = BikeBridgeState.SCANNING
                    _statusDetail.value = "Waiting for TVS GATT services..."
                    if (watchJob?.isActive != true) launchWatchLoop(initialDelayMs = 3_000L)
                } else {
                    _bridgeState.value = BikeBridgeState.ERROR
                    _statusDetail.value = "TVS characteristics 5352/5354 not found"
                }
                return
            }

            writeChar = wChar
            scope.launch {
                val subOk = enableNotifyOrIndicate(g, nChar)
                if (!subOk && g.device.bondState == BluetoothDevice.BOND_NONE) {
                    _bridgeState.value = BikeBridgeState.HANDSHAKING
                    _statusDetail.value = "Pairing TVSRTR310 — enter TFT's 6-digit PIN on phone..."
                    val bonded = bondDeviceAndAwait(g.device)
                    if (!bonded) {
                        if (desiredEnabled) {
                            closeGattInternal()
                            _bridgeState.value = BikeBridgeState.SCANNING
                            _statusDetail.value = "Pairing timed out — waiting to retry..."
                            if (watchJob?.isActive != true) launchWatchLoop(initialDelayMs = 4_000L)
                        } else {
                            _bridgeState.value = BikeBridgeState.ERROR
                            _statusDetail.value = "Bike PIN pairing failed/timed out — retry Phone Bridge"
                        }
                        return@launch
                    }
                    val subAfterBond = enableNotifyOrIndicate(g, nChar)
                    if (!subAfterBond && !isCoListenCandidate) {
                        if (desiredEnabled) {
                            closeGattInternal()
                            _bridgeState.value = BikeBridgeState.SCANNING
                            _statusDetail.value = "Cluster notify busy — retrying..."
                            if (watchJob?.isActive != true) launchWatchLoop(initialDelayMs = 3_000L)
                        } else {
                            _bridgeState.value = BikeBridgeState.ERROR
                            _statusDetail.value = "Cluster notify subscribe rejected after bond"
                        }
                        return@launch
                    }
                } else if (!subOk && !isCoListenCandidate) {
                    if (desiredEnabled) {
                        closeGattInternal()
                        _bridgeState.value = BikeBridgeState.SCANNING
                        _statusDetail.value = "Cluster notify busy — retrying..."
                        if (watchJob?.isActive != true) launchWatchLoop(initialDelayMs = 3_500L)
                    } else {
                        _bridgeState.value = BikeBridgeState.ERROR
                        _statusDetail.value = "Cluster notify subscribe rejected (try unpairing bike in Android BT)"
                    }
                    return@launch
                }
                _bridgeState.value = BikeBridgeState.HANDSHAKING
                _statusDetail.value = "Listening on cluster notify (checking active host)..."
                // Wait briefly to see if another app on this phone is already keeping the cluster alive
                delay(1200)
                if (rxSeenForConn) {
                    passiveCoListen = true
                    _bridgeState.value = BikeBridgeState.STREAMING
                    _statusDetail.value = "Co-listening live bike stream -> ESP32"
                    startSilenceWatchdog()
                } else if (isCoListenCandidate && !subOk) {
                    // Other app didn't flush frames to this local handle yet; retry cleanly
                    closeGattInternal()
                    if (desiredEnabled) {
                        _bridgeState.value = BikeBridgeState.SCANNING
                        _statusDetail.value = "Re-syncing co-listen stream..."
                        if (watchJob?.isActive != true) launchWatchLoop(initialDelayMs = 2_000L)
                    } else {
                        _bridgeState.value = BikeBridgeState.ERROR
                        _statusDetail.value = "No co-listen frames received"
                    }
                } else {
                    _statusDetail.value = "Sending 5B 4A keepalive -> waiting 0x5A stream..."
                    startKeepaliveLoop()
                    startSilenceWatchdog()
                }
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            pendingWrite?.complete(status)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            pendingDesc?.complete(status)
        }

        @Suppress("DEPRECATION")
        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                handleBikeNotify(c.value ?: return)
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            handleBikeNotify(value)
        }
    }

    private fun handleBikeNotify(bytes: ByteArray) {
        if (bytes.size < 19) return
        rxSeenForConn = true
        lastRxElapsedMs = SystemClock.elapsedRealtime()
        _rxCount.value = _rxCount.value + 1L
        if (!passiveCoListen && _bridgeState.value != BikeBridgeState.STREAMING) {
            _bridgeState.value = BikeBridgeState.STREAMING
            _statusDetail.value = "TFT linked -> forwarding live data to ESP32"
        }

        val plain = TvsProtocolCodec.decodeToPlain20(bytes)
        if ((plain[0].toInt() and 0xFF) == 0x5A) {
            val dataId = (plain[1].toInt() and 0xFF).toLong()
            _bikeFrames.tryEmit(SnifferFrame(busType = 1, frameId = dataId, dlc = 20, data = plain))
        }
        // Per RTR 310 BLE map: no challenge auth exists and 9A F1 must not be sent.
        onFrameCallback?.invoke(bytes)
    }

    private fun startSilenceWatchdog() {
        silenceWatchJob?.cancel()
        silenceWatchJob = scope.launch {
            while (isActive && gatt != null) {
                delay(1_500L)
                // Ignition OFF stops 0x5A notifications (~7 fps) before dropping GATT; detect >4.5s silent link
                if (rxSeenForConn && lastRxElapsedMs > 0L && (SystemClock.elapsedRealtime() - lastRxElapsedMs) > 4_500L) {
                    keepaliveJob?.cancel()
                    closeGattInternal()
                    if (desiredEnabled) {
                        _bridgeState.value = BikeBridgeState.SCANNING
                        _statusDetail.value = "Bike stream silent (ignition off?) — standing by..."
                        if (watchJob?.isActive != true) launchWatchLoop(initialDelayMs = 2_500L)
                    } else {
                        _bridgeState.value = BikeBridgeState.OFF
                        _statusDetail.value = "Bridge off"
                    }
                    break
                }
            }
        }
    }

    private fun startKeepaliveLoop() {
        keepaliveJob?.cancel()
        keepaliveJob = scope.launch {
            var tick = 0
            while (isActive && gatt != null && writeChar != null) {
                // Always send 5B 4A (XOR 0xEA + checksum) first so telemetry starts within ~50 ms
                val ka = TvsProtocolCodec.buildKeepaliveFrame(
                    batteryPct = getPhoneBatteryPct(),
                    signalBars = 4,
                    networkType = 4,
                    xorObfuscated = true,
                    withChecksum = true
                )
                writeBikeFrame(ka)
                if (tick == 0) {
                    delay(80)
                    writeBikeFrame(
                        TvsProtocolCodec.buildGreetingFrame("RTR310", xorObfuscated = true, withChecksum = true)
                    )
                }
                tick++
                delay(2000)
                // If no telemetry arrived after 2 keepalive cycles (~4s), ignition is off or link stale — return to watch
                if (!rxSeenForConn && tick >= 2) {
                    closeGattInternal()
                    if (desiredEnabled) {
                        _bridgeState.value = BikeBridgeState.SCANNING
                        _statusDetail.value = "Ignition off / no 0x5A reply — auto-waiting..."
                        if (watchJob?.isActive != true) launchWatchLoop(initialDelayMs = 4_000L)
                    } else {
                        _bridgeState.value = BikeBridgeState.ERROR
                        _statusDetail.value = "No 0x5A telemetry from TVSRTR310FIB0737"
                    }
                    break
                }
            }
        }
    }

    private suspend fun bondDeviceAndAwait(device: BluetoothDevice): Boolean {
        unregisterBondReceiver()
        val deferred = CompletableDeferred<Boolean>()
        val rx = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != BluetoothDevice.ACTION_BOND_STATE_CHANGED) return
                val dev = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                } ?: return
                if (!dev.address.equals(device.address, ignoreCase = true)) return
                val state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)
                if (state == BluetoothDevice.BOND_BONDED) {
                    deferred.complete(true)
                } else if (state == BluetoothDevice.BOND_NONE) {
                    deferred.complete(false)
                }
            }
        }
        bondReceiver = rx
        val filter = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(rx, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(rx, filter)
        }
        if (!device.createBond()) {
            unregisterBondReceiver()
            return false
        }
        val ok = withTimeoutOrNull(45_000) { deferred.await() } ?: false
        unregisterBondReceiver()
        return ok
    }

    private suspend fun enableNotifyOrIndicate(g: BluetoothGatt, ch: BluetoothGattCharacteristic): Boolean {
        return gattMutex.withLock {
            g.setCharacteristicNotification(ch, true)
            val cccd = ch.getDescriptor(CCCD) ?: return@withLock true
            val value = if ((ch.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) {
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            } else {
                BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            }
            val def = CompletableDeferred<Int>()
            pendingDesc = def
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(cccd, value)
            } else {
                @Suppress("DEPRECATION")
                cccd.value = value
                @Suppress("DEPRECATION")
                g.writeDescriptor(cccd)
            }
            val res = withTimeoutOrNull(1800) { def.await() }
            pendingDesc = null
            res == BluetoothGatt.GATT_SUCCESS
        }
    }

    private suspend fun writeBikeFrame(payload: ByteArray): Boolean {
        val g = gatt ?: return false
        val ch = writeChar ?: return false
        return gattMutex.withLock {
            val writeType = if ((ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            }
            val def = CompletableDeferred<Int>()
            pendingWrite = def
            val sent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(ch, payload, writeType) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                ch.writeType = writeType
                @Suppress("DEPRECATION")
                ch.value = payload
                @Suppress("DEPRECATION")
                g.writeCharacteristic(ch)
            }
            if (!sent) {
                pendingWrite = null
                return@withLock false
            }
            val res = withTimeoutOrNull(1200) { def.await() }
            pendingWrite = null
            res == BluetoothGatt.GATT_SUCCESS
        }
    }

    private fun getPhoneBatteryPct(): Int {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        return if (pct in 0..100) pct else 85
    }
}
