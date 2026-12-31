package dev.homelab.pelodash.hr

import android.Manifest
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
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelUuid
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import dev.homelab.pelodash.core.HeartRateSource
import dev.homelab.pelodash.core.HrDevice
import dev.homelab.pelodash.core.HrStatus
import dev.homelab.pelodash.core.LinkState
import dev.homelab.pelodash.core.Settings
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Client for the Bluetooth LE Heart Rate service, as offered by chest straps and by the Pixel Watch's
 * "Share heart rate".
 *
 * Every private member is confined to the [handler] thread. GATT allows one outstanding operation;
 * the [Phase] sequence connect, discover, subscribe issues each only after the previous one completes.
 */
@SuppressLint("MissingPermission") // blocker() and scanBlocker() check; guarded() covers revocation.
class BleHeartRateSource(
    context: Context,
    private val settings: Settings,
    private val scope: CoroutineScope,
) : HeartRateSource {

    /** Idle with a [target] means that something must change (Bluetooth, permission, rider) first. */
    private enum class Phase { Idle, Searching, Connecting, Discovering, Subscribing, Bonding, Streaming, Waiting }

    private data class Target(val address: String, val name: String)

    private val context = context.applicationContext
    private val handler = Handler(HandlerThread("hr-ble").apply { start() }.looper)
    private val dispatcher = handler.asCoroutineDispatcher()
    private val adapter: BluetoothAdapter? by lazy {
        this.context.getSystemService(BluetoothManager::class.java)?.adapter
            ?.takeIf { this.context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) }
    }

    private val _status = MutableStateFlow(HrStatus())
    private val _bpm = MutableStateFlow<Int?>(null)
    private val _scanning = MutableStateFlow(false)
    private val _devices = MutableStateFlow<List<HrDevice>>(emptyList())
    override val status: StateFlow<HrStatus> = _status.asStateFlow()
    override val bpm: StateFlow<Int?> = _bpm.asStateFlow()
    override val scanning: StateFlow<Boolean> = _scanning.asStateFlow()
    override val devices: StateFlow<List<HrDevice>> = _devices.asStateFlow()

    private var target: Target? = null
    private var phase = Phase.Idle
    private var failures = 0
    /** Latest problem, kept on show while retrying so that the text does not flicker. */
    private var trouble: String? = null
    private var link = HrStatus()
    /** Outcome of the rider's last scan. Shown ahead of the link's own message, for a while. */
    private var scanNote: String? = null
    private var scanNoteExpiry: Job? = null
    /** The one deadline of the current phase. */
    private var timer: Job? = null

    private var gatt: BluetoothGatt? = null
    /** Bumped whenever a GATT client is opened or closed; callbacks from older ones are ignored. */
    private var generation = 0

    private val seen = SeenDevices()
    /** One radio scan serves both the rider's list and the search for [target]. */
    private var scanCallback: ScanCallback? = null
    private var listTicker: Job? = null
    private var listDeadline: Job? = null
    private var receiverRegistered = false

    // region HeartRateSource

    override fun startScan() = post {
        if (_scanning.value) return@post
        _devices.value = emptyList()
        val problem = blocker() ?: scanBlocker()
        if (problem != null) {
            noteScan(problem)
            return@post
        }
        noteScan(null)
        _scanning.value = true
        if (!openScan()) {
            onScanFailed(ScanCallback.SCAN_FAILED_INTERNAL_ERROR)
            return@post
        }
        listTicker = scope.launch(dispatcher) {
            while (true) {
                _devices.value = seen.list(now())
                delay(LIST_REFRESH_MS)
            }
        }
        listDeadline = after(LIST_SCAN_MS) {
            endListScan()
            if (_devices.value.isEmpty()) noteScan(NOTHING_FOUND)
        }
    }

    override fun stopScan() = post {
        endListScan()
        noteScan(null)
    }

    override fun connect(device: HrDevice) = post {
        endListScan()
        // Its addresses go out of date, not least through the pairing that may follow.
        _devices.value = emptyList()
        val next = Target(device.address, device.name)
        noteScan(null)
        remember(next)
        if (target?.address == next.address && link.state == LinkState.Connected) return@post
        begin(next)
    }

    override fun connectRemembered() = post {
        val saved = settings.data.value
        val address = saved.hrAddress ?: return@post
        val busy = phase != Phase.Idle && phase != Phase.Waiting
        if (target?.address == address && busy) return@post
        begin(Target(address, saved.hrName ?: UNNAMED))
    }

    override fun forget() = post {
        settings.update { it.copy(hrAddress = null, hrName = null) }
        _devices.value = emptyList()
        release()
    }

    override fun stop() = post {
        endListScan()
        release()
        if (receiverRegistered) {
            context.unregisterReceiver(receiver)
            receiverRegistered = false
        }
    }

    // endregion
    // region Connection

    private fun begin(next: Target) {
        halt()
        target = next
        failures = 0
        trouble = null
        attempt()
    }

    private fun release() {
        halt()
        target = null
        trouble = null
        noteScan(null)
        show(LinkState.Idle)
    }

    /** Drops the link and any pending step, leaving [target] in place. */
    private fun halt() {
        timer?.cancel()
        closeGatt()
        phase = Phase.Idle
        closeScanIfUnused()
        _bpm.value = null
    }

    private fun attempt() {
        val target = target ?: return
        halt()
        blocker()?.let {
            show(LinkState.Failed, it)
            return
        }
        show(LinkState.Connecting)
        val device = adapter!!.getRemoteDevice(target.address)
        when {
            device.bondState == BluetoothDevice.BOND_BONDING -> awaitBond()
            shouldSearch(failures, device.isBonded, canScan = scanBlocker() == null) -> search(target, device.isBonded)
            else -> open(device)
        }
    }

    private fun open(device: BluetoothDevice) {
        phase = Phase.Connecting
        val callback = GattEvents(++generation)
        gatt = device.connectGatt(
            context, false, callback, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, handler,
        )
        if (gatt == null) attemptFailed(unreachable()) else arm(CONNECT_TIMEOUT_MS) { attemptFailed(unreachable()) }
    }

    /** Status 133 and friends leave the client unusable, so every failure closes it and starts afresh. */
    private fun closeGatt() {
        generation++
        gatt?.run {
            disconnect()
            close()
        }
        gatt = null
    }

    private fun attemptFailed(message: String, state: LinkState = LinkState.Connecting) {
        halt()
        failures++
        phase = Phase.Waiting
        trouble = message
        show(state)
        arm(backoffMs(failures)) { attempt() }
    }

    private fun discover() {
        phase = Phase.Discovering
        armStep()
        if (gatt?.discoverServices() != true) attemptFailed(unreachable())
    }

    private fun subscribe() {
        val gatt = gatt ?: return attempt()
        val measurement = gatt.getService(HR_SERVICE)?.getCharacteristic(HR_MEASUREMENT)
        val config = measurement?.getDescriptor(CLIENT_CONFIG)
        if (config == null) {
            attemptFailed("${targetName()} is not sharing heart rate. $WATCH_HELP")
            return
        }
        phase = Phase.Subscribing
        armStep()
        val sent = gatt.setCharacteristicNotification(measurement, true) && gatt.enableNotifications(config)
        if (!sent) attemptFailed(unreachable())
    }

    @Suppress("DEPRECATION")
    private fun BluetoothGatt.enableNotifications(config: BluetoothGattDescriptor): Boolean {
        val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        if (Build.VERSION.SDK_INT >= 33) return writeDescriptor(config, value) == BluetoothStatusCodes.SUCCESS
        config.value = value
        return writeDescriptor(config)
    }

    private fun onLinkLost(status: Int) {
        Log.i(TAG, "Link lost, status $status in $phase")
        val device = gatt?.device ?: return
        when {
            // Pairing can outlive the link that prompted it.
            phase == Phase.Bonding || device.bondState == BluetoothDevice.BOND_BONDING -> {
                closeGatt()
                awaitBond()
            }
            status in LINK_AUTH_ERRORS -> requireBond(device)
            else -> attemptFailed(unreachable())
        }
    }

    private fun onMeasurement(data: ByteArray) {
        if (phase != Phase.Streaming) return
        val reading = HrMeasurement.parse(data) ?: return
        failures = 0
        _bpm.value = reading.bpm
        show(
            LinkState.Connected,
            if (reading.bpm == null) "${targetName()} has no reading. Check that it fits snugly." else null,
        )
        armStale()
    }

    private fun armStale() = arm(STALE_MS) {
        val message = "${targetName()} stopped sending heart rate. Check that it is still being shared."
        _bpm.value = null
        show(LinkState.Stale, message)
        // A device that restarts sharing forgets the subscription but may keep the link up, so
        // waiting for a disconnect could take forever.
        arm(STALE_RECONNECT_MS) { attemptFailed(message) }
    }

    private inner class GattEvents(private val id: Int) : BluetoothGattCallback() {
        private fun current(block: () -> Unit) {
            if (id == generation) guarded(block)
        }

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) = current {
            when {
                status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED ->
                    onLinkLost(status)
                newState != BluetoothProfile.STATE_CONNECTED || phase != Phase.Connecting -> Unit
                gatt.device.bondState == BluetoothDevice.BOND_BONDING -> awaitBond()
                else -> discover()
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) = current {
            when {
                phase != Phase.Discovering -> Unit
                status == BluetoothGatt.GATT_SUCCESS -> subscribe()
                else -> attemptFailed(unreachable())
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) =
            current {
                when {
                    phase != Phase.Subscribing -> Unit
                    status == BluetoothGatt.GATT_SUCCESS -> {
                        phase = Phase.Streaming
                        trouble = null
                        show(LinkState.Connected)
                        armStale()
                    }
                    status in OPERATION_AUTH_ERRORS -> requireBond(gatt.device)
                    else -> attemptFailed(unreachable())
                }
            }

        @Deprecated("Called before API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) =
            current { characteristic.value?.let(::onMeasurement) }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) = current { onMeasurement(value) }
    }

    // endregion
    // region Pairing

    private fun requireBond(device: BluetoothDevice) {
        when {
            device.isBonded -> attemptFailed(
                "${targetName()} rejected the saved pairing. Remove it in Android's Bluetooth settings, then connect again.",
                LinkState.Failed,
            )
            device.bondState == BluetoothDevice.BOND_BONDING || device.createBond() -> awaitBond()
            else -> pairingFailed()
        }
    }

    private fun awaitBond() {
        phase = Phase.Bonding
        showPairing()
        arm(BOND_TIMEOUT_MS) { pairingFailed() }
    }

    private fun showPairing() = show(
        LinkState.Connecting,
        "Confirm pairing with ${targetName()} on this screen, using the code shown on the watch.",
    )

    /** Waits for the rider instead of retrying, which would raise a pairing prompt over and over mid-ride. */
    private fun pairingFailed() {
        halt()
        show(LinkState.Failed, "Pairing with ${targetName()} did not finish. Select it again to retry.")
    }

    private fun onBondChanged(device: BluetoothDevice, state: Int, previous: Int) {
        val target = target ?: return
        // Pairing over a private address may be reported under the device's identity address, for which
        // Android may not know the name yet.
        val renamed = state == BluetoothDevice.BOND_BONDED && phase == Phase.Bonding &&
            device.name.let { it == null || it == target.name }
        val ours = device.address == target.address || device.address == gatt?.device?.address || renamed
        if (!ours || phase == Phase.Streaming) return

        when (state) {
            // Android may start pairing by itself, in the middle of any step.
            BluetoothDevice.BOND_BONDING -> when (phase) {
                Phase.Bonding -> Unit
                Phase.Connecting, Phase.Discovering, Phase.Subscribing -> {
                    showPairing()
                    arm(BOND_TIMEOUT_MS) { pairingFailed() }
                }
                else -> {
                    halt()
                    awaitBond()
                }
            }
            BluetoothDevice.BOND_BONDED -> {
                if (device.address != target.address) adopt(device.address)
                trouble = null
                when (phase) {
                    Phase.Bonding -> {
                        show(LinkState.Connecting)
                        phase = Phase.Discovering
                        // The link needs a moment to switch to the new keys.
                        arm(BOND_SETTLE_MS) {
                            when {
                                gatt == null -> attempt()
                                gatt?.services.isNullOrEmpty() -> discover()
                                else -> subscribe()
                            }
                        }
                    }
                    Phase.Connecting, Phase.Discovering, Phase.Subscribing -> {
                        show(LinkState.Connecting)
                        armStep()
                    }
                    else -> attempt()
                }
            }
            BluetoothDevice.BOND_NONE -> {
                // The private address may be dropped after the bond has moved to the identity address.
                val moved = adapter!!.getRemoteDevice(target.address).isBonded
                if (previous == BluetoothDevice.BOND_BONDING && phase != Phase.Idle && !moved) pairingFailed()
            }
        }
    }

    // endregion
    // region Scanning

    /** Looks for [target] again, in case its address has changed. */
    private fun search(target: Target, bonded: Boolean) {
        phase = Phase.Searching
        if (!openScan()) {
            attemptFailed(unreachable())
            return
        }
        // A bonded device should resolve to its known address, so a namesake is only a last resort.
        if (!bonded) namesake(target)?.let { return found(it) }
        arm(SEARCH_MS) { namesake(target)?.let(::found) ?: attemptFailed(unreachable()) }
    }

    private fun namesake(target: Target): String? =
        if (target.name == UNNAMED) null else seen.newestNamed(target.name)?.address

    private fun found(address: String) {
        if (address != target?.address) adopt(address)
        halt()
        open(adapter!!.getRemoteDevice(address))
    }

    private fun openScan(): Boolean {
        if (scanCallback != null) return true
        val scanner = adapter?.bluetoothLeScanner ?: return false
        seen.clear()
        val callback = object : ScanCallback() {
            // Delivered on the main thread.
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                post { if (scanCallback === this) onHeard(result) }
            }

            override fun onScanFailed(errorCode: Int) {
                post { if (scanCallback === this) onScanFailed(errorCode) }
            }
        }
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(HR_SERVICE)).build()
        val options = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            scanner.startScan(listOf(filter), options, callback)
        } catch (_: IllegalStateException) {
            return false // Bluetooth went off just now.
        }
        scanCallback = callback
        return true
    }

    private fun onHeard(result: ScanResult) {
        val address = result.device.address
        val name = result.scanRecord?.deviceName ?: result.device.name
        val isNew = seen.record(address, name, result.rssi, now())
        if (isNew && _scanning.value) _devices.value = seen.list(now())

        val target = target ?: return
        if (phase != Phase.Searching) return
        if (address == target.address) {
            found(address)
        } else if (!adapter!!.getRemoteDevice(target.address).isBonded) {
            namesake(target)?.let(::found)
        }
    }

    private fun onScanFailed(code: Int) {
        Log.w(TAG, "Scan failed, code $code")
        val wasListing = _scanning.value
        scanCallback = null
        endListScan()
        if (phase == Phase.Searching) attemptFailed(unreachable())
        if (wasListing) {
            noteScan("Bluetooth scanning did not start. Wait half a minute and try again.")
        }
    }

    private fun endListScan() {
        if (!_scanning.value) return
        listTicker?.cancel()
        listDeadline?.cancel()
        if (scanCallback != null) _devices.value = seen.list(now())
        _scanning.value = false
        closeScanIfUnused()
    }

    private fun closeScanIfUnused() {
        val callback = scanCallback ?: return
        if (_scanning.value || phase == Phase.Searching) return
        scanCallback = null
        try {
            adapter?.bluetoothLeScanner?.stopScan(callback)
        } catch (_: IllegalStateException) {
            // Bluetooth went off, which ended the scan.
        }
    }

    // endregion
    // region Environment

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = guarded {
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED ->
                    onAdapterState(intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR))
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> IntentCompat.getParcelableExtra(
                    intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java,
                )?.let {
                    onBondChanged(
                        it,
                        intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR),
                        intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.ERROR),
                    )
                }
            }
        }
    }

    private fun onAdapterState(state: Int) {
        when (state) {
            BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                val affected = target != null || _scanning.value
                endListScan()
                halt()
                if (affected) show(if (target != null) LinkState.Failed else LinkState.Idle, BLUETOOTH_OFF)
            }
            BluetoothAdapter.STATE_ON -> {
                noteScan(null)
                target?.let(::begin) ?: show(LinkState.Idle)
            }
        }
    }

    private fun registerReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        // Exported because the Bluetooth process, not the system server, sends these protected broadcasts.
        ContextCompat.registerReceiver(context, receiver, filter, null, handler, ContextCompat.RECEIVER_EXPORTED)
        receiverRegistered = true
    }

    /** Why Bluetooth cannot be used at all, or null. */
    private fun blocker(): String? {
        val adapter = adapter
        return when {
            adapter == null -> "This device does not support Bluetooth Low Energy."
            Build.VERSION.SDK_INT >= 31 && !granted(Manifest.permission.BLUETOOTH_CONNECT) ->
                "Allow PeloDash to use nearby devices to read heart rate."
            !adapter.isEnabled -> BLUETOOTH_OFF
            else -> null
        }
    }

    /** Why scanning is impossible even though connecting by address may work, or null. */
    private fun scanBlocker(): String? = when {
        Build.VERSION.SDK_INT >= 31 ->
            if (granted(Manifest.permission.BLUETOOTH_SCAN)) null
            else "Allow PeloDash to use nearby devices to find heart rate monitors."
        !granted(Manifest.permission.ACCESS_FINE_LOCATION) ->
            "Allow location access to find heart rate monitors. Android requires it for Bluetooth scanning."
        // Android 11 silently withholds results while the location switch is off.
        context.getSystemService(LocationManager::class.java)?.isLocationEnabled == false ->
            "Turn on Location in Android settings to find heart rate monitors."
        else -> null
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    // endregion
    // region Helpers

    private val BluetoothDevice.isBonded get() = bondState == BluetoothDevice.BOND_BONDED

    private fun adopt(address: String) {
        val moved = target?.copy(address = address) ?: return
        target = moved
        remember(moved)
    }

    private fun remember(device: Target) =
        settings.update { it.copy(hrAddress = device.address, hrName = device.name) }

    private fun targetName() = target?.name ?: UNNAMED

    private fun unreachable() = "Cannot reach ${targetName()}. Keep it close and awake. $WATCH_HELP"

    private fun show(state: LinkState, message: String? = trouble) {
        link = HrStatus(state, target?.name, message)
        publish()
    }

    private fun noteScan(message: String?) {
        scanNoteExpiry?.cancel()
        scanNote = message
        publish()
        if (message != null && target != null) scanNoteExpiry = after(SCAN_NOTE_MS) { noteScan(null) }
    }

    private fun publish() {
        _status.value = link.copy(message = scanNote ?: link.message)
    }

    private fun now() = SystemClock.elapsedRealtime()

    private fun post(block: () -> Unit) {
        handler.post {
            guarded {
                registerReceiver()
                block()
            }
        }
    }

    private fun arm(delayMs: Long, block: () -> Unit) {
        timer?.cancel()
        timer = after(delayMs, block)
    }

    /** Deadline for one GATT operation, longer while the rider is confirming a pairing. */
    private fun armStep() {
        val pairing = gatt?.device?.bondState == BluetoothDevice.BOND_BONDING
        arm(if (pairing) BOND_TIMEOUT_MS else STEP_TIMEOUT_MS) { attemptFailed(unreachable()) }
    }

    private fun after(delayMs: Long, block: () -> Unit): Job = scope.launch(dispatcher) {
        delay(delayMs)
        guarded(block)
    }

    private fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (e: SecurityException) {
            Log.w(TAG, "Bluetooth permission missing", e)
            listOf(timer, listTicker, listDeadline).forEach { it?.cancel() }
            generation++
            gatt = null
            scanCallback = null
            phase = Phase.Idle
            _scanning.value = false
            _bpm.value = null
            show(LinkState.Failed, "PeloDash is not allowed to use Bluetooth. Check its permissions in Android settings.")
        }
    }

    // endregion

    private companion object {
        const val TAG = "HeartRate"

        val HR_SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
        val HR_MEASUREMENT: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
        val CLIENT_CONFIG: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        /** Stack-internal GATT_AUTH_FAIL, which has no public constant. */
        const val AUTH_FAIL = 0x89
        /** As a disconnect reason, 8 is a supervision timeout and not insufficient authorization. */
        val LINK_AUTH_ERRORS = setOf(
            BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION, BluetoothGatt.GATT_INSUFFICIENT_ENCRYPTION, AUTH_FAIL,
        )
        val OPERATION_AUTH_ERRORS = LINK_AUTH_ERRORS + 8

        const val LIST_SCAN_MS = 30_000L
        const val LIST_REFRESH_MS = 1_000L
        const val SCAN_NOTE_MS = 20_000L
        const val SEARCH_MS = 15_000L
        const val CONNECT_TIMEOUT_MS = 15_000L
        const val STEP_TIMEOUT_MS = 10_000L
        const val BOND_TIMEOUT_MS = 60_000L
        const val BOND_SETTLE_MS = 500L
        const val STALE_MS = 5_000L
        const val STALE_RECONNECT_MS = 15_000L

        const val BLUETOOTH_OFF = "Bluetooth is off. Turn it on to read heart rate."
        const val WATCH_HELP = "On a Pixel Watch, turn on Settings > Connectivity > Share Heart Rate."
        const val NOTHING_FOUND = "No heart rate monitors found. Put on the chest strap. $WATCH_HELP"
    }
}
