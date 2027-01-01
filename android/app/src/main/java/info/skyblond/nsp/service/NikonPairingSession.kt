package info.skyblond.nsp.service

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import info.skyblond.nsp.R
import info.skyblond.nsp.ble.BleEvent
import info.skyblond.nsp.ble.CameraInfo
import info.skyblond.nsp.ble.GeoPayloadGenerator
import info.skyblond.nsp.ble.TimePayloadGenerator
import info.skyblond.nsp.ble.CameraBleManager
import info.skyblond.nsp.ble.protocol.NikonPairingEngine
import info.skyblond.nsp.ble.protocol.PairingMessage
import info.skyblond.nsp.ble.protocol.SnapBridgeIdSolver
import info.skyblond.nsp.data.ControllerIdentity
import info.skyblond.nsp.data.DiscoveredCamera
import info.skyblond.nsp.data.PairedCamera
import info.skyblond.nsp.data.PairingDataSelection
import info.skyblond.nsp.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "NikonPairingSession"

/**
 * Owns the Bluetooth pairing state machine: BLE scanning, the Nikon handshake,
 * classic discovery/bonding, saved-camera reconnects and SnapBridge ID
 * auto-extraction. The service stays a thin shell around it.
 */
@SuppressLint("MissingPermission")
class NikonPairingSession(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settings: SettingsRepository,
    private val host: Host
) : CameraBleManager.BleListener {

    /** Callbacks the session uses to poke the owning service. */
    interface Host {
        fun currentState(): ConnectionState
        fun updateState(state: ConnectionState)
        fun log(message: String)
        fun refreshSavedCameras()
        fun onSessionReady()
        fun onSessionDisconnected()
        /** An established link dropped (camera switched off): go back to low-power watching. */
        fun onSessionLost()
        /**
         * A reconnect link dropped before GATT was usable: the camera was in powered-on standby
         * and this attempt woke it. The service should retry shortly (the camera is now awake).
         */
        fun onStandbyWakeProbe(delayMs: Long)
        /** Ask the service to retry after [delayMs] instead of hammering the camera. */
        fun onRetryScheduled(delayMs: Long)
        fun onGeoWriteCompleted()
        fun onCameraInfo(info: CameraInfo)
        fun provideLocationForSync(): android.location.Location?
    }

    private val pairingEngine = NikonPairingEngine()
    /** Stable across reinstall; used for new pairings and post-reinstall recovery. */
    private val stableIdentity: ControllerIdentity by lazy { ControllerIdentity.fromContext(context) }
    private val bluetoothManager by lazy {
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    }
    private val bluetoothAdapter: BluetoothAdapter? by lazy { bluetoothManager.adapter }
    private val powerManager: PowerManager? by lazy {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }
    private val android17ScanPolicyEnabled: Boolean = BleHelpers.isAndroid17OrHigher()
    private var screenReceiverRegistered: Boolean = false
    private var screenModeSwitchJob: kotlinx.coroutines.Job? = null
    private var activeReconnectScanConfig: BleHelpers.ReconnectScanConfig? = null
    private val scanner: android.bluetooth.le.BluetoothLeScanner?
        get() = bluetoothAdapter?.bluetoothLeScanner

    private var bleManager: CameraBleManager? = null
    private var currentDevice: BluetoothDevice? = null
    private var savedCamera: PairedCamera? = null
    private var controllerName: String = BleHelpers.DEFAULT_CONTROLLER_NAME
    private var currentStage1: PairingMessage? = null
    private var pairingStep = 0
    private var pairingMode = PairingMode.NEW
    private var idWriteTimeoutJob: kotlinx.coroutines.Job? = null
    private var bondingTimeoutJob: kotlinx.coroutines.Job? = null
    private var bondPollJob: kotlinx.coroutines.Job? = null
    private var lastBondedAt: Long = 0L
    private var discoveryReceiver: BroadcastReceiver? = null
    private var discoveryRestartJob: kotlinx.coroutines.Job? = null
    private var isAwaitingBond: Boolean = false
    private var autonomousRepairingInProgress: Boolean = false
    private var classicDevice: BluetoothDevice? = null
    private var classicBondComplete: Boolean = false
    /** Classic device address known to be bonded with us; survives connectCurrentDevice(). */
    private var classicBondedAddress: String? = null
    private var reBondAfterRemoval: Boolean = false
    private var reconnectScanCallback: ScanCallback? = null
    private var reconnectScanCycleJob: kotlinx.coroutines.Job? = null
    private var recoveryScanCallback: ScanCallback? = null
    private var recoveryScanTimeoutJob: kotlinx.coroutines.Job? = null
    private var pairingScanTimeoutJob: kotlinx.coroutines.Job? = null
    private var autoExtractTimeoutJob: kotlinx.coroutines.Job? = null
    private var autoExtractAdvanceJob: kotlinx.coroutines.Job? = null
    private var pairingScanActive = false
    private var userDisconnected = false
    private var adoptedDeviceId: Long? = null
    private var lastAdvertisedDevice: Long? = null
    private var stage1RetryCount = 0
    private var writeToken = 0
    private var pendingStage1Write = 0
    private var pendingStage3Write = 0
    private var pendingIdWrite = 0
    private var handshakeJob: kotlinx.coroutines.Job? = null
    private var reconnectDelayJob: kotlinx.coroutines.Job? = null
    private var receiversRegistered = false
    private var reconnectRetryCount = 0
    private var geoRejectRetryCount = 0
    private var autoExtractActive = false
    private var autoExtractCamera: PairedCamera? = null
    private val autoExtractQueue = ArrayDeque<SnapBridgeIdSolver.Candidate>()
    private var autoExtractOriginalFixedId: String? = null
    private var classicDiscoveryRetryCount = 0
    /** This connection is a manual test of a fixed device ID: don't bond or save the camera. */
    private var testFixedIdentity = false
    private var subscriptionPhase = false
    private var lastSerial: String? = null
    private var pendingTimeSync = false
    private var geoWriteInFlight = false
    private var pendingGeoAfterWrite: ByteArray? = null
    private var discoverRetryCount = 0
    /** True once the current connection attempt reached GATT service discovery. */
    private var gattReadyForAttempt = false

    private val _discoveredCameras = MutableStateFlow<List<DiscoveredCamera>>(emptyList())
    val discoveredCameras: StateFlow<List<DiscoveredCamera>> = _discoveredCameras.asStateFlow()

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            result ?: return
            handleScanResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>?) {
            results?.forEach { handleScanResult(it) }
        }

        override fun onScanFailed(errorCode: Int) {
            pairingScanTimeoutJob?.cancel()
            pairingScanTimeoutJob = null
            if (errorCode == ScanCallback.SCAN_FAILED_ALREADY_STARTED) {
                Log.d(TAG, "Pairing scan already running")
                return
            }
            pairingScanActive = false
            val message = BleHelpers.formatScanFailure(context, errorCode)
            Log.w(TAG, "Scan failed: errorCode=$errorCode ($message)")
            host.log(message)
            host.updateState(
                ConnectionState.Error(
                    reason = message,
                    suggestBluetoothSettings = BleHelpers.scanFailureSuggestsBluetoothReset(errorCode)
                )
            )
        }
    }

    private val bondReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    if (device == null) return
                    val isRelevant = device.address == currentDevice?.address || device.address == classicDevice?.address
                    if (!isRelevant) return
                    val bondState = intent.getIntExtra(
                        BluetoothDevice.EXTRA_BOND_STATE,
                        BluetoothDevice.BOND_NONE
                    )
                    val previousBondState = intent.getIntExtra(
                        BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE,
                        BluetoothDevice.BOND_NONE
                    )
                    val pairingContext = intent.getIntExtra(
                        BleHelpers.EXTRA_PAIRING_CONTEXT,
                        BleHelpers.PAIRING_CONTEXT_UNKNOWN
                    )
                    val isAutonomous = BleHelpers.isAutonomousRepairing(pairingContext)
                    Log.d(
                        TAG,
                        "Bond state changed for ${device.address}: $previousBondState -> $bondState " +
                            "(pairingContext=$pairingContext)"
                    )
                    when (bondState) {
                        BluetoothDevice.BOND_BONDING -> {
                            if (isAutonomous) {
                                autonomousRepairingInProgress = true
                                host.log(context.getString(R.string.log_autonomous_repairing_in_progress))
                            }
                            host.updateState(ConnectionState.Bonding)
                        }
                        BluetoothDevice.BOND_BONDED -> {
                            autonomousRepairingInProgress = false
                            handleBondCompleted(device.address)
                        }
                        BluetoothDevice.BOND_NONE -> {
                            if (isAutonomous || autonomousRepairingInProgress) {
                                autonomousRepairingInProgress = false
                                reBondAfterRemoval = false
                                Log.w(TAG, "Autonomous re-pairing failed for ${device.address}")
                                host.log(context.getString(R.string.log_autonomous_repairing_failed))
                                return
                            }
                            if (reBondAfterRemoval) {
                                reBondAfterRemoval = false
                                Log.d(TAG, "Stale bond removed; creating fresh bond now")
                                @Suppress("MissingPermission")
                                val created = device.createBond()
                                Log.d(TAG, "createBond() after removal returned $created")
                                if (created) {
                                    startBondPolling(device)
                                } else {
                                    host.log(context.getString(R.string.log_repairing_manual_hint))
                                }
                                return
                            }
                            Log.w(TAG, "Bonding failed for ${device.address}; waiting for discovery to find camera again")
                            host.log(context.getString(R.string.log_pairing_removed_or_failed))
                        }
                    }
                }

                BluetoothDevice.ACTION_PAIRING_REQUEST -> {
                    val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val isRelevant = device != null && (device.address == currentDevice?.address || device.address == classicDevice?.address)
                    if (!isRelevant) return
                    val variant = intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, 0)
                    val key = intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_KEY, 0)
                    val pairingContext = intent.getIntExtra(
                        BleHelpers.EXTRA_PAIRING_CONTEXT,
                        BleHelpers.PAIRING_CONTEXT_UNKNOWN
                    )
                    Log.d(
                        TAG,
                        "Pairing request from ${device.address}: variant=$variant key=$key " +
                            "pairingContext=$pairingContext"
                    )
                    if (BleHelpers.isAutonomousRepairing(pairingContext)) {
                        autonomousRepairingInProgress = true
                        host.log(context.getString(R.string.log_autonomous_repairing_request))
                        return
                    }
                    val passkey = String.format("%06d", key)
                    host.log(context.getString(R.string.log_camera_pairing_request, passkey))
                }
            }
        }
    }

    /**
     * The classic Bluetooth device we started createBond() for just reached BOND_BONDED.
     * Shared by the broadcast receiver and the bond state poller (see startBondPolling):
     * the system may drop the ACTION_BOND_STATE_CHANGED broadcast when this process is
     * background, so the poller is the reliable path.
     */
    private fun handleBondCompleted(address: String) {
        bondPollJob?.cancel()
        bondPollJob = null
        bondingTimeoutJob?.cancel()
        if (address == classicDevice?.address) {
            Log.d(TAG, "Classic Bluetooth device bonded; will use it for the BLE connection")
            classicBondComplete = true
            classicBondedAddress = address
        }
        if (isAwaitingBond) {
            Log.d(TAG, "Bonded while waiting for classic bond; reconnecting to complete handshake")
            isAwaitingBond = false
            classicBondedAddress = address
            stopClassicDiscovery()
            reconnectAfterBonding()
        } else if (pairingStep >= 5) {
            onBonded()
        } else {
            Log.d(TAG, "Bonded before handshake completed, waiting for handshake")
        }
    }

    /**
     * Polls the system bond state of [device] until it is BOND_BONDED. Android 15+ skips
     * delivering protected broadcasts such as ACTION_BOND_STATE_CHANGED to a registered
     * receiver whose process is not in the foreground (the pairing dialog is in front of
     * us while the user confirms), so the broadcast never arrives and the session sat
     * waiting until the "pairing not confirmed" timeout. Reading device.bondState is not
     * subject to that restriction.
     */
    private fun startBondPolling(device: BluetoothDevice) {
        cancelBondPolling()
        Log.d(TAG, "Starting bond state polling for ${device.address}")
        bondPollJob = scope.launch {
            repeat(300) { // up to ~90s, same budget as the bonding timeout
                delay(300)
                val state = try { device.bondState } catch (e: SecurityException) { -1 }
                if (state == BluetoothDevice.BOND_BONDED) {
                    Log.d(TAG, "Bond poll: ${device.address} is BOND_BONDED")
                    handleBondCompleted(device.address)
                    return@launch
                }
            }
            Log.w(TAG, "Bond poll: ${device.address} did not bond within 90s")
        }
    }

    private fun cancelBondPolling() {
        bondPollJob?.cancel()
        bondPollJob = null
    }

    fun registerReceivers() {
        if (receiversRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_PAIRING_REQUEST)
            // Android 17 autonomous re-pairing: the system may silently repair a lost bond
            // for a bonded peripheral; only ACTION_KEY_MISSING is sent when that fails.
            addAction(BluetoothDevice.ACTION_KEY_MISSING)
        }
        // Both actions are protected system broadcasts (BLUETOOTH_CONNECT-gated).
        ContextCompat.registerReceiver(context, bondReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiversRegistered = true
        if (android17ScanPolicyEnabled && !screenReceiverRegistered) {
            val screenFilter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            ContextCompat.registerReceiver(
                context,
                screenStateReceiver,
                screenFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            screenReceiverRegistered = true
            Log.i(
                TAG,
                "Android 17+ detected (API ${Build.VERSION.SDK_INT}); " +
                    "low-power screen-off reconnect scan policy enabled"
            )
            host.log(context.getString(R.string.log_android17_scan_policy_enabled))
        }
    }

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!android17ScanPolicyEnabled) return
            val isScreenOn = when (intent.action) {
                Intent.ACTION_SCREEN_ON -> true
                Intent.ACTION_SCREEN_OFF -> false
                else -> return
            }
            scheduleReconnectScanModeUpdate(isScreenOn)
        }
    }

    private fun ensureSpoofName() {
        val stored = settings.spoofControllerName()
        val storedAddress = settings.spoofControllerAddress()
        val adapterAddress = try { bluetoothAdapter?.address } catch (_: SecurityException) { null }
        if (!stored.isNullOrBlank()) {
            if (storedAddress == null || adapterAddress == null || storedAddress == adapterAddress) {
                return
            }
            Log.d(TAG, "Bluetooth adapter identity changed ($storedAddress -> $adapterAddress); regenerating controller name")
        }
        val name = stableIdentity.controllerName
        // Remember which adapter identity the name belongs to: if the OS later regenerates its
        // Bluetooth address (factory reset / re-pairing cleared), a new name is generated and
        // the camera is not stuck with an orphaned bond.
        settings.setSpoofControllerName(name, adapterAddress)
        host.log(context.getString(R.string.log_controller_name_generated, name))
    }


    fun dispose() {
        userDisconnected = true
        autonomousRepairingInProgress = false
        idWriteTimeoutJob?.cancel()
        bondingTimeoutJob?.cancel()
        cancelBondPolling()
        stopRecoveryScan()
        pairingScanTimeoutJob?.cancel()
        pairingScanTimeoutJob = null
        autoExtractTimeoutJob?.cancel()
        autoExtractTimeoutJob = null
        autoExtractAdvanceJob?.cancel()
        autoExtractAdvanceJob = null
        screenModeSwitchJob?.cancel()
        screenModeSwitchJob = null
        activeReconnectScanConfig = null
        reconnectScanCycleJob?.cancel()
        reconnectScanCycleJob = null
        reconnectScanCallback?.let { try { scanner?.stopScan(it) } catch (_: Exception) {} }
        reconnectScanCallback = null
        try {
            scanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        pairingScanActive = false
        if (autoExtractActive) {
            autoExtractActive = false
            autoExtractQueue.clear()
            settings.setFixedDeviceId(autoExtractOriginalFixedId)
            autoExtractOriginalFixedId = null
        }
        stopClassicDiscovery()
        try {
            if (receiversRegistered) context.unregisterReceiver(bondReceiver)
        } catch (_: IllegalArgumentException) {
            // already unregistered
        }
        if (screenReceiverRegistered) {
            try {
                context.unregisterReceiver(screenStateReceiver)
            } catch (_: IllegalArgumentException) {
                // already unregistered
            }
            screenReceiverRegistered = false
        }
        receiversRegistered = false
        bleManager?.close()
        bleManager = null
    }

    // -------------------------------------------------------------------------
    // Public commands (delegated from the service)
    // -------------------------------------------------------------------------

    fun startPairingScan() {
        scope.launch {
            userDisconnected = false
            geoRejectRetryCount = 0
            stopRecoveryScan()
            pairingMode = PairingMode.NEW
            savedCamera = null
            adoptedDeviceId = null
            if (pairingScanActive && host.currentState() is ConnectionState.Scanning) {
                // Already scanning: restarting immediately hits Android's BLE scan throttle
                // ("App is scanning too frequently") and can fail with status 6.
                return@launch
            }
            _discoveredCameras.value = emptyList()
            host.updateState(ConnectionState.Scanning)
            val bleScanner = scanner
            if (bleScanner == null) {
                host.log(context.getString(R.string.log_bluetooth_scanner_unavailable))
                host.updateState(ConnectionState.Error("Bluetooth scanner unavailable"))
                return@launch
            }
            // Stop any previous scan first: startScan() with an active callback fails with
            // SCAN_FAILED_ALREADY_STARTED and would leave the old scan running forever.
            pairingScanTimeoutJob?.cancel()
            pairingScanTimeoutJob = null
            autoExtractTimeoutJob?.cancel()
            autoExtractTimeoutJob = null
            screenModeSwitchJob?.cancel()
            screenModeSwitchJob = null
            activeReconnectScanConfig = null
            reconnectScanCycleJob?.cancel()
            reconnectScanCycleJob = null
            reconnectScanCallback?.let { try { bleScanner.stopScan(it) } catch (_: Exception) {} }
            reconnectScanCallback = null
            try {
                bleScanner.stopScan(scanCallback)
            } catch (_: Exception) {
            }
            pairingScanActive = false
            try {
                Log.d(TAG, "Starting BLE scan with Nikon service filter")
                val filter = ScanFilter.Builder()
                    .setServiceUuid(ParcelUuid(CameraBleManager.SERVICE_UUID))
                    .build()
                val scanSettings = ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build()
                bleScanner.startScan(listOf(filter), scanSettings, scanCallback)
                pairingScanActive = true
                // Stop this exact scan after 15 seconds, independent of the current UI state.
                pairingScanTimeoutJob = scope.launch {
                    delay(15_000)
                    try {
                        bleScanner.stopScan(scanCallback)
                    } catch (_: Exception) {
                    }
                    pairingScanActive = false
                    if (host.currentState() is ConnectionState.Scanning) {
                        if (_discoveredCameras.value.isEmpty()) {
                            host.log(context.getString(R.string.log_camera_not_in_pairing_mode, "Nikon"))
                        } else {
                            host.log(context.getString(R.string.log_scan_timed_out))
                        }
                        host.updateState(ConnectionState.Idle)
                    }
                }
            } catch (e: SecurityException) {
                host.updateState(ConnectionState.Error("Missing permission: ${e.message}"))
            } catch (e: Exception) {
                host.updateState(ConnectionState.Error("Scan start failed: ${e.message}"))
            }
        }
    }

    fun stopScan() {
        scope.launch {
            pairingScanTimeoutJob?.cancel()
            pairingScanTimeoutJob = null
            pairingScanActive = false
            try {
                scanner?.stopScan(scanCallback)
            } catch (_: Exception) {
            }
            if (host.currentState() is ConnectionState.Scanning) {
                host.updateState(ConnectionState.Idle)
            }
        }
    }

    /**
     * Scans for a Nikon camera and connects using the manually entered fixed identity, without
     * saving or bonding. Used on the "Connect saved" path when nothing is saved yet.
     */
    fun connectWithFixedIdentity(camera: PairedCamera) {
        scope.launch {
            userDisconnected = false
            teardownActiveSession()
            stopScan()
            testFixedIdentity = true
            pairingMode = PairingMode.NEW
            savedCamera = null
            adoptedDeviceId = null
            reconnectRetryCount = 0
            discoverRetryCount = 0
            ensureSpoofName()
            controllerName = settings.spoofControllerName() ?: BleHelpers.DEFAULT_CONTROLLER_NAME
            pairingMode = PairingMode.NEW
            startAutoExtractScanForFixed(camera)
        }
    }

    /** Scans for any Nikon camera (service UUID filter) and connects to the first one found. */
    private fun startAutoExtractScanForFixed(camera: PairedCamera) {
        val bleScanner = scanner ?: run {
            host.updateState(ConnectionState.Error("Bluetooth scanner unavailable"))
            return
        }
        host.updateState(ConnectionState.Scanning)
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                result ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !result.isConnectable) return
                val hasNikon = result.scanRecord?.serviceUuids?.any { it.uuid == CameraBleManager.SERVICE_UUID } == true
                if (!hasNikon) return
                try { bleScanner.stopScan(this) } catch (_: Exception) {}
                reconnectScanCallback = null
                Log.d(TAG, "Fixed-identity scan found: ${result.device.address} ${result.device.name}")
                currentDevice = result.device
                savedCamera = null
                connectCurrentDevice()
            }
            override fun onScanFailed(errorCode: Int) {
                reconnectScanCallback = null
                testFixedIdentity = false
                host.updateState(ConnectionState.Error(context.getString(R.string.log_scan_failed, errorCode)))
            }
        }
        reconnectScanCallback = callback
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(CameraBleManager.SERVICE_UUID)).build()
        val settingsScan = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            bleScanner.startScan(listOf(filter), settingsScan, callback)
            scope.launch {
                delay(15_000)
                if (reconnectScanCallback === callback) {
                    try { bleScanner.stopScan(callback) } catch (_: Exception) {}
                    reconnectScanCallback = null
                    testFixedIdentity = false
                    host.log(context.getString(R.string.log_camera_not_in_pairing_mode, camera.name))
                    host.updateState(ConnectionState.Idle)
                }
            }
        } catch (e: SecurityException) {
            testFixedIdentity = false
            host.updateState(ConnectionState.Error("Missing permission: ${e.message}"))
        }
    }

    /**
     * Forget this app's view of a camera's pairing: cancel current work, drop the saved record
     * (including its device id/nonce and the saved classic bond name) and, if the camera's
     * classic Bluetooth device is bonded on this phone, remove that bond. The next pairing with
     * the camera goes through the full fresh flow (BLE handshake + system pairing dialog).
     * Called from the UI when the camera is not in pairing mode or the state is stuck in an error.
     */
    fun resetPairing() {
        scope.launch {
            userDisconnected = true
            teardownActiveSession()
            val targetCamera = savedCamera ?: settings.loadSavedCameras().firstOrNull()
            if (targetCamera != null) {
                removeBondedDevicesForCamera(targetCamera, settings.spoofControllerName())
                host.log(context.getString(R.string.log_reset_pairing_bond_removed, targetCamera.name))
                settings.removeCamera(targetCamera)
                host.refreshSavedCameras()
            } else {
                settings.setFixedDeviceId(null)
                host.log(context.getString(R.string.log_reset_pairing_no_bond, "Nikon"))
            }
            savedCamera = null
            currentDevice = null
            pairingMode = PairingMode.NEW
            userDisconnected = false
            _discoveredCameras.value = emptyList()
            host.updateState(ConnectionState.Idle)
        }
    }

    /**
     * Removes only the app-saved pairing records the user selected (plus the matching system
     * bonds for selected cameras), so it can also simulate a fresh pairing flow without
     * touching records that belong to other cameras. Camera-side records are untouched.
     */
    fun removePairings(selection: PairingDataSelection, activeCameraName: String?) {
        if (selection.isEmpty) return
        val cameras = settings.loadSavedCameras()
        val selectedCameras = cameras.filter { it.name in selection.cameraNames }
        val controllerNames = buildSet {
            selectedCameras.forEach { if (it.controllerName.isNotBlank()) add(it.controllerName) }
            if (selection.removeControllerName) {
                settings.spoofControllerName()?.let { add(it) }
            }
        }
        val removesActive = activeCameraName?.let { it in selection.cameraNames } == true ||
            savedCamera?.name?.let { it in selection.cameraNames } == true
        if (removesActive) {
            userDisconnected = true
            stopRecoveryScan()
            teardownActiveSession()
            pairingScanTimeoutJob?.cancel()
            pairingScanTimeoutJob = null
            pairingScanActive = false
            if (autoExtractActive) {
                autoExtractActive = false
                autoExtractQueue.clear()
                autoExtractOriginalFixedId = null
            }
            savedCamera = null
            currentDevice = null
            adoptedDeviceId = null
            lastAdvertisedDevice = null
            pairingMode = PairingMode.NEW
            controllerName = BleHelpers.DEFAULT_CONTROLLER_NAME
            userDisconnected = false
            _discoveredCameras.value = emptyList()
        }
        if (selectedCameras.isNotEmpty()) {
            removeBondedDevicesForCameras(selectedCameras, controllerNames)
        }
        selectedCameras.forEach { settings.removeCamera(it) }
        if (selection.removeControllerName) settings.clearSpoofControllerName()
        if (selection.removeFixedId) settings.setFixedDeviceId(null)
        if (settings.loadSavedCameras().isEmpty()) {
            // Explicit removal must not be undone by the post-reinstall recovery scan.
            settings.blockAutoRecovery()
        }
        host.refreshSavedCameras()
        host.log(context.getString(R.string.log_pairing_data_removed))
        if (removesActive) host.updateState(ConnectionState.Idle)
    }

    /**
     * After a reinstall the saved-camera list is gone, but the camera still remembers our stable
     * controller identity and the system still holds its classic bond. Scan for a camera that
     * advertises our stable device ID and reconnect with that identity, so neither side needs
     * its pairing record deleted.
     */
    fun startRecoveryScan() {
        if (settings.isAutoRecoveryBlocked()) return
        if (settings.loadSavedCameras().isNotEmpty()) return
        if (host.currentState() != ConnectionState.Idle) return
        if (recoveryScanCallback != null) return
        val bleScanner = scanner ?: return
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled) return
        val stable = stableIdentity
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                result ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !result.isConnectable) return
                val advertised = BleHelpers.extractAdvertisedDeviceId(result.scanRecord) ?: return
                if (advertised != stable.device) return
                val name = result.device.name ?: result.scanRecord?.deviceName
                if (name.isNullOrBlank()) return
                val bond = try {
                    adapter.bondedDevices?.firstOrNull { device ->
                        BleHelpers.namesMatch(device.name, name) ||
                            BleHelpers.namesMatch(device.name, stable.controllerName)
                    }
                } catch (e: SecurityException) {
                    Log.w(TAG, "Recovery scan: cannot read bonded devices: ${e.message}")
                    null
                }
                if (bond == null) {
                    // Without the classic bond the camera still needs the system pairing step;
                    // leave it to the explicit Pair flow instead of half-restoring it here.
                    return
                }
                try { bleScanner.stopScan(this) } catch (_: Exception) {}
                if (recoveryScanCallback === this) recoveryScanCallback = null
                recoveryScanTimeoutJob?.cancel()
                recoveryScanTimeoutJob = null
                onRecoveredCameraFound(name, result.device, stable, bond)
            }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "Recovery scan failed: $errorCode")
                if (recoveryScanCallback === this) recoveryScanCallback = null
                recoveryScanTimeoutJob?.cancel()
                recoveryScanTimeoutJob = null
                if (host.currentState() == ConnectionState.Reconnecting) {
                    host.updateState(ConnectionState.Idle)
                }
            }
        }
        recoveryScanCallback = callback
        host.updateState(ConnectionState.Reconnecting)
        host.log(context.getString(R.string.log_recovery_scanning))
        try {
            val filter = ScanFilter.Builder()
                .setManufacturerData(0x0399, byteArrayOf(0), byteArrayOf(0))
                .build()
            val scanSettings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
                .build()
            bleScanner.startScan(listOf(filter), scanSettings, callback)
        } catch (e: SecurityException) {
            recoveryScanCallback = null
            host.updateState(ConnectionState.Idle)
            return
        } catch (e: Exception) {
            Log.w(TAG, "Recovery scan start failed: ${e.message}")
            recoveryScanCallback = null
            host.updateState(ConnectionState.Idle)
            return
        }
        recoveryScanTimeoutJob = scope.launch {
            delay(RECOVERY_SCAN_TIMEOUT_MS)
            if (recoveryScanCallback === callback) {
                try { bleScanner.stopScan(callback) } catch (_: Exception) {}
                recoveryScanCallback = null
                if (host.currentState() == ConnectionState.Reconnecting) {
                    host.updateState(ConnectionState.Idle)
                    host.log(context.getString(R.string.log_recovery_not_found))
                }
            }
        }
    }

    private fun stopRecoveryScan() {
        recoveryScanTimeoutJob?.cancel()
        recoveryScanTimeoutJob = null
        val callback = recoveryScanCallback ?: return
        recoveryScanCallback = null
        try { scanner?.stopScan(callback) } catch (_: Exception) {}
    }

    private fun onRecoveredCameraFound(
        name: String,
        device: BluetoothDevice,
        stable: ControllerIdentity,
        bond: BluetoothDevice
    ) {
        scope.launch {
            Log.d(TAG, "Recovered paired camera '$name' at ${device.address}, bond=${bond.address}")
            userDisconnected = false
            geoRejectRetryCount = 0
            teardownActiveSession()
            testFixedIdentity = false
            pairingMode = PairingMode.RECONNECT
            ensureSpoofName()
            val recoveredControllerName = settings.spoofControllerName() ?: stable.controllerName
            val camera = PairedCamera(
                name = name,
                address = device.address,
                addressType = device.type,
                device = stable.device,
                nonce = stable.nonce,
                controllerName = recoveredControllerName,
                classicAddress = bond.address
            )
            savedCamera = camera
            settings.saveCamera(camera)
            host.refreshSavedCameras()
            adoptedDeviceId = null
            reconnectRetryCount = 0
            discoverRetryCount = 0
            stage1RetryCount = 0
            classicDiscoveryRetryCount = 0
            classicBondedAddress = bond.address
            classicBondComplete = true
            classicDevice = bond
            controllerName = recoveredControllerName
            currentDevice = device
            host.log(context.getString(R.string.log_recovery_found, name))
            connectCurrentDevice()
        }
    }

    /**
     * Finds the classic Bluetooth bond of the camera's classic address (remembered in the
     * saved camera after a successful pairing). The camera keeps its own advertised name
     * (e.g. "Mock_Camera_0001") in the system's bond list - it does NOT rename itself to our
     * controller name, so matching by name picked up nothing and the handshake never
     * finished after a real bond. Bonds on other devices are never matched here.
     */
    private fun findOwnBondedClassicDevice(camera: PairedCamera): BluetoothDevice? {
        val adapter = bluetoothAdapter ?: return null
        val address = camera.classicAddress?.takeIf { it.isNotBlank() } ?: return null
        val bleAddress = currentDevice?.address
        return adapter.bondedDevices?.firstOrNull { it.address == address && it.address != bleAddress }
    }

    private fun removeBondedDevicesForCamera(camera: PairedCamera, ownControllerName: String?) {
        removeBondedDevicesForCameras(
            listOf(camera),
            buildSet { if (!ownControllerName.isNullOrBlank()) add(ownControllerName) }
        )
    }

    private fun removeBondedDevicesForCameras(
        cameras: List<PairedCamera>,
        controllerNames: Set<String>
    ) {
        val adapter = bluetoothAdapter ?: return
        val addresses = cameras.mapNotNull {
            it.classicAddress?.takeIf { address -> address.isNotBlank() }
        }.toSet()
        val names = buildSet {
            cameras.forEach { if (it.name.isNotBlank()) add(it.name) }
            controllerNames.forEach { if (it.isNotBlank()) add(it) }
        }
        val stale = try {
            adapter.bondedDevices?.filter { device ->
                device.address in addresses || names.any { BleHelpers.namesMatch(device.name, it) }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot read bonded devices: ${e.message}")
            null
        } ?: return
        for (d in stale) {
            val removed = removeBondCompat(d)
            Log.d(TAG, "Removed bond ${d.address} name=${d.name} -> $removed")
        }
    }

    /** Writes a GEO payload through the active BLE connection (used by the service). */
    fun writeGeo(payload: ByteArray) {
        if (bleManager == null) return
        // The BLE manager serializes writes, but keep at most one GEO queued: the freshest fix
        // always wins when the link is busy with a TIME write or a previous GEO.
        pendingGeoAfterWrite = payload
        pumpGeoWrite()
    }

    private fun pumpGeoWrite() {
        if (geoWriteInFlight) return
        val payload = pendingGeoAfterWrite ?: return
        pendingGeoAfterWrite = null
        val manager = bleManager ?: return
        geoWriteInFlight = true
        manager.writeGeo(payload)
    }

    /** Push the phone clock to the camera (TIME characteristic). */
    fun writeTime(syncLocation: Boolean) {
        if (bleManager == null) {
            pendingTimeSync = true
            return
        }
        val now = java.time.ZonedDateTime.now()
        val timePayload = TimePayloadGenerator.build(now)
        bleManager?.writeTime(timePayload)
        if (syncLocation) {
            host.provideLocationForSync()?.let { loc ->
                writeGeo(
                    GeoPayloadGenerator.build(
                        latitude = loc.latitude,
                        longitude = loc.longitude,
                        altitude = loc.altitude,
                        timestamp = now
                    )
                )
            }
        }
        host.log(context.getString(R.string.log_time_synced))
    }

    fun selectDiscoveredCamera(camera: DiscoveredCamera) {
        scope.launch {
            Log.d(TAG, "selectDiscoveredCamera: ${camera.name} [${camera.address}]")
            userDisconnected = false
            geoRejectRetryCount = 0
            // Tear down any in-flight session first so a late callback from the old link cannot
            // reuse the new mode/target.
            teardownActiveSession()
            stopScan()
            testFixedIdentity = false
            pairingMode = PairingMode.NEW
            savedCamera = null
            reconnectRetryCount = 0
            discoverRetryCount = 0
            ensureSpoofName()
            val advertised = camera.manufacturerData?.let { BleHelpers.extractAdvertisedDeviceId(it) }
            val fixedDevice = settings.fixedDeviceId()
            if (advertised != null && fixedDevice != null && advertised != fixedDevice) {
                // The fixed identity no longer matches what the camera advertises (e.g. the
                // camera was re-paired with another device). Clear it so the auto-extraction
                // below can recover the correct identity instead of failing with status 133.
                host.log(
                    context.getString(
                        R.string.log_fixed_id_mismatch_reextract,
                        advertised,
                        fixedDevice
                    )
                )
                settings.setFixedDeviceId(null)
            }
            if (advertised != null && settings.fixedDeviceId() == null) {
                // The camera already has a pairing record (it advertises the device ID it
                // expects). Try pairing with that advertised ID directly instead of silently
                // running a long SnapBridge seed search; if the camera still holds an old
                // record it will reject the handshake and the user can recover explicitly.
                host.log(context.getString(R.string.log_paired_record_adopt, advertised))
            }
            adoptedDeviceId = advertised
            currentDevice = remoteDevice(camera.address)
            controllerName = settings.spoofControllerName() ?: BleHelpers.DEFAULT_CONTROLLER_NAME
            connectCurrentDevice()
        }
    }

    /**
     * Reconnect to a camera that is known to be advertising right now at [address] (found by
     * the power-on availability scan). Skips the reconnect scan and connects directly.
     */
    fun connectToAdvertisedCamera(camera: PairedCamera, address: String, advertisedId: Long? = null) {
        val device = remoteDevice(address) ?: run {
            connectToSavedCamera(camera)
            return
        }
        scope.launch {
            Log.d(TAG, "connectToAdvertisedCamera: ${camera.name} [$address] advertisedId=$advertisedId")
            userDisconnected = false
            geoRejectRetryCount = 0
            teardownActiveSession()
            testFixedIdentity = false
            pairingMode = PairingMode.RECONNECT
            var target = camera.copy(address = address)
            // The camera advertises the device ID it expects. Adopt it when we have no fixed
            // identity of our own, so switching between SnapBridge and this app keeps working.
            if (advertisedId != null && settings.fixedDeviceId() == null && advertisedId != target.device) {
                Log.d(
                    TAG,
                    "Adopting advertised device ID 0x%08X (saved was 0x%08X)".format(advertisedId, target.device)
                )
                host.log(context.getString(R.string.log_device_id_mismatch_adopt, target.device, advertisedId))
                target = target.copy(device = advertisedId)
                settings.saveCamera(target)
                host.refreshSavedCameras()
            }
            savedCamera = target
            adoptedDeviceId = advertisedId
            reconnectRetryCount = 0
            discoverRetryCount = 0
            stage1RetryCount = 0
            classicDiscoveryRetryCount = 0
            ensureSpoofName()
            controllerName = camera.controllerName.ifBlank {
                settings.spoofControllerName() ?: BleHelpers.DEFAULT_CONTROLLER_NAME
            }
            currentDevice = device
            connectCurrentDevice()
        }
    }

    fun connectToSavedCamera(camera: PairedCamera) {
        scope.launch {
            Log.d(TAG, "connectToSavedCamera: ${camera.name} [${camera.address}]")
            userDisconnected = false
            geoRejectRetryCount = 0
            teardownActiveSession()
            testFixedIdentity = false
            pairingMode = PairingMode.RECONNECT
            savedCamera = camera
            adoptedDeviceId = null
            reconnectRetryCount = 0
            discoverRetryCount = 0
            stage1RetryCount = 0
            classicDiscoveryRetryCount = 0
            ensureSpoofName()
            controllerName = camera.controllerName.ifBlank {
                settings.spoofControllerName() ?: BleHelpers.DEFAULT_CONTROLLER_NAME
            }
            // The camera changes its BLE (random) address between sessions. Scan for the
            // current advertisement by name before connecting; if the scan fails, fall
            // back to the saved address.
            startReconnectScan(camera)
        }
    }

    /**
     * Automatically recover the SnapBridge DeviceID that the camera has stored.
     *
     * SnapBridge seeds its 8-byte DeviceID with `new Random(System.currentTimeMillis())`
     * at first launch (see SnapBridgeIdSolver). The camera advertises the first 4 bytes,
     * which lets us invert the LCG and enumerate all possible seed timestamps. We then
     * connect to the camera with each candidate identity until the camera accepts one.
     */
    fun startAutoExtract(camera: PairedCamera) {
        scope.launch {
            teardownActiveSession()
            if (autoExtractActive) {
                host.log(context.getString(R.string.log_autoextract_in_progress))
                return@launch
            }
            userDisconnected = false
            val installTime = snapBridgeInstallTime()
            if (installTime == null) {
                host.log(context.getString(R.string.log_snapbridge_not_found_cannot_extract, SNAPBRIDGE_PACKAGE))
                host.updateState(ConnectionState.Error(context.getString(R.string.error_snapbridge_not_installed)))
                return@launch
            }
            autoExtractCamera = camera
            autoExtractActive = true
            autoExtractQueue.clear()
            host.log(context.getString(R.string.log_snapbridge_install_time_scanning, BleHelpers.formatTimestamp(installTime)))
            scanForAutoExtract(camera)
        }
    }

    /** SnapBridge install time (milliseconds), or null if SnapBridge is not installed. */
    private fun snapBridgeInstallTime(): Long? = try {
        context.packageManager.getPackageInfo(SNAPBRIDGE_PACKAGE, 0).firstInstallTime
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    private fun scanForAutoExtract(camera: PairedCamera) {
        val bleScanner = scanner
        if (bleScanner == null) {
            host.log(context.getString(R.string.log_bluetooth_scanner_unavailable))
            autoExtractActive = false
            return
        }
        host.updateState(ConnectionState.Scanning)
        pairingScanTimeoutJob?.cancel()
        pairingScanTimeoutJob = null
        screenModeSwitchJob?.cancel()
        screenModeSwitchJob = null
        activeReconnectScanConfig = null
        reconnectScanCycleJob?.cancel()
        reconnectScanCycleJob = null
        autoExtractTimeoutJob?.cancel()
        autoExtractTimeoutJob = null
        try { bleScanner.stopScan(scanCallback) } catch (_: Exception) {}
        reconnectScanCallback?.let { try { bleScanner.stopScan(it) } catch (_: Exception) {} }
        reconnectScanCallback = null
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                result ?: return
                val name = result.device.name ?: result.scanRecord?.deviceName
                val advertised = BleHelpers.extractAdvertisedDeviceId(result.scanRecord)
                if (advertised == null ||
                    !BleHelpers.matchesSavedCamera(name, advertised, camera, settings.fixedDeviceId())
                ) {
                    return
                }
                Log.d(TAG, "Auto-extract scan found: ${result.device.address} name=$name advertised=$advertised")
                autoExtractTimeoutJob?.cancel()
                autoExtractTimeoutJob = null
                try { bleScanner.stopScan(this) } catch (_: Exception) {}
                reconnectScanCallback = null
                onAutoExtractCameraFound(
                    camera = camera.copy(address = result.device.address),
                    advertisedDevice = advertised
                )
            }

            override fun onScanFailed(errorCode: Int) {
                autoExtractTimeoutJob?.cancel()
                autoExtractTimeoutJob = null
                reconnectScanCallback = null
                autoExtractActive = false
                val message = BleHelpers.formatScanFailure(context, errorCode)
                Log.w(TAG, "Auto-extract scan failed: $errorCode ($message)")
                host.log(message)
                host.updateState(
                    ConnectionState.Error(
                        reason = message,
                        suggestBluetoothSettings = BleHelpers.scanFailureSuggestsBluetoothReset(errorCode)
                    )
                )
            }
        }
        reconnectScanCallback = callback
        // Filter on Nikon manufacturer ID 0x0399 with BALANCED mode to avoid exhausting
        // Android 17's per-app BLE scan allowance (unfiltered LOW_LATENCY is most costly).
        val filter = ScanFilter.Builder()
            .setManufacturerData(0x0399, byteArrayOf(0), byteArrayOf(0))
            .build()
        val scanSettings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
            .build()
        try {
            bleScanner.startScan(listOf(filter), scanSettings, callback)
            autoExtractTimeoutJob = scope.launch {
                delay(30_000)
                if (autoExtractActive && reconnectScanCallback === callback) {
                    try { bleScanner.stopScan(callback) } catch (_: Exception) {}
                    reconnectScanCallback = null
                    autoExtractActive = false
                    host.log(context.getString(R.string.log_autoextract_no_advertisement))
                    host.updateState(ConnectionState.Idle)
                }
            }
        } catch (e: SecurityException) {
            reconnectScanCallback = null
            host.log(context.getString(R.string.log_autoextract_missing_bt_permission))
            autoExtractActive = false
            host.updateState(ConnectionState.Error(context.getString(R.string.error_missing_bt_permission)))
        } catch (e: Exception) {
            reconnectScanCallback = null
            host.log(context.getString(R.string.log_autoextract_scan_start_failed, e.message))
            autoExtractActive = false
        }
    }

    private fun onAutoExtractCameraFound(camera: PairedCamera, advertisedDevice: Long) {
        autoExtractTimeoutJob?.cancel()
        autoExtractTimeoutJob = null
        autoExtractAdvanceJob?.cancel()
        autoExtractAdvanceJob = null
        autoExtractQueue.clear()
        autoExtractActive = true
        val installTime = snapBridgeInstallTime()
        if (installTime == null) {
            autoExtractActive = false
            autoExtractOriginalFixedId = null
            host.log(
                context.getString(R.string.log_snapbridge_not_found_install_first, SNAPBRIDGE_PACKAGE)
            )
            host.updateState(
                ConnectionState.Error(
                    context.getString(R.string.error_snapbridge_not_installed)
                )
            )
            return
        }
        // Remember the previous fixed ID so we can restore it if every candidate is rejected.
        autoExtractOriginalFixedId = settings.fixedDeviceIdRaw()
        val now = System.currentTimeMillis()
        host.log(context.getString(R.string.log_camera_advertises_id_solving, advertisedDevice))
        val candidates = BleHelpers.prioritizeAutoExtractCandidates(
            SnapBridgeIdSolver.candidatesFor(advertisedDevice, installTime, now),
            windowStartMs = installTime,
            windowEndMs = now
        )
        if (candidates.isEmpty()) {
            host.log(context.getString(R.string.log_no_candidates_try_alltime))
            val allTimeStart = 1_420_070_400_000L
            val all = BleHelpers.prioritizeAutoExtractCandidates(
                SnapBridgeIdSolver.candidatesFor(advertisedDevice, allTimeStart, now),
                windowStartMs = installTime,
                windowEndMs = now
            )
            if (all.isEmpty()) {
                host.log(context.getString(R.string.log_no_candidates_failed))
                autoExtractActive = false
                autoExtractOriginalFixedId = null
                host.updateState(ConnectionState.Error(context.getString(R.string.error_no_candidate_device_id)))
                return
            }
            host.log(context.getString(R.string.log_alltime_candidates_count, all.size))
            autoExtractQueue.addAll(all)
        } else {
            host.log(context.getString(R.string.log_candidates_found, candidates.size))
            autoExtractQueue.addAll(candidates)
        }
        autoExtractCamera = camera
        currentDevice = remoteDevice(camera.address)
        savedCamera = camera
        testNextAutoExtractCandidate()
    }

    /** Drop the current auto-extract candidate link and try the next candidate shortly. */
    private fun scheduleNextAutoExtractCandidate(
        delayMs: Long = 1_500L,
        logMessage: String? = null
    ) {
        if (autoExtractAdvanceJob?.isActive == true) return
        bleManager?.close()
        bleManager = null
        pairingStep = 0
        subscriptionPhase = false
        reconnectRetryCount = 0
        discoverRetryCount = 0
        host.onSessionDisconnected()
        if (logMessage != null) host.log(logMessage)
        reconnectDelayJob?.cancel()
        autoExtractAdvanceJob = scope.launch {
            delay(delayMs)
            if (autoExtractActive && !userDisconnected) testNextAutoExtractCandidate()
        }
    }

    private fun testNextAutoExtractCandidate() {
        autoExtractAdvanceJob?.cancel()
        autoExtractAdvanceJob = null
        val candidate = autoExtractQueue.removeFirstOrNull()
        val camera = autoExtractCamera
        if (candidate == null || camera == null) {
            autoExtractActive = false
            // Restore the previous identity so a failed extraction does not leave a
            // wrong fixed ID behind that would break future connections.
            settings.setFixedDeviceId(autoExtractOriginalFixedId)
            autoExtractOriginalFixedId = null
            host.log(context.getString(R.string.log_all_candidates_rejected))
            host.updateState(ConnectionState.Idle)
            return
        }
        host.log(context.getString(R.string.log_testing_candidate, candidate.fixedIdentityHex, BleHelpers.formatTimestamp(candidate.seed)))
        settings.setFixedDeviceId(candidate.deviceIdHex)
        pairingMode = PairingMode.RECONNECT
        savedCamera = camera
        adoptedDeviceId = null
        controllerName = settings.spoofControllerName() ?: BleHelpers.DEFAULT_CONTROLLER_NAME
        currentDevice = remoteDevice(camera.address)
        connectCurrentDevice()
    }

    @SuppressLint("MissingPermission")
    private fun startReconnectScan(camera: PairedCamera, screenOnOverride: Boolean? = null) {
        screenModeSwitchJob?.cancel()
        screenModeSwitchJob = null
        val bleScanner = scanner
        if (bleScanner == null) {
            Log.e(TAG, "BluetoothLeScanner is null, cannot start reconnect scan")
            currentDevice = remoteDevice(camera.address)
            connectCurrentDevice()
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            Log.w(TAG, "Bluetooth is off/unavailable; cannot scan for saved camera")
            host.log(context.getString(R.string.log_bluetooth_off))
            host.updateState(ConnectionState.Error(context.getString(R.string.error_bluetooth_off)))
            return
        }
        host.updateState(ConnectionState.Connecting)
        host.log(context.getString(R.string.log_scanning_saved_camera))
        reconnectScanCycleJob?.cancel()
        reconnectScanCycleJob = null
        reconnectScanCallback?.let { try { bleScanner.stopScan(it) } catch (_: Exception) {} }

        lastAdvertisedDevice = null
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                result ?: return
                // Extended advertisements can arrive as non-connectable instances; only the
                // connectable one can be used for a GATT connection.
                // Prefer connectable advertisers (legacy reports are connectable by default).
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !result.isConnectable) return

                val name = result.device.name ?: result.scanRecord?.deviceName
                val advertised = BleHelpers.extractAdvertisedDeviceId(result.scanRecord)
                if (!BleHelpers.matchesSavedCamera(name, advertised, camera, settings.fixedDeviceId())) {
                    return
                }

                Log.d(
                    TAG,
                    "Reconnect scan candidate: ${result.device.address} name=$name rssi=${result.rssi} " +
                        "manufacturer=[${BleHelpers.formatManufacturerData(result.scanRecord)}]"
                )

                if (advertised != null) {
                    // The camera advertises the device ID it expects when a pairing record
                    // exists. Adopting it makes the camera treat this app as that device,
                    // so switching between SnapBridge and this app needs no record deletion.
                    val isNewAdvertised = advertised != lastAdvertisedDevice
                    if (isNewAdvertised) {
                        lastAdvertisedDevice = advertised
                        host.log(
                            context.getString(
                                R.string.log_camera_found_expects_id,
                                advertised,
                                result.device.address,
                                result.rssi
                            )
                        )
                    }
                    val fixedId = settings.fixedDeviceId()
                    if (fixedId != null) {
                        if (isNewAdvertised && advertised != fixedId) {
                            host.log(
                                context.getString(
                                    R.string.log_fixed_id_mismatch_reconnect_hint,
                                    advertised,
                                    fixedId
                                )
                            )
                        }
                        Log.d(TAG, "Fixed device ID configured, ignoring advertised ID $advertised")
                    } else if (advertised != camera.device) {
                        Log.d(
                            TAG,
                            "Adopting advertised device ID 0x%08X (saved was 0x%08X)".format(advertised, camera.device)
                        )
                        host.log(
                            context.getString(
                                R.string.log_device_id_mismatch_adopt,
                                camera.device,
                                advertised
                            )
                        )
                        val adopted = camera.copy(device = advertised)
                        settings.saveCamera(adopted)
                        host.refreshSavedCameras()
                        savedCamera = adopted
                    }
                }

                reconnectRetryCount = 0
                Log.d(TAG, "Reconnect scan found current BLE address: ${result.device.address} (saved was ${camera.address})")
                screenModeSwitchJob?.cancel()
                screenModeSwitchJob = null
                activeReconnectScanConfig = null
                reconnectScanCycleJob?.cancel()
                reconnectScanCycleJob = null
                reconnectScanCallback?.let { try { bleScanner.stopScan(it) } catch (_: Exception) {} }
                reconnectScanCallback = null
                // Update the persisted address so next time we can try directly first.
                val updated = (savedCamera ?: camera).copy(address = result.device.address)
                settings.saveCamera(updated)
                host.refreshSavedCameras()
                savedCamera = updated
                currentDevice = result.device
                connectCurrentDevice()
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>?) {
                results?.forEach { onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES, it) }
            }

            override fun onScanFailed(errorCode: Int) {
                screenModeSwitchJob?.cancel()
                screenModeSwitchJob = null
                activeReconnectScanConfig = null
                reconnectScanCycleJob?.cancel()
                reconnectScanCycleJob = null
                reconnectScanCallback = null
                val message = BleHelpers.formatScanFailure(context, errorCode)
                Log.w(TAG, "Reconnect scan failed: errorCode=$errorCode ($message)")
                host.log(message)
                if (BleHelpers.scanFailureShouldAbortReconnectRetry(errorCode)) {
                    host.updateState(
                        ConnectionState.Error(
                            reason = message,
                            suggestBluetoothSettings = BleHelpers.scanFailureSuggestsBluetoothReset(errorCode)
                        )
                    )
                    return
                }
                currentDevice = remoteDevice(camera.address)
                connectCurrentDevice()
            }
        }
        reconnectScanCallback = callback
        val isScreenOn = screenOnOverride ?: (powerManager?.isInteractive != false)
        val scanConfig = computeReconnectScanConfig(isScreenOn)
        val scanSettings = ScanSettings.Builder()
            .setScanMode(scanConfig.scanMode)
            // Keep full BLE 5 extended-advertisement results (the camera's name may only be
            // in the extended part).
            .setLegacy(false)
            .apply {
                if (scanConfig.reportDelayMillis > 0L) {
                    setReportDelay(scanConfig.reportDelayMillis)
                }
            }
            .build()
        activeReconnectScanConfig = scanConfig
        Log.d(
            TAG,
            "Starting reconnect scan: screenOn=$isScreenOn mode=${scanConfig.scanMode} " +
                "reportDelayMs=${scanConfig.reportDelayMillis}"
        )
        try {
            // No service-UUID filter: the camera uses a fresh random BLE address between
            // sessions and may not always include the service UUID in its advertisement.
            // We filter on anything Nikon so we're allowed to scan while the screen is off.
            // We then match the advertised name in the callback to find this camera.
            val filter = ScanFilter.Builder()
                .setManufacturerData(
                    0x0399,
                    byteArrayOf(0),
                    byteArrayOf(0)
                )
                .build()
            bleScanner.startScan(listOf(filter), scanSettings, callback)
            // A manual "connect now" must not scan forever: give up after a short window and
            // hand control back to the low-power power-on watcher via the Error -> waiting path.
            reconnectScanCycleJob = scope.launch {
                delay(MANUAL_CONNECT_SCAN_TIMEOUT_MS)
                if (reconnectScanCallback === callback) {
                    reconnectScanCallback = null
                    try {
                        bleScanner.stopScan(callback)
                    } catch (_: Exception) {
                    }
                    if (!userDisconnected) {
                        host.updateState(ConnectionState.Error(context.getString(R.string.error_camera_not_found)))
                    }
                }
            }
        } catch (e: SecurityException) {
            reconnectScanCallback = null
            activeReconnectScanConfig = null
            host.updateState(ConnectionState.Error("Missing permission: ${e.message}"))
        } catch (e: Exception) {
            reconnectScanCallback = null
            activeReconnectScanConfig = null
            Log.w(TAG, "Reconnect scan start failed: ${e.message}", e)
            currentDevice = remoteDevice(camera.address)
            connectCurrentDevice()
        }
    }

    private fun computeReconnectScanConfig(isScreenOn: Boolean): BleHelpers.ReconnectScanConfig {
        val batchSupported = try {
            bluetoothAdapter?.isOffloadedScanBatchingSupported == true
        } catch (_: Exception) {
            false
        }
        return BleHelpers.reconnectScanConfigFor(
            sdkInt = Build.VERSION.SDK_INT,
            isScreenOn = isScreenOn,
            batchSupported = batchSupported
        )
    }

    private fun scheduleReconnectScanModeUpdate(isScreenOn: Boolean) {
        screenModeSwitchJob?.cancel()
        screenModeSwitchJob = scope.launch {
            delay(SCREEN_MODE_SWITCH_DEBOUNCE_MS)
            if (reconnectScanCallback == null || autoExtractActive || userDisconnected) {
                return@launch
            }
            val target = savedCamera ?: return@launch
            val desired = computeReconnectScanConfig(isScreenOn)
            if (desired == activeReconnectScanConfig) {
                return@launch
            }
            Log.d(
                TAG,
                "Screen state changed (isScreenOn=$isScreenOn); restarting reconnect scan " +
                    "with mode=${desired.scanMode} reportDelayMs=${desired.reportDelayMillis}"
            )
            startReconnectScan(target, screenOnOverride = isScreenOn)
        }
    }

    /** Tears down the session (BLE, scans, timers); the service keeps its own cleanup. */
    fun disconnect() {
        userDisconnected = true
        autonomousRepairingInProgress = false
        geoRejectRetryCount = 0
        autoExtractTimeoutJob?.cancel()
        autoExtractTimeoutJob = null
        autoExtractAdvanceJob?.cancel()
        autoExtractAdvanceJob = null
        screenModeSwitchJob?.cancel()
        screenModeSwitchJob = null
        activeReconnectScanConfig = null
        stopRecoveryScan()
        if (autoExtractActive) {
            autoExtractActive = false
            autoExtractQueue.clear()
            settings.setFixedDeviceId(autoExtractOriginalFixedId)
            autoExtractOriginalFixedId = null
        }
        idWriteTimeoutJob?.cancel()
        handshakeJob?.cancel()
        bondingTimeoutJob?.cancel()
        cancelBondPolling()
        reconnectDelayJob?.cancel()
        reconnectScanCycleJob?.cancel()
        reconnectScanCycleJob = null
        reconnectScanCallback?.let { try { scanner?.stopScan(it) } catch (_: Exception) {} }
        reconnectScanCallback = null
        stopClassicDiscovery()
        stopScan()
        pendingTimeSync = false
        pendingStage1Write = 0
        pendingStage3Write = 0
        pendingIdWrite = 0
        geoWriteInFlight = false
        pendingGeoAfterWrite = null
        bleManager?.disconnect()
        bleManager?.close()
        bleManager = null
        currentDevice = null
        currentStage1 = null
        pairingStep = 0
        gattReadyForAttempt = false
        reBondAfterRemoval = false
        classicBondedAddress = null
        classicBondComplete = false
    }

    /**
     * Cancels whatever the session is doing (handshake, bond flow, pending reconnect, BLE link)
     * without marking the user as disconnected. Called before starting a new user-initiated
     * operation so stale timers/callbacks cannot interleave with it.
     */
    private fun teardownActiveSession() {
        handshakeJob?.cancel()
        autoExtractTimeoutJob?.cancel()
        autoExtractTimeoutJob = null
        autoExtractAdvanceJob?.cancel()
        autoExtractAdvanceJob = null
        screenModeSwitchJob?.cancel()
        screenModeSwitchJob = null
        activeReconnectScanConfig = null
        autonomousRepairingInProgress = false
        idWriteTimeoutJob?.cancel()
        bondingTimeoutJob?.cancel()
        cancelBondPolling()
        stopRecoveryScan()
        reconnectDelayJob?.cancel()
        reconnectScanCycleJob?.cancel()
        reconnectScanCycleJob = null
        pairingScanTimeoutJob?.cancel()
        pairingScanTimeoutJob = null
        pairingScanActive = false
        discoveryRestartJob?.cancel()
        reconnectScanCallback?.let { try { scanner?.stopScan(it) } catch (_: Exception) {} }
        reconnectScanCallback = null
        stopClassicDiscovery()
        // Stop the BLE scan from the pairing dialog too; a new scan will be started if needed.
        try { scanner?.stopScan(scanCallback) } catch (_: Exception) {}
        geoWriteInFlight = false
        pendingGeoAfterWrite = null
        bleManager?.disconnect()
        bleManager?.close()
        bleManager = null
        isAwaitingBond = false
        reBondAfterRemoval = false
        classicDevice = null
        classicBondedAddress = null
        classicBondComplete = false
        pairingStep = 0
        subscriptionPhase = false
        gattReadyForAttempt = false
        currentStage1 = null
        pendingStage1Write = 0
        pendingStage3Write = 0
        pendingIdWrite = 0
    }

    private fun remoteDevice(address: String): BluetoothDevice? = bluetoothAdapter?.getRemoteDevice(address)

    // -------------------------------------------------------------------------
    // BLE callbacks
    // -------------------------------------------------------------------------

    override fun onEvent(event: BleEvent) {
        scope.launch {
            when (event) {
                is BleEvent.Connected -> {
                    Log.d(TAG, "onEvent: Connected")
                    if (isAutomaticReconnect()) {
                        host.updateState(ConnectionState.Reconnecting)
                    } else {
                        host.updateState(ConnectionState.Discovering)
                    }
                }
                is BleEvent.ServicesDiscovered -> {
                    Log.d(TAG, "onEvent: ServicesDiscovered")
                    discoverRetryCount = 0
                    gattReadyForAttempt = true
                    subscriptionPhase = true
                    bleManager?.prepare()
                }
                is BleEvent.SubscriptionsEnabled -> {
                    Log.d(TAG, "onEvent: SubscriptionsEnabled")
                    subscriptionPhase = false
                    // Automatic reconnects still run the auth handshake, but the user should not
                    // see "Pairing" every time their camera switches on.
                    if (isAutomaticReconnect()) {
                        host.updateState(ConnectionState.Reconnecting)
                    } else {
                        host.updateState(ConnectionState.Pairing)
                    }
                    beginHandshake()
                    bleManager?.readCameraInfo()
                }
                is BleEvent.CameraInfoRead -> {
                    Log.d(TAG, "onEvent: CameraInfo ${event.info}")
                    host.onCameraInfo(event.info.copy(serial = lastSerial ?: event.info.serial))
                }

                is BleEvent.MtuChanged -> {
                    Log.d(TAG, "onEvent: MtuChanged mtu=${event.mtu}")
                    host.log(context.getString(R.string.log_mtu_set, event.mtu))
                }
                is BleEvent.PairIndication -> {
                    Log.d(TAG, "onEvent: PairIndication ${event.data.size} bytes")
                    handlePairIndication(event.data)
                }
                is BleEvent.Not1Notification -> {
                    Log.d(TAG, "onEvent: Not1Notification ${event.data.size} bytes")
                    handleNot1Notification(event.data)
                }
                is BleEvent.WriteDone -> {
                    Log.d(TAG, "onEvent: WriteDone uuid=${event.uuid} status=${event.status}")
                    handleWriteDone(event.uuid, event.status)
                }
                is BleEvent.Disconnected -> {
                    Log.d(TAG, "onEvent: Disconnected")
                    subscriptionPhase = false
                    geoWriteInFlight = false
                    pendingGeoAfterWrite = null
                    if (autoExtractActive && !userDisconnected) {
                        // Candidate rejected by the camera: move on to the next seed candidate.
                        scheduleNextAutoExtractCandidate(
                            logMessage = context.getString(R.string.log_candidate_disconnected_testing_next)
                        )
                        return@launch
                    } else if (isAwaitingBond) {
                        Log.d(TAG, "Disconnected while waiting for classic bond - keeping state")
                    } else if (reconnectScanCallback != null) {
                        Log.d(TAG, "Disconnected while reconnect scan in flight - keeping state")
                    } else if (!userDisconnected && !autoExtractActive && savedCamera != null &&
                        isSessionEstablished() && !handshakeJustCompleted()
                    ) {
                        scheduleReconnectAfterDrop()
                        return@launch
                    } else if (isHandshakePhaseState() && !gattReadyForAttempt &&
                        !userDisconnected && savedCamera != null &&
                        pairingMode == PairingMode.RECONNECT
                    ) {
                        // The camera was in standby: this attempt woke it, then it closed the
                        // link before GATT was usable. Retry shortly against the now-awake camera.
                        handleStandbyWakeProbe()
                        return@launch
                    } else if (isHandshakePhaseState()) {
                        // The link dropped before the session was usable. Retry once for an
                        // existing pairing, then surface the error instead of hanging.
                        val target = savedCamera
                        if (!userDisconnected && target != null && pairingMode == PairingMode.RECONNECT &&
                            discoverRetryCount < MAX_DISCOVERY_RETRIES
                        ) {
                            discoverRetryCount++
                            host.log(context.getString(R.string.log_camera_disconnected_reconnecting))
                            bleManager?.close()
                            bleManager = null
                            pairingStep = 0
                            subscriptionPhase = false
                            host.onSessionDisconnected()
                            host.onRetryScheduled(HANDSHAKE_RETRY_DELAY_MS)
                            return@launch
                        }
                        host.updateState(ConnectionState.Error(context.getString(R.string.error_camera_disconnected)))
                    } else {
                        host.updateState(ConnectionState.Error(context.getString(R.string.error_camera_disconnected)))
                    }
                    host.onSessionDisconnected()
                }
                is BleEvent.Error -> {
                    Log.e(TAG, "onEvent: Error ${event.message} state=${host.currentState()} isAwaitingBond=$isAwaitingBond reconnectScan=${reconnectScanCallback != null} autoExtract=$autoExtractActive")
                    if (autoExtractActive && !userDisconnected) {
                        if (event.message.startsWith("MTU request failed")) {
                            // A refused MTU exchange is non-fatal; keep testing this candidate.
                            Log.d(TAG, "Ignoring MTU failure during auto-extract: ${event.message}")
                        } else {
                            // Candidate rejected (typically status=19 right after stage 1):
                            // continue with the next candidate instead of starting a reconnect loop.
                            scheduleNextAutoExtractCandidate(
                                logMessage = context.getString(
                                    R.string.log_candidate_error_testing_next,
                                    event.message
                                )
                            )
                            return@launch
                        }
                    } else if (isAwaitingBond) {
                        Log.d(TAG, "Ignoring BLE error while waiting for classic bond: ${event.message}")
                    } else if (event.message.startsWith("Connection state change") &&
                        host.currentState() is ConnectionState.Bonding
                    ) {
                        // BLE dropped during the classic bonding hand-off on a brand-new camera —
                        // expected, since we disconnect GATT to let bonding proceed.
                        Log.d(TAG, "BLE dropped during bonding; waiting for classic bond")
                    } else if (isSupervisionDrop(event.message) &&
                        !userDisconnected && !autoExtractActive &&
                        savedCamera != null && isSessionEstablished() && !handshakeJustCompleted()
                    ) {
                        // The peer closed the link on its own (status=19, GATT_CONN_TERMINATE_PEER_USER).
                        // On API 33+ that arrives as an error status on onConnectionStateChange
                        // rather than a plain Disconnected event, so route it through the same
                        // reconnect path instead of surfacing a fatal error.
                        Log.d(TAG, "Peer terminated established link; reconnecting: ${event.message}")
                        scheduleReconnectAfterDrop()
                    } else if (isSupervisionDrop(event.message) && isHandshakePhaseState() &&
                        !gattReadyForAttempt && !userDisconnected && savedCamera != null &&
                        pairingMode == PairingMode.RECONNECT
                    ) {
                        // A reconnect to a sleeping camera connects (slowly), wakes the camera
                        // and is then closed before GATT is usable. The camera is awake now, so
                        // retry quickly instead of treating this as a failed connection.
                        Log.d(TAG, "Standby wake probe dropped before GATT was ready")
                        handleStandbyWakeProbe()
                    } else if (
                        event.message.contains("Connection state change") &&
                        savedCamera != null &&
                        pairingMode == PairingMode.RECONNECT &&
                        reconnectRetryCount < 2
                    ) {
                        // The camera rejected the connection (usually status=133 because it
                        // expects a different device ID, e.g. SnapBridge's). Let the power-on
                        // watcher find it again: it adopts the advertised device ID automatically.
                        reconnectRetryCount++
                        host.log(
                            context.getString(R.string.log_connection_rejected_rescan, reconnectRetryCount)
                        )
                        bleManager?.close()
                        bleManager = null
                        pairingStep = 0
                        subscriptionPhase = false
                        host.onSessionDisconnected()
                        host.onRetryScheduled(HANDSHAKE_RETRY_DELAY_MS)
                    } else {
                        host.log(context.getString(R.string.log_bluetooth_error, event.message))
                        if (event.message.contains("Connection state change")) {
                            host.log(context.getString(R.string.log_cannot_connect_hint))
                        }
                        host.updateState(ConnectionState.Error(event.message))
                    }
                }
            }
        }
    }

    /** A reconnect to an already paired camera, as opposed to first-time pairing. */
    private fun isAutomaticReconnect(): Boolean =
        pairingMode == PairingMode.RECONNECT && savedCamera != null && !testFixedIdentity

    /** True once the session has handed off to the classic bond / entered Ready. */
    private fun isSessionEstablished(): Boolean =
        pairingStep >= 6 ||
            host.currentState() is ConnectionState.Ready ||
            host.currentState() is ConnectionState.Busy

    private fun isHandshakePhaseState(): Boolean =
        host.currentState() is ConnectionState.Connecting ||
            host.currentState() is ConnectionState.Reconnecting ||
            host.currentState() is ConnectionState.Discovering ||
            host.currentState() is ConnectionState.Pairing

    /**
     * "Connection state change error: status=19" is the peer closing the link (HCI 0x13,
     * remote user terminated) rather than a failed connect. The camera does this when it drops
     * out of its connected screen or after the handshake hand-off.
     */
    private fun isSupervisionDrop(message: String): Boolean =
        message.contains("Connection state change error: status=19")

    /**
     * The camera tears down the GATT link right after the handshake completes; Android
     * delivers that as a disconnect within a few hundred ms of onBonded. Reconnecting then
     * would fight the camera's own hand-off, so short-lived disconnects are ignored.
     */
    private fun handshakeJustCompleted(): Boolean =
        lastBondedAt != 0L && SystemClock.elapsedRealtime() - lastBondedAt < 2_000L

    /**
     * Cleans up a link that dropped before GATT became usable (the camera was in standby and
     * the connection woke it) and asks the service for a short-delay retry.
     */
    private fun handleStandbyWakeProbe() {
        bleManager?.close()
        bleManager = null
        pairingStep = 0
        subscriptionPhase = false
        gattReadyForAttempt = false
        pendingStage1Write = 0
        pendingStage3Write = 0
        pendingIdWrite = 0
        host.onSessionDisconnected()
        host.onStandbyWakeProbe(STANDBY_WAKE_RETRY_MS)
    }

    /**
     * Tears down a dropped link and hands control back to the service, which returns to the
     * low-power "camera switched on" watcher instead of actively scanning and reconnecting.
     */
    private fun scheduleReconnectAfterDrop() {
        val target = savedCamera
        if (target == null) {
            host.onSessionDisconnected()
            host.updateState(ConnectionState.Error(context.getString(R.string.error_camera_disconnected)))
            return
        }
        if (reconnectDelayJob?.isActive == true || reconnectScanCallback != null) {
            Log.d(TAG, "Reconnect already scheduled or in flight; ignoring duplicate disconnect")
            return
        }
        host.log(context.getString(R.string.log_camera_disconnected_reconnecting))
        bleManager?.close()
        bleManager = null
        pairingMode = PairingMode.RECONNECT
        pairingStep = 0
        subscriptionPhase = false
        pendingStage1Write = 0
        pendingStage3Write = 0
        pendingIdWrite = 0
        handshakeJob?.cancel()
        reconnectDelayJob?.cancel()
        host.onSessionDisconnected()
        host.onSessionLost()
    }

    private fun connectCurrentDevice() {
        val device = currentDevice ?: run {
            Log.w(TAG, "connectCurrentDevice: no current device")
            return
        }
        isAwaitingBond = false
        classicBondComplete = classicBondedAddress != null
        classicDevice = classicBondedAddress?.let { remoteDevice(it) }
        screenModeSwitchJob?.cancel()
        screenModeSwitchJob = null
        activeReconnectScanConfig = null
        reconnectScanCycleJob?.cancel()
        reconnectScanCycleJob = null
        reconnectDelayJob?.cancel()
        handshakeJob?.cancel()
        reconnectScanCallback?.let { try { scanner?.stopScan(it) } catch (_: Exception) {} }
        reconnectScanCallback = null
        stage1RetryCount = 0
        gattReadyForAttempt = false
        Log.d(TAG, "connectCurrentDevice: ${device.address} (${device.name ?: "no name"}) bondState=${device.bondState}")
        host.updateState(ConnectionState.Connecting)
        bleManager?.close()
        bleManager = CameraBleManager(context, this).also { it.connect(device) }
    }

    private fun beginHandshake() {
        // SnapBridge authenticates first (stage 1-4); the controller name is written to
        // the ID characteristic only AFTER the handshake succeeds (see writeControllerId).
        // Writing it earlier makes the camera reject the write with status=128.
        sendStage1()
    }

    private fun sendStage1() {
        Log.d(TAG, "sendStage1: generating stage 1 (mode=$pairingMode)")
        // Priority: manually fixed ID > camera-advertised ID > saved ID > stable identity.
        // Pass the full identity (device + nonce) so a SnapBridge-compatible 16-hex-digit
        // fixed ID is honored end to end; the camera rejects writes otherwise.
        val fixedIdentity = settings.fixedIdentity()
        val stable = stableIdentity
        val saved = savedCamera
        val deviceOverride = fixedIdentity?.device ?: adoptedDeviceId ?: saved?.device ?: stable.device
        val nonceOverride = fixedIdentity?.nonce ?: when {
            // A saved record carries its own device+nonce (including old random identities).
            saved != null && deviceOverride == saved.device -> null
            // Our stable identity is recoverable after a reinstall, so reuse its nonce too.
            deviceOverride == stable.device -> stable.nonce
            else -> null
        }
        currentStage1 = pairingEngine.createStage1(
            saved,
            deviceOverride = deviceOverride,
            nonceOverride = nonceOverride
        )
        pairingStep = 1
        currentStage1?.let {
            Log.d(TAG, "sendStage1: stage 1 timestamp=${it.timestamp.toHexString()} device=${it.device.toHexString()} nonce=${it.nonce.toHexString()} override=$deviceOverride")
            pendingStage1Write = ++writeToken
            bleManager?.writePairMessage(it.encode())
        }
        if (fixedIdentity != null || adoptedDeviceId != null) {
            host.log(context.getString(R.string.log_stage1_sent_fixed_id, deviceOverride))
        } else {
            host.log(context.getString(R.string.log_stage1_sent))
        }
    }

    private fun handlePairIndication(data: ByteArray) {
        Log.d(TAG, "handlePairIndication: step=$pairingStep data=${data.toHex()}")
        when (pairingStep) {
            1 -> {
                if (data.size != 17) {
                    Log.w(TAG, "Ignoring malformed pairing indication at step 1: ${data.size} bytes")
                    host.log(context.getString(R.string.log_invalid_pairing_data_length, data.size, pairingStep))
                    return
                }
                if (autoExtractActive) {
                    autoExtractAdvanceJob?.cancel()
                    autoExtractAdvanceJob = null
                    autoExtractActive = false
                    autoExtractQueue.clear()
                    autoExtractOriginalFixedId = null
                    val fixed = settings.fixedDeviceIdRaw()
                    Log.d(TAG, "Auto-extract: camera accepted candidate $fixed")
                    host.log(
                        context.getString(
                            R.string.log_autoextract_success,
                            fixed?.uppercase() ?: "?"
                        )
                    )
                }
                val stage2 = PairingMessage.decode(data)
                Log.d(TAG, "Received stage 2: timestamp=${stage2.timestamp.toHexString()} device=${stage2.device.toHexString()} nonce=${stage2.nonce.toHexString()}")
                val stage3 = pairingEngine.verifyStage2AndBuildStage3(
                    currentStage1 ?: return,
                    stage2
                )
                if (stage3 == null) {
                    Log.e(TAG, "Salt verification failed - handshake aborted")
                    host.log(context.getString(R.string.log_salt_verification_failed))
                    host.updateState(ConnectionState.Error("Blowfish salt mismatch"))
                    return
                }
                Log.d(TAG, "Sending stage 3: device=${stage3.device.toHexString()} nonce=${stage3.nonce.toHexString()}")
                pendingStage3Write = ++writeToken
                bleManager?.writePairMessage(stage3.encode())
                pairingStep = 2
                host.log(context.getString(R.string.log_stage3_sent))
                // If the camera never answers stage 3 (write silently rejected, link stalled),
                // surface an error instead of sitting in "Pairing" forever.
                idWriteTimeoutJob?.cancel()
                idWriteTimeoutJob = scope.launch {
                    delay(8_000)
                    if (pairingStep == 2) {
                        Log.w(TAG, "No stage 4 within 8s after stage 3")
                        host.log(context.getString(R.string.log_pairing_stage_timeout))
                        pairingStep = 0
                        host.updateState(ConnectionState.Error("Handshake timeout waiting for camera"))
                    }
                }
            }
            2 -> {
                if (data.size != 17) {
                    Log.w(TAG, "Ignoring malformed pairing indication at step 2: ${data.size} bytes")
                    host.log(context.getString(R.string.log_invalid_pairing_data_length, data.size, pairingStep))
                    return
                }
                val stage4 = PairingMessage.decode(data)
                val serial = pairingEngine.extractSerial(stage4)
                lastSerial = serial.takeIf { it.isNotBlank() }
                Log.d(TAG, "Received stage 4: serial='$serial' timestamp=${stage4.timestamp.toHexString()} raw=${data.toHex()}")
                host.log(context.getString(R.string.log_camera_serial, serial))
                // SnapBridge/smart-device handshake does not send stage 5; the camera sends the
                // final 01 00 success notification on NOT1 after stage 4. Wait briefly for it;
                // if it does not arrive, write the controller ID anyway.
                pairingStep = 3
                pendingStage3Write = 0
                idWriteTimeoutJob?.cancel()
                idWriteTimeoutJob = scope.launch {
                    delay(NOT1_SUCCESS_WAIT_MS)
                    if (pairingStep != 3) return@launch
                    Log.d(TAG, "No NOT1 success after stage 4, writing controller ID anyway")
                    writeControllerId()
                }
                Log.d(TAG, "Waiting for final OK on NOT1 before writing ID")
            }
            else -> {
                Log.w(TAG, "Unexpected PAIR indication in step $pairingStep")
                host.log(context.getString(R.string.log_unexpected_pairing_data, pairingStep))
            }
        }
    }

    private fun handleNot1Notification(data: ByteArray) {
        Log.d(TAG, "handleNot1Notification: step=$pairingStep data=${data.toHex()}")
        val isSuccess = data.size >= 2 && data[0] == 0x01.toByte() && data[1] == 0x00.toByte()
        if (isSuccess) {
            Log.d(TAG, "Received success notification 01 00 on NOT1")
            when (pairingStep) {
                3 -> {
                    idWriteTimeoutJob?.cancel()
                    writeControllerId()
                }
                4 -> {
                    idWriteTimeoutJob?.cancel()
                    Log.d(TAG, "Final OK received while waiting for ID write; proceeding")
                    pairingStep = 5
                    checkBondedAndFinish()
                }
                else -> {
                    Log.d(TAG, "Success notification ignored in step $pairingStep")
                }
            }
        } else {
            host.log("NOT1: ${data.joinToString(" ") { "%02x".format(it) }}")
        }
    }

    private fun writeControllerId() {
        if (pairingStep >= 4) {
            Log.d(TAG, "writeControllerId: already triggered or done, skipping")
            return
        }
        pairingStep = 4
        idWriteTimeoutJob?.cancel()

        // SnapBridge writes a fixed 32-byte ASCII controller name.
        val nameBytes = controllerName.toByteArray(Charsets.US_ASCII)
        val padded = ByteArray(32) { 0x00 }
        val copyLen = minOf(nameBytes.size, padded.size)
        nameBytes.copyInto(padded, 0, 0, copyLen)
        Log.d(TAG, "writeControllerId: $controllerName -> ${padded.toHex()}")
        pendingIdWrite = ++writeToken
        bleManager?.writeId(padded)
        host.log(context.getString(R.string.log_writing_controller_name, controllerName))

        // Some cameras do not always acknowledge the ID write.
        // Proceed after a short timeout so we don't hang forever.
        idWriteTimeoutJob = scope.launch {
            delay(3_000)
            Log.w(TAG, "ID write callback did not arrive in 3s, proceeding anyway")
            if (pairingStep == 4) {
                pairingStep = 5
                checkBondedAndFinish()
            }
        }
    }

    private fun handleWriteDone(uuid: java.util.UUID, status: Int) {
        Log.d(TAG, "handleWriteDone: uuid=$uuid status=$status step=$pairingStep")
        if (status != android.bluetooth.BluetoothGatt.GATT_SUCCESS) {
            Log.e(TAG, "Write failed on $uuid: status=$status")
            host.log(context.getString(R.string.log_write_failed, status))
            if (uuid == CameraBleManager.PAIR_UUID) {
                if (pairingStep == 1) pendingStage1Write = 0
                if (pairingStep == 2) pendingStage3Write = 0
                idWriteTimeoutJob?.cancel()
            }
            if (uuid == CameraBleManager.GEO_UUID) {
                geoWriteInFlight = false
                host.onGeoWriteCompleted()
                val target = savedCamera
                if (status == ATT_GEO_REJECTED && !userDisconnected && target != null) {
                    if (geoRejectRetryCount < MAX_GEO_REJECT_RETRIES) {
                        geoRejectRetryCount++
                        host.log(
                            context.getString(
                                R.string.log_geo_rejected_reconnecting,
                                status,
                                geoRejectRetryCount,
                                MAX_GEO_REJECT_RETRIES
                            )
                        )
                        host.onSessionDisconnected()
                        bleManager?.close()
                        bleManager = null
                        pairingMode = PairingMode.RECONNECT
                        pairingStep = 0
                        subscriptionPhase = false
                        pendingGeoAfterWrite = null
                        host.onRetryScheduled(GEO_REJECT_RETRY_DELAY_MS)
                    } else {
                        geoRejectRetryCount = 0
                        host.log(context.getString(R.string.log_geo_rejected_giving_up, status))
                        host.onSessionDisconnected()
                        bleManager?.close()
                        bleManager = null
                        pairingStep = 0
                        host.updateState(
                            ConnectionState.Error(context.getString(R.string.error_geo_rejected, status))
                        )
                    }
                } else if (host.currentState() is ConnectionState.Busy) {
                    host.updateState(ConnectionState.Ready)
                }
                return
            }
            if (uuid == CameraBleManager.TIME_UUID) {
                // Best effort: a camera that does not accept TIME just keeps its clock.
                Log.w(TAG, "TIME write failed with status=$status; continuing")
                return
            }
            if (subscriptionPhase && (uuid == CameraBleManager.PAIR_UUID || uuid == CameraBleManager.NOT1_UUID)) {
                // Enabling PAIR/NOT1 CCCD failed while still connecting (pairingStep 0 marks the
                // pre-handshake subscription phase). Previously nothing handled this and the state
                // stuck in "Discovering" forever. Retry the whole connect a few times, then fail.
                if (!userDisconnected && discoverRetryCount < MAX_DISCOVERY_RETRIES) {
                    discoverRetryCount++
                    host.log(
                        context.getString(
                            R.string.log_subscription_failed_retry,
                            status,
                            discoverRetryCount,
                            MAX_DISCOVERY_RETRIES
                        )
                    )
                    bleManager?.close()
                    bleManager = null
                    reconnectDelayJob?.cancel()
                    reconnectDelayJob = scope.launch {
                        delay(1_000)
                        if (!userDisconnected) connectCurrentDevice()
                    }
                } else {
                    discoverRetryCount = 0
                    host.updateState(ConnectionState.Error("Could not enable camera notifications (status=$status)"))
                }
                return
            }
            if (uuid == CameraBleManager.PAIR_UUID && pairingStep == 1) {
                if (autoExtractActive) {
                    Log.d(TAG, "Auto-extract: candidate rejected (status=$status), trying next")
                    scheduleNextAutoExtractCandidate(
                        logMessage = context.getString(R.string.log_candidate_rejected_testing_next, status)
                    )
                    return
                }
                if (stage1RetryCount < 1 && reconnectRetryCount < 2) {
                    stage1RetryCount++
                    reconnectRetryCount++
                    host.log(context.getString(R.string.log_pairing_write_rejected_retry, status, reconnectRetryCount))
                    scope.launch {
                        delay(1_000)
                        if (pairingStep != 1) return@launch
                        if (bleManager?.isConnected == true) {
                            beginHandshake()
                        } else {
                            Log.d(TAG, "GATT disconnected during stage-1 retry; reconnecting first")
                            host.log(context.getString(R.string.log_disconnected_reconnecting))
                            connectCurrentDevice()
                        }
                    }
                    return
                }
                val bondState = currentDevice?.bondState
                val bondText = when (bondState) {
                    BluetoothDevice.BOND_BONDED -> context.getString(R.string.bond_state_paired)
                    BluetoothDevice.BOND_BONDING -> context.getString(R.string.bond_state_pairing)
                    else -> context.getString(R.string.bond_state_not_paired)
                }
                val fixed = settings.fixedIdentity()
                host.log(
                    context.getString(R.string.log_camera_rejected_pairing_write, status, bondText) +
                        (if (fixed?.nonce != null) {
                            context.getString(R.string.log_rejected_with_fixed_identity, fixed.device, fixed.nonce)
                        } else {
                            context.getString(R.string.log_pairing_rejected_checklist)
                        })
                )
                host.updateState(ConnectionState.Error("Pairing rejected by camera (status=$status)"))
            }
            if (uuid == CameraBleManager.ID_UUID && pairingStep == 4 && pendingIdWrite != 0) {
                // The camera must accept the controller name; retry once, then fail clearly.
                pendingIdWrite = 0
                idWriteTimeoutJob?.cancel()
                if (stage1RetryCount < 1) {
                    stage1RetryCount++
                    host.log(context.getString(R.string.log_pairing_write_rejected_retry, status, stage1RetryCount))
                    idWriteTimeoutJob = scope.launch {
                        delay(1_000)
                        if (pairingStep == 4) {
                            val retry = ByteArray(32)
                            val nb = controllerName.toByteArray(Charsets.US_ASCII)
                            nb.copyInto(retry, 0, 0, minOf(nb.size, retry.size))
                            pendingIdWrite = ++writeToken
                            bleManager?.writeId(retry)
                        }
                    }
                } else {
                    pairingStep = 0
                    host.updateState(ConnectionState.Error("Controller name write rejected (status=$status)"))
                }
            }
            return
        }
        when (uuid) {
            CameraBleManager.ID_UUID -> {
                idWriteTimeoutJob?.cancel()
                pendingIdWrite = 0
                if (pairingStep == 4) {
                    Log.d(TAG, "ID write confirmed, checking bond state")
                    pairingStep = 5
                    checkBondedAndFinish()
                }
            }
            CameraBleManager.PAIR_UUID -> {
                if (pendingStage1Write != 0 && pairingStep == 1) {
                    pendingStage1Write = 0
                    idWriteTimeoutJob?.cancel()
                    idWriteTimeoutJob = scope.launch {
                        delay(8_000)
                        if (pairingStep == 1) {
                            Log.w(TAG, "Stage 1 accepted but no stage 2 indication within 8s")
                            host.log(context.getString(R.string.log_pairing_stage_timeout))
                            host.updateState(ConnectionState.Error("Handshake timeout waiting for camera"))
                        }
                    }
                } else if (pendingStage3Write != 0 && pairingStep == 2) {
                    pendingStage3Write = 0
                }
            }
            CameraBleManager.GEO_UUID -> {
                geoRejectRetryCount = 0
                geoWriteInFlight = false
                host.onGeoWriteCompleted()
                host.updateState(ConnectionState.Ready)
                host.log(context.getString(R.string.log_gps_write_success))
                pumpGeoWrite()
            }
            CameraBleManager.TIME_UUID -> {
                Log.d(TAG, "TIME write accepted")
                if (pendingTimeSync) {
                    pendingTimeSync = false
                }
            }
            else -> Unit
        }
    }

    private fun checkBondedAndFinish() {
        val bleDevice = currentDevice ?: return
        // Manual fixed-identity connect (adopt without re-pairing) must not touch the system
        // Bluetooth bond of the camera: the phone may not be bonded to it at all, and removing
        // / re-creating bonds would surprise the user.
        if (testFixedIdentity) {
            Log.d(TAG, "Manual fixed device ID: skipping bond check and classic pairing")
            onBonded()
            return
        }
        val classicBonded = classicBondComplete || classicDevice?.bondState == BluetoothDevice.BOND_BONDED
        Log.d(TAG, "checkBondedAndFinish: mode=$pairingMode bleBondState=${bleDevice.bondState} classicBonded=$classicBonded classicBondedAddress=$classicBondedAddress")
        // Only our own classic bond counts; a BOND_BONDED on the BLE random address is
        // meaningless (the camera never bonds over BLE).
        if (classicBonded) {
            onBonded()
            return
        }
        // The camera may already be bonded from a previous run of this app: look up its
        // remembered classic address in the system bonded-device list.
        val bonded = findOwnBondedClassicDevice(
            savedCamera ?: PairedCamera(
                name = bleDevice.name ?: "",
                address = bleDevice.address,
                addressType = bleDevice.type,
                device = currentStage1?.device ?: 0L,
                nonce = currentStage1?.nonce ?: 0L,
                controllerName = controllerName,
                classicAddress = classicBondedAddress
            )
        )
        if (bonded != null) {
            Log.d(TAG, "Found bonded classic device ${bonded.address} (${bonded.name})")
            classicDevice = bonded
            classicBondedAddress = bonded.address
            classicBondComplete = true
            onBonded()
            return
        }
        if (autonomousRepairingInProgress) {
            Log.d(TAG, "Autonomous re-pairing in progress; waiting without starting classic discovery")
            host.log(context.getString(R.string.log_autonomous_repairing_in_progress))
            host.updateState(ConnectionState.Bonding)
            isAwaitingBond = true
            bondingTimeoutJob?.cancel()
            bondingTimeoutJob = scope.launch {
                delay(90_000)
                if (isAwaitingBond) {
                    Log.w(TAG, "Autonomous re-pairing did not complete within 90s")
                    host.log(context.getString(R.string.log_pairing_timeout))
                    isAwaitingBond = false
                    autonomousRepairingInProgress = false
                    host.updateState(ConnectionState.Error("Classic bonding timed out"))
                }
            }
            return
        }
        Log.d(TAG, "No bonded classic device found, running classic pairing")
        // The camera's classic Bluetooth address is usually different from its BLE address.
        // We start classic discovery during the handshake and disconnect the BLE GATT after
        // the handshake so the classic pairing/system dialog can proceed. When the classic
        // device bonds, we reconnect on the BLE address and complete the flow.
        host.updateState(ConnectionState.Bonding)
        isAwaitingBond = true
        host.log(context.getString(R.string.log_switching_to_classic_bond))
        Log.d(TAG, "Not bonded yet; disconnecting BLE GATT to allow classic pairing")
        bleManager?.disconnect()
        bondingTimeoutJob?.cancel()
        bondingTimeoutJob = scope.launch {
            delay(90_000)
            if (isAwaitingBond) {
                Log.w(TAG, "Bonding did not complete within 90s")
                host.log(context.getString(R.string.log_pairing_timeout))
                isAwaitingBond = false
                stopClassicDiscovery()
                host.updateState(ConnectionState.Error("Classic bonding timed out"))
            }
        }
        // Give the camera a moment to switch to classic mode after the BLE handshake
        // before scanning for it over classic Bluetooth.
        scope.launch {
            delay(1_500)
            if (isAwaitingBond) startClassicDiscovery()
        }
    }

    private fun onBonded() {
        bondingTimeoutJob?.cancel()
        stopClassicDiscovery()
        isAwaitingBond = false
        lastBondedAt = SystemClock.elapsedRealtime()
        Log.d(TAG, "onBonded: mode=$pairingMode")
        if (currentDevice != null && currentStage1 != null && !testFixedIdentity) {
            val classic = classicDevice
            if (classic != null && classic.bondState == BluetoothDevice.BOND_BONDED) {
                classicBondComplete = true
                classicBondedAddress = classic.address
            }
            val camera = PairedCamera(
                // Preserve the name recovered from the advertisement when currentDevice.name
                // is unavailable (e.g. the name came from the scan record after a reinstall).
                name = savedCamera?.name?.takeIf { it.isNotBlank() }
                    ?: currentDevice?.name?.takeIf { it.isNotBlank() }
                    ?: "Nikon",
                address = currentDevice?.address ?: return,
                addressType = currentDevice?.type ?: BluetoothDevice.DEVICE_TYPE_UNKNOWN,
                device = currentStage1?.device ?: return,
                nonce = currentStage1?.nonce ?: return,
                controllerName = controllerName,
                classicAddress = classicBondedAddress ?: classic?.address,
                serial = lastSerial
            )
            savedCamera = camera
            settings.saveCamera(camera)
            host.refreshSavedCameras()
            Log.d(TAG, "Saved paired camera: ${camera.name} [${camera.address}] classic=${camera.classicAddress}")
        }
        // Keep the serial on reconnect records too (older records predate the serial field).
        val current = savedCamera
        if (current != null && lastSerial != null && current.serial != lastSerial) {
            val updated = current.copy(serial = lastSerial)
            savedCamera = updated
            settings.saveCamera(updated)
            host.refreshSavedCameras()
        }
        pairingStep = 6
        host.updateState(ConnectionState.Ready)
        host.onSessionReady()
        host.log(context.getString(R.string.log_camera_ready))
        if (testFixedIdentity) {
            testFixedIdentity = false
            host.log(context.getString(R.string.log_fixed_identity_connected))
        }
    }

    @SuppressLint("MissingPermission")
    private fun reconnectAfterBonding() {
        val device = currentDevice ?: run {
            Log.w(TAG, "reconnectAfterBonding: no current device")
            return
        }
        val stage1 = currentStage1 ?: run {
            Log.w(TAG, "reconnectAfterBonding: no stage 1 data")
            return
        }
        Log.d(TAG, "reconnectAfterBonding: ${device.address} using saved stage 1 data")
        pairingMode = PairingMode.RECONNECT
        val newCamera = PairedCamera(
            name = savedCamera?.name?.takeIf { it.isNotBlank() }
                ?: device.name?.takeIf { it.isNotBlank() }
                ?: "Nikon",
            address = device.address,
            addressType = device.type,
            device = stage1.device,
            nonce = stage1.nonce,
            controllerName = controllerName,
            classicAddress = classicBondedAddress ?: classicDevice?.address
        )
        savedCamera = newCamera
        settings.saveCamera(newCamera)
        host.refreshSavedCameras()
        connectCurrentDevice()
        classicBondComplete = true
    }

    @SuppressLint("MissingPermission")
    private fun removeBondCompat(device: BluetoothDevice): Boolean {
        // BluetoothDevice.removeBond() is a hidden API; call it via reflection.
        return try {
            val method = BluetoothDevice::class.java.getMethod("removeBond")
            method.invoke(device) as? Boolean ?: false
        } catch (e: Exception) {
            Log.w(TAG, "removeBond via reflection failed: ${e.message}")
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun startClassicDiscovery() {
        val adapter = bluetoothAdapter
        if (adapter == null) {
            Log.e(TAG, "BluetoothAdapter is null, cannot start classic discovery")
            return
        }
        if (adapter.isDiscovering) {
            Log.d(TAG, "Classic discovery already running")
            return
        }
        // Clean up any previous receiver.
        stopClassicDiscovery()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                        Log.d(TAG, "Classic discovery started")
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        Log.d(TAG, "Classic discovery finished")
                        if (isAwaitingBond || host.currentState() == ConnectionState.Bonding) {
                            Log.d(TAG, "Discovery finished while still awaiting bond; restarting in 1s")
                            discoveryRestartJob?.cancel()
                            discoveryRestartJob = scope.launch {
                                delay(1_000)
                                startClassicDiscovery()
                            }
                        }
                    }
                    BluetoothDevice.ACTION_FOUND -> {
                        val found = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        }
                        val foundName = intent.getStringExtra(BluetoothDevice.EXTRA_NAME) ?: found?.name
                        Log.d(TAG, "Classic discovery found: ${found?.address} name=$foundName")
                        if (found == null) return
                        val target = currentDevice ?: return
                        // The camera often advertises a different classic Bluetooth address
                        // than its BLE address, so match by name (with a fuzzy match, since
                        // some ROMs report a slightly different name over classic discovery).
                        if (found.address == target.address || BleHelpers.namesMatch(foundName, target.name)) {
                            Log.d(TAG, "Target camera found via classic discovery, creating bond")
                            classicDevice = found
                            stopClassicDiscovery()
                            if (found.bondState == BluetoothDevice.BOND_BONDED) {
                                // A bond on the camera's classic address that is not in our
                                // own feedback (checkBondedAndFinish found no own bond) is a
                                // leftover from SnapBridge or an earlier failed attempt; it
                                // makes the camera wait on its pairing screen. Remove it and
                                // pair for real (the camera keeps its own name even for our
                                // own bond, so the name cannot be used to tell them apart).
                                Log.w(TAG, "Found stale bond on ${found.address} (name=${foundName}); removing to re-pair")
                                host.log(context.getString(R.string.log_stale_pairing_removing))
                                reBondAfterRemoval = true
                                classicDevice = found
                                bondingTimeoutJob?.cancel()
                                bondingTimeoutJob = scope.launch {
                                    delay(15_000)
                                    if (isAwaitingBond && classicDevice == found && reBondAfterRemoval) {
                                        host.log(context.getString(R.string.log_stale_pairing_remove_timeout))
                                    }
                                }
                                @Suppress("MissingPermission")
                                val removed = removeBondCompat(found)
                                Log.d(TAG, "removeBond() returned $removed")
                                if (!removed) {
                                    reBondAfterRemoval = false
                                    host.log(context.getString(R.string.log_stale_pairing_remove_failed))
                                }
                                return
                            }
                            host.log(context.getString(R.string.log_found_camera_requesting_pairing, foundName ?: found.address))
                            // Give the user time to compare the passkey on the system dialog;
                            // the poller (or the broadcast) flips the session to bonded earlier.
                            bondingTimeoutJob?.cancel()
                            bondingTimeoutJob = scope.launch {
                                delay(60_000)
                                if (isAwaitingBond && classicDevice == found) {
                                    host.log(context.getString(R.string.log_pairing_request_not_confirmed))
                                }
                            }
                            @Suppress("MissingPermission")
                            val created = found.createBond()
                            Log.d(TAG, "createBond() from discovery returned $created")
                            if (created) {
                                startBondPolling(found)
                            }
                            if (!created) {
                                cancelBondPolling()
                                bondingTimeoutJob?.cancel()
                                classicDiscoveryRetryCount++
                                if (classicDiscoveryRetryCount >= MAX_CLASSIC_RETRIES) {
                                    Log.w(TAG, "createBond kept failing, giving up classic pairing")
                                    host.log(
                                        context.getString(R.string.log_repeated_pairing_failures)
                                    )
                                    isAwaitingBond = false
                                    stopClassicDiscovery()
                                    host.updateState(ConnectionState.Error(context.getString(R.string.error_classic_pairing_failed)))
                                    return
                                }
                                scope.launch {
                                    delay(3_000)
                                    if (isAwaitingBond && classicDevice == found) {
                                        Log.w(TAG, "createBond returned false, retrying discovery")
                                        host.log(context.getString(R.string.log_pairing_request_failed_retry))
                                        // Re-arm the pairing timeout for this retry.
                                        bondingTimeoutJob?.cancel()
                                        bondingTimeoutJob = scope.launch {
                                            delay(60_000)
                                            if (isAwaitingBond && classicDevice == found) {
                                                host.log(context.getString(R.string.log_pairing_request_not_confirmed))
                                            }
                                        }
                                        startClassicDiscovery()
                                    }
                                }
                            } else {
                                classicDiscoveryRetryCount = 0
                            }
                        } else {
                            Log.d(TAG, "Ignoring non-camera device: $foundName (${found.address})")
                        }
                    }
                }
            }
        }
        discoveryReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        val started = adapter.startDiscovery()
        Log.d(TAG, "startDiscovery() returned $started")
        if (started) {
            host.log(context.getString(R.string.log_searching_camera_bt))
        } else {
            Log.w(TAG, "startDiscovery() returned false, will retry in 2s")
            discoveryRestartJob?.cancel()
            discoveryRestartJob = scope.launch {
                delay(2_000)
                startClassicDiscovery()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopClassicDiscovery() {
        discoveryRestartJob?.cancel()
        discoveryReceiver?.let {
            try {
                context.unregisterReceiver(it)
            } catch (_: IllegalArgumentException) {
                // already unregistered
            }
            discoveryReceiver = null
        }
        bluetoothAdapter?.takeIf { it.isDiscovering }?.cancelDiscovery()
    }

    private fun handleScanResult(result: ScanResult) {
        val record = result.scanRecord
        val hasNikonService = record?.serviceUuids?.any { it.uuid == CameraBleManager.SERVICE_UUID } == true

        // Only add Nikon cameras to the UI list. Do not log every advertisement: some phones
        // deliver dozens per second and that alone can freeze the main thread.
        if (!hasNikonService) {
            return
        }

        val saved = settings.loadSavedCameras()
        val isNew = saved.none { it.address == result.device.address }

        val advertised = BleHelpers.extractAdvertisedDeviceId(record)
        if (advertised != null && advertised != lastAdvertisedDevice) {
            lastAdvertisedDevice = advertised
            Log.d(TAG, "Camera ${result.device.address} advertises known device ID=0x%08X".format(advertised))
            if (pairingMode == PairingMode.NEW) {
                host.log(context.getString(R.string.log_found_paired_camera_switch, advertised))
            }
        }

        val discovered = DiscoveredCamera(result, isNew)
        val current = _discoveredCameras.value
        val existingIndex = current.indexOfFirst { it.address == discovered.address }
        if (existingIndex >= 0) {
            // The camera rotates its random BLE address on every advertising session; drop the
            // stale entry for the same camera so the "pair new camera" list shows one camera
            // (with its current address) instead of a growing pile of old records.
            val updated = current.toMutableList()
            if (updated[existingIndex].name != discovered.name || updated[existingIndex].isNew != discovered.isNew) {
                updated[existingIndex] = discovered
                _discoveredCameras.value = updated
            }
        } else {
            // Collapse previous entries with the same name (old advertisements from earlier
            // connections in this scan session or before) - only the freshest address is usable.
            val merged = current.filterNot { it.name == discovered.name }.toMutableList()
            merged.add(discovered)
            _discoveredCameras.value = merged
            Log.d(TAG, "Added ${discovered.name} (${discovered.address}) to camera list")
        }
    }

    private enum class PairingMode { NEW, RECONNECT }

    private companion object {
        const val SNAPBRIDGE_PACKAGE = "com.nikon.snapbridge.cmru"
        const val MAX_CLASSIC_RETRIES = 3
        const val MAX_GEO_REJECT_RETRIES = 2
        const val ATT_GEO_REJECTED = 0x80
        const val MANUAL_CONNECT_SCAN_TIMEOUT_MS = 20_000L
        const val SCREEN_MODE_SWITCH_DEBOUNCE_MS = 2_000L
        const val RECOVERY_SCAN_TIMEOUT_MS = 10_000L
        const val HANDSHAKE_RETRY_DELAY_MS = 2_000L
        const val STANDBY_WAKE_RETRY_MS = 1_000L
        const val GEO_REJECT_RETRY_DELAY_MS = 3_000L
        const val NOT1_SUCCESS_WAIT_MS = 600L
        const val MAX_DISCOVERY_RETRIES = 2
    }
}
