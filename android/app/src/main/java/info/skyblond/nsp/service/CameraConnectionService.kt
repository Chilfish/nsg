package info.skyblond.nsp.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import info.skyblond.nsp.R
import info.skyblond.nsp.ble.CameraInfo
import info.skyblond.nsp.ble.GeoPayloadGenerator
import info.skyblond.nsp.data.DiscoveredCamera
import info.skyblond.nsp.data.PairedCamera
import info.skyblond.nsp.data.PairingDataSelection
import info.skyblond.nsp.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.ZoneOffset
import java.time.ZonedDateTime

private const val TAG = "CameraConnectionService"

/**
 * Foreground service shell: owns the lifecycle, the observable state,
 * location tracking and the "camera turned on" watcher. All Bluetooth
 * pairing logic lives in [NikonPairingSession].
 *
 * Typical use: the app stays in the background; the camera is switched off and on
 * repeatedly while shooting. While idle we watch for the camera's advertisement with a
 * low-power BLE scan (it only advertises when powered on), connect, push clock + location,
 * and keep the location fresh at the user-chosen cadence while the camera stays connected.
 * Failed attempts back off exponentially instead of looping.
 */
@SuppressLint("MissingPermission")
class CameraConnectionService : Service(), NikonPairingSession.Host {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val binder = LocalBinder()

    private lateinit var settingsRepository: SettingsRepository
    private lateinit var pairingSession: NikonPairingSession
    private var availabilityScanner: CameraAvailabilityScanner? = null

    private var keepAliveJob: Job? = null
    private var reconnectJob: Job? = null
    private var retryJob: Job? = null
    private var geoTimeoutJob: Job? = null

    private var locationManager: LocationManager? = null
    private var lastLocation: Location? = null
    private val geoTransfer = LocationSendStateMachine()
    private val locationStatusMachine = LocationStatusMachine()
    private var pendingMilestone = false
    private var pairingInProgress = false
    private var userStopped = false
    private var failureCount = 0
    private var lastLostAt = 0L
    private var lastActivityAt = 0L
    private var wakeProbeRetries = 0
    private var pendingWake = false
    private var startupReconnectHandled = false
    // Cold background service starts have no activity bound. onAppForeground/onAppBackground
    // track whether the UI is visible so the acquisition policy can pause background GPS.
    private var appInForeground = false
    private var locationMilestoneSentForConnection = false
    private val lastMilestoneAt = mutableMapOf<ActivityKind, Long>()

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _gpsEnabled = MutableStateFlow(true)
    val gpsEnabled: StateFlow<Boolean> = _gpsEnabled.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 20)
    val events: MutableSharedFlow<String> = _events

    private val _activityEvents = MutableStateFlow<List<ActivityEvent>>(emptyList())
    val activityEvents: StateFlow<List<ActivityEvent>> = _activityEvents.asStateFlow()

    private val _gpsState = MutableStateFlow(GpsState())
    val gpsState: StateFlow<GpsState> = _gpsState.asStateFlow()

    private val _cameraInfo = MutableStateFlow(CameraInfo())
    val cameraInfo: StateFlow<CameraInfo> = _cameraInfo.asStateFlow()

    private val _activeCameraName = MutableStateFlow<String?>(null)
    val activeCameraName: StateFlow<String?> = _activeCameraName.asStateFlow()

    private val _savedCameras = MutableStateFlow<List<PairedCamera>>(emptyList())
    val savedCameras: StateFlow<List<PairedCamera>> = _savedCameras.asStateFlow()

    private val _defaultCameraName = MutableStateFlow<String?>(null)
    val defaultCameraName: StateFlow<String?> = _defaultCameraName.asStateFlow()

    val discoveredCameras: StateFlow<List<DiscoveredCamera>>
        get() = pairingSession.discoveredCameras

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleLocation(location)
        }
    }

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        _gpsEnabled.value = settingsRepository.gpsEnabled()
        pairingSession = NikonPairingSession(this, serviceScope, settingsRepository, this)
        pairingSession.registerReceivers()
        _defaultCameraName.value = settingsRepository.defaultConnectCameraName()
        refreshSavedCameras()
        NotificationHelper.createChannel(this)
        (getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager)?.adapter
            ?.bluetoothLeScanner?.let { scanner ->
                availabilityScanner = CameraAvailabilityScanner(scanner, settingsRepository) { camera, result, advertisedId, standby ->
                    onCameraPoweredOn(camera, result.device.address, advertisedId, standby)
                }
            }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            NotificationHelper.ACTION_DISCONNECT -> {
                stopWatchingForCamera()
                disconnect()
                return if (GpsPolicy.shouldStopServiceOnDisconnect(settingsRepository.gpsEnabled())) {
                    START_NOT_STICKY
                } else {
                    START_STICKY
                }
            }
            NotificationHelper.ACTION_DISABLE_GPS -> {
                val stopService = setGpsEnabledInternal(false)
                return if (stopService) START_NOT_STICKY else START_STICKY
            }
        }
        startForegroundCompat()
        reconcileLocationTracking()
        if (intent?.action != ACTION_KEEP_ALIVE && !startupReconnectHandled) {
            startupReconnectHandled = true
            autoReconnectLastCamera()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent): IBinder = binder

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // The service is foreground + START_STICKY, so it survives the task swipe on its own.
    }

    override fun onDestroy() {
        super.onDestroy()
        availabilityScanner?.stop()
        pairingSession.dispose()
        keepAliveJob?.cancel()
        reconnectJob?.cancel()
        retryJob?.cancel()
        stopLocationUpdates()
        serviceScope.cancel()
    }

    // -------------------------------------------------------------------------
    // NikonPairingSession.Host
    // -------------------------------------------------------------------------

    override fun currentState(): ConnectionState = state.value

    override fun updateState(state: ConnectionState) {
        updateServiceState(state)
    }

    override fun log(message: String) {
        logEvent(message)
    }

    override fun refreshSavedCameras() {
        _savedCameras.value = settingsRepository.loadSavedCameras()
    }

    override fun onCameraInfo(info: CameraInfo) {
        _cameraInfo.update { old ->
            info.copy(
                model = info.model ?: old.model,
                serial = info.serial ?: old.serial,
                batteryPercent = info.batteryPercent ?: old.batteryPercent
            )
        }
        // Retro-fit the serial onto the saved record so the UI can show it after pairing.
        val name = _activeCameraName.value
        if (name != null && info.serial != null) {
            val saved = settingsRepository.loadSavedCameras().firstOrNull { it.name == name }
            if (saved != null && saved.serial != info.serial) {
                settingsRepository.saveCamera(saved.copy(serial = info.serial))
                refreshSavedCameras()
            }
        }
    }

    override fun onSessionReady() {
        val wasPairing = pairingInProgress
        val wokeFromStandby = pendingWake
        val wasManualWake = pendingWake && lastActivityAt != 0L &&
            SystemClock.elapsedRealtime() - lastActivityAt <= WAKE_ACTIVE_WINDOW_MS
        pendingWake = false
        wakeProbeRetries = 0
        pairingInProgress = false
        userStopped = false
        failureCount = 0
        lastLostAt = 0L
        retryJob?.cancel()
        retryJob = null
        locationMilestoneSentForConnection = false
        resetGeoTransferForConnection()
        reconcileLocationTracking()
        val name = _activeCameraName.value ?: savedCameras.value.firstOrNull()?.name.orEmpty()
        val displayName = displayNameFor(name) ?: name
        if (wokeFromStandby) {
            // A manual Wake camera retry also clears the probe budget on success so the
            // camera can finish coming out of standby without getting stuck in Standby.
            if (wasManualWake) markUserActivity()
            milestone(ActivityKind.Info, getString(R.string.milestone_camera_woken))
        } else {
            markUserActivity()
        }
        milestone(ActivityKind.Connected, getString(R.string.milestone_connected))
        if (wasPairing) {
            milestone(ActivityKind.Paired, getString(R.string.milestone_paired, displayName))
        }
        // On a fresh connection: sync the camera clock (TIME) and push the latest known
        // location once the link is up, then keep location fresh while connected.
        serviceScope.launch {
            delay(300)
            if (state.value.isConnected) {
                syncClock(fromSessionReady = true)
            }
        }
        startKeepAlive()
    }

    override fun onSessionDisconnected() {
        stopKeepAlive()
        reconnectJob?.cancel()
        endGeoTransferSession()
    }

    override fun onSessionLost() {
        stopKeepAlive()
        retryJob?.cancel()
        endGeoTransferSession()
        pairingInProgress = false
        pendingWake = false
        wakeProbeRetries = 0
        milestone(ActivityKind.Disconnected, getString(R.string.milestone_disconnected))
        val camera = currentPreferredCamera()
        if (camera == null || userStopped || !settingsRepository.autoConnectEnabled()) {
            _activeCameraName.value = camera?.name
            updateServiceState(ConnectionState.Waiting)
            return
        }
        // The camera went to sleep or was switched off. Do not wake it again by ourselves:
        // go straight back to a passive low-power watcher and wait for a real camera wake
        // (half-press / power on) or an explicit "Wake camera" from the user.
        val now = SystemClock.elapsedRealtime()
        if (lastLostAt != 0L && now - lastLostAt < REPEAT_LOSS_WINDOW_MS) {
            // The link keeps dropping right after connecting: back off instead of flapping.
            failureCount++
            scheduleRetry(backoffMs(failureCount))
        } else {
            lastLostAt = now
            _activeCameraName.value = camera.name
            updateServiceState(ConnectionState.Waiting)
            retryJob?.cancel()
            retryJob = serviceScope.launch {
                delay(SLEEP_GRACE_MS)
                retryJob = null
                if (!userStopped && _state.value == ConnectionState.Waiting) {
                    startWatchingForCamera(camera, hot = false)
                }
            }
        }
    }

    override fun onStandbyWakeProbe(delayMs: Long) {
        stopKeepAlive()
        pendingWake = true
        wakeProbeRetries++
        // A standby connection is a deliberate wake (manual "Wake camera", or a half-press
        // that woke the camera just as the link was attempted). Retry against the now-awake
        // camera, but bound probe chains so a camera that keeps dozing off cannot be held
        // awake by repeated automatic attempts.
        val manualWakeInProgress = !userStopped &&
            lastActivityAt != 0L &&
            SystemClock.elapsedRealtime() - lastActivityAt <= WAKE_ACTIVE_WINDOW_MS
        val canRetry = manualWakeInProgress || wakeProbeRetries <= MAX_WAKE_PROBE_RETRIES
        if (!canRetry) {
            wakeProbeRetries = 0
            pendingWake = false
            logEvent(getString(R.string.log_camera_wake_failed))
            updateServiceState(ConnectionState.Waiting)
            currentPreferredCamera()?.let { startWatchingForCamera(it, hot = false) }
            return
        }
        updateServiceState(ConnectionState.Waiting)
        logEvent(getString(R.string.log_waking_camera_retry))
        retryJob?.cancel()
        retryJob = serviceScope.launch {
            delay(delayMs)
            retryJob = null
            if (!userStopped && _state.value == ConnectionState.Waiting) maybeStartWatching(hot = false)
        }
    }

    override fun onRetryScheduled(delayMs: Long) {
        stopKeepAlive()
        updateServiceState(ConnectionState.Waiting)
        retryJob?.cancel()
        retryJob = serviceScope.launch {
            delay(delayMs)
            retryJob = null
            if (!userStopped && _state.value == ConnectionState.Waiting) maybeStartWatching(hot = false)
        }
    }

    override fun onGeoWriteResult(result: GeoWriteResult) {
        val token = geoTransfer.pendingToken ?: return
        geoTimeoutJob?.cancel()
        geoTimeoutJob = null
        when (result) {
            GeoWriteResult.Acknowledged -> {
                if (!geoTransfer.onAcknowledged(token)) return
                val sendMilestone = pendingMilestone
                pendingMilestone = false
                publishGpsState()
                if (sendMilestone) {
                    locationMilestoneSentForConnection = true
                    milestone(ActivityKind.Location, getString(R.string.milestone_location_sent))
                }
            }
            is GeoWriteResult.Rejected -> {
                failGeoWrite(token, getString(R.string.gps_send_rejected), geoTransfer::onRejected)
            }
            is GeoWriteResult.Failed -> {
                failGeoWrite(
                    token,
                    getString(R.string.gps_send_write_failed, result.status),
                    geoTransfer::onWriteFailed
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Public commands
    // -------------------------------------------------------------------------

    fun startPairingScan() {
        userStopped = false
        pairingInProgress = true
        markUserActivity()
        retryJob?.cancel()
        stopWatchingForCamera()
        pairingSession.startPairingScan()
    }

    fun stopScan() = pairingSession.stopScan()

    fun selectDiscoveredCamera(camera: DiscoveredCamera) {
        userStopped = false
        markUserActivity()
        retryJob?.cancel()
        _activeCameraName.value = null
        availabilityScanner?.stop()
        pairingSession.selectDiscoveredCamera(camera)
    }

    fun connectToSavedCamera(camera: PairedCamera) {
        userStopped = false
        failureCount = 0
        markUserActivity()
        retryJob?.cancel()
        availabilityScanner?.stop()
        // An explicit connect is the user's "Wake camera" action: allow the standby wake
        // probe retries to run even though the automatic watcher never starts a wake itself.
        pendingWake = true
        _activeCameraName.value = camera.name
        pairingSession.connectToSavedCamera(camera)
    }

    fun startAutoExtract(camera: PairedCamera) {
        userStopped = false
        markUserActivity()
        retryJob?.cancel()
        pairingSession.startAutoExtract(camera)
    }

    /**
     * Called when the app comes to the foreground. Refresh the silent availability watcher
     * (hot=true / low-power downgrade) but do not wake a sleeping camera just because the app
     * was opened; the user can tap "Wake camera" explicitly.
     */
    fun onAppForeground() {
        appInForeground = true
        refreshLocationEnvironment()
        // Re-assert the location foreground-service type and notification copy when the UI is
        // visible again; a background restart may have fallen back to the connected-device type.
        if (settingsRepository.gpsEnabled()) {
            startForegroundCompat()
        } else {
            NotificationHelper.update(this, buildNotificationContent())
        }
        reconcileLocationTracking()
        if (userStopped || pairingInProgress || !settingsRepository.autoConnectEnabled()) return
        if (settingsRepository.loadSavedCameras().isEmpty()) {
            startRecoveryIfNeeded()
            return
        }
        if (state.value == ConnectionState.Idle || state.value == ConnectionState.Waiting ||
            state.value == ConnectionState.Standby
        ) {
            retryJob?.cancel()
            retryJob = null
            maybeStartWatching(hot = false)
        }
    }

    /**
     * Called when the activity stops and unbinds. With no active camera session the acquisition
     * policy pauses location updates; a connected camera keeps receiving updates in the
     * background.
     */
    fun onAppBackground() {
        appInForeground = false
        reconcileLocationTracking()
        NotificationHelper.update(this, buildNotificationContent())
    }

    /** Drop the saved pairing + system bond of the current/saved camera so it can be re-paired. */
    fun resetPairing() {
        pairingInProgress = false
        userStopped = false
        failureCount = 0
        pendingWake = false
        wakeProbeRetries = 0
        retryJob?.cancel()
        serviceScope.launch {
            keepAliveJob?.cancel()
            pairingSession.resetPairing()
            _activeCameraName.value = null
            updateServiceState(ConnectionState.Idle)
            maybeStartWatching()
        }
    }

    /**
     * Remove only the app-saved pairing records the user selected. Selected cameras also lose
     * their matching system Bluetooth bond; records on the camera itself are untouched.
     */
    fun removePairingData(selection: PairingDataSelection) {
        if (selection.isEmpty) return
        val activeName = _activeCameraName.value
        val activeSelected = activeName != null && activeName in selection.cameraNames
        if (activeSelected) {
            pairingInProgress = false
            userStopped = false
            failureCount = 0
            pendingWake = false
            wakeProbeRetries = 0
            retryJob?.cancel()
            availabilityScanner?.stop()
            keepAliveJob?.cancel()
        }
        pairingSession.removePairings(selection, activeName)
        _defaultCameraName.value = settingsRepository.defaultConnectCameraName()
        refreshSavedCameras()
        if (activeSelected) {
            _activeCameraName.value = null
            updateServiceState(ConnectionState.Idle)
            maybeStartWatching()
        }
    }

    fun connectWithFixedIdentity() {
        val fixed = settingsRepository.fixedIdentity()
        if (fixed == null) {
            logEvent(getString(R.string.log_fixed_identity_invalid))
            return
        }
        userStopped = false
        markUserActivity()
        retryJob?.cancel()
        availabilityScanner?.stop()
        serviceScope.launch {
            val name = settingsRepository.spoofControllerName() ?: BleHelpers.DEFAULT_CONTROLLER_NAME
            val camera = PairedCamera(
                name = name,
                address = "",
                addressType = android.bluetooth.BluetoothDevice.DEVICE_TYPE_LE,
                device = fixed.device,
                nonce = fixed.nonce ?: 0L,
                controllerName = name
            )
            pairingSession.connectWithFixedIdentity(camera)
        }
    }

    fun disconnect(userInitiated: Boolean = true) {
        userStopped = true
        pairingInProgress = false
        failureCount = 0
        pendingWake = false
        wakeProbeRetries = 0
        lastActivityAt = 0L
        retryJob?.cancel()
        endGeoTransferSession()
        serviceScope.launch {
            if (userInitiated) stopWatchingForCamera()
            pairingSession.disconnect()
            stopKeepAlive()
            updateServiceState(ConnectionState.Idle)
            _activeCameraName.value = null
            if (GpsPolicy.shouldStopServiceOnDisconnect(settingsRepository.gpsEnabled())) {
                stopLocationUpdates()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                // GPS stays on: keep the foreground service alive and let the policy decide
                // whether to keep locating (foreground) or pause (background watcher).
                startForegroundCompat()
                reconcileLocationTracking()
            }
        }
    }

    /** Apply the independent GPS switch. Returns true when the service stopped itself. */
    fun setGpsEnabled(enabled: Boolean) {
        setGpsEnabledInternal(enabled)
    }

    private fun setGpsEnabledInternal(enabled: Boolean): Boolean {
        settingsRepository.setGpsEnabled(enabled)
        _gpsEnabled.value = enabled
        reconcileLocationTracking()
        if (enabled) {
            // Recompute the foreground-service type right away so the location type is held
            // while the GPS switch is on, ready for a camera that connects in the background.
            // With no camera and in the background, acquisition itself stays paused.
            startForegroundCompat()
            return false
        }
        val cameraActive = state.value.isConnected || state.value.isInProgress
        val stopService = GpsPolicy.shouldStopServiceAfterGpsDisabled(
            gpsEnabled = enabled,
            cameraActive = cameraActive,
            userStopped = userStopped
        )
        if (stopService) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } else {
            startForegroundCompat()
        }
        return stopService
    }

    /** Send the current location right now, refusing when no usable fix is available. */
    fun sendGeoNow() {
        serviceScope.launch {
            if (!state.value.isConnected) {
                logEvent(getString(R.string.log_not_ready_cannot_send_gps))
                return@launch
            }
            if (!settingsRepository.gpsEnabled()) {
                logEvent(getString(R.string.log_gps_off_cannot_send))
                return@launch
            }
            val location = lastLocation
            val rejection = evaluateLocationQuality(location, requireFresh = false, checkAccuracy = false)
            if (location == null || rejection != null) {
                refuseManualSend(rejection ?: LocationQuality.Rejection.NoFix)
                return@launch
            }
            if (sendGeo(location, forceMilestone = true, requireFresh = false, checkAccuracy = false)) {
                logEvent(getString(R.string.gps_sending_manually))
            }
        }
    }

    /** Push the phone clock (and optionally location) to the camera now. */
    fun syncClockNow() {
        serviceScope.launch {
            if (!state.value.isConnected) {
                logEvent(getString(R.string.log_not_ready_cannot_sync))
                return@launch
            }
            syncClock(fromSessionReady = false)
        }
    }

    fun setCameraAlias(cameraName: String, alias: String?) {
        val updated = settingsRepository.updateCameraAlias(cameraName, alias) ?: return
        refreshSavedCameras()
        NotificationHelper.update(this, buildNotificationContent())
        logEvent(getString(R.string.log_camera_alias_updated, updated.displayName))
    }

    fun setDefaultCamera(camera: PairedCamera) {
        serviceScope.launch {
            val isDefault = settingsRepository.defaultConnectCameraName() == camera.name
            if (isDefault) {
                settingsRepository.setDefaultConnectCameraName(null)
                logEvent(getString(R.string.log_removed_startup_default, camera.displayName))
            } else {
                settingsRepository.setDefaultConnectCameraName(camera.name)
                logEvent(getString(R.string.log_set_startup_default, camera.displayName))
            }
            _defaultCameraName.value = settingsRepository.defaultConnectCameraName()
        }
    }

    fun deleteCamera(camera: PairedCamera) {
        serviceScope.launch {
            settingsRepository.removeCamera(camera)
            _defaultCameraName.value = settingsRepository.defaultConnectCameraName()
            refreshSavedCameras()
            logEvent(getString(R.string.log_deleted_camera, camera.displayName))
            if (settingsRepository.loadSavedCameras().isEmpty()) {
                availabilityScanner?.stop()
                if (state.value == ConnectionState.Waiting || state.value == ConnectionState.Standby) {
                    _activeCameraName.value = null
                    updateServiceState(ConnectionState.Idle)
                }
            } else {
                maybeStartWatching()
            }
        }
    }

    /** Re-evaluate the power-on watcher after the auto-connect setting changed. */
    fun onAutoConnectChanged() {
        if (settingsRepository.autoConnectEnabled()) {
            userStopped = false
            markUserActivity()
            if (settingsRepository.loadSavedCameras().isEmpty()) {
                startRecoveryIfNeeded()
            } else {
                maybeStartWatching(hot = false)
            }
        } else {
            retryJob?.cancel()
            availabilityScanner?.stop()
        }
    }

    /** Apply a new location refresh cadence immediately when GPS is enabled. */
    fun onLocationRefreshChanged() {
        if (!GpsPolicy.shouldAcquireLocation(
                settingsRepository.gpsEnabled(),
                appInForeground,
                state.value
            )
        ) return
        startLocationUpdates(sendCached = false)
        if (state.value.isConnected) startKeepAlive()
    }

    /** Re-evaluate the latest fix when the user changes the accuracy threshold. */
    fun onLocationAccuracyChanged() {
        val location = lastLocation ?: return
        val rejection = evaluateLocationQuality(location, requireFresh = false, checkAccuracy = false)
        locationStatusMachine.onFixEvaluated(rejection)
        publishGpsState()
        if (rejection == null) maybeSendGeo(location)
    }

    // -------------------------------------------------------------------------
    // Session helpers
    // -------------------------------------------------------------------------

    private fun syncClock(fromSessionReady: Boolean) {
        val sync = settingsRepository.syncClockEnabled()
        if (fromSessionReady && !sync) return
        val location = lastLocation
        val rejection = evaluateLocationQuality(location, requireFresh = false, checkAccuracy = false)
        pairingSession.writeTime()
        milestone(ActivityKind.Clock, getString(R.string.milestone_clock_synced))
        if (!settingsRepository.gpsEnabled()) {
            if (!fromSessionReady) logEvent(getString(R.string.log_gps_off_cannot_send))
            return
        }
        if (location != null && rejection == null) {
            sendGeo(location, forceMilestone = true, requireFresh = false, checkAccuracy = false)
        } else if (!fromSessionReady) {
            // The manual "Sync clock & location" still synced the clock; explain why location was skipped.
            refuseManualSend(rejection ?: LocationQuality.Rejection.NoFix)
        }
    }

    // -------------------------------------------------------------------------
    // Camera power-on watcher
    // -------------------------------------------------------------------------

    /**
     * Called by the availability watcher when the saved camera advertises. Returns true when
     * we start connecting (the watcher should stop scanning), false when the camera is in
     * powered-on standby and we intentionally leave it asleep (keep scanning for a real wake).
     */
    private fun onCameraPoweredOn(
        camera: PairedCamera,
        address: String,
        advertisedId: Long?,
        standby: Boolean?
    ): Boolean {
        if (state.value != ConnectionState.Idle && state.value != ConnectionState.Waiting &&
            state.value != ConnectionState.Standby
        ) return false
        if (userStopped || !settingsRepository.autoConnectEnabled()) return false
        if (standby == true) {
            if (!pendingWake) {
                // Camera is asleep (screen off, Bluetooth still listening). Do not wake it
                // automatically just because it advertises; a half-press flips the advertisement
                // to awake, and the explicit "Wake camera" action starts a manual attempt.
                if (state.value != ConnectionState.Standby) {
                    _activeCameraName.value = camera.name
                    updateServiceState(ConnectionState.Standby)
                    logEvent(getString(R.string.log_camera_in_standby, camera.displayName))
                    milestone(ActivityKind.Info, getString(R.string.milestone_camera_standby, camera.displayName))
                }
                return false
            }
            pendingWake = true
            _activeCameraName.value = camera.name
            logEvent(getString(R.string.camera_waking_over_bluetooth, camera.displayName))
            milestone(ActivityKind.Info, getString(R.string.milestone_waking_camera, camera.displayName))
        } else if (!pendingWake) {
            // Awake advertisement: camera was switched on or the user half-pressed the shutter.
            logEvent(getString(R.string.camera_found_connecting, camera.displayName))
            milestone(ActivityKind.Info, getString(R.string.milestone_camera_on, camera.displayName))
        }
        pairingInProgress = false
        _activeCameraName.value = camera.name
        // The connection attempt transitions to Connecting/Reconnecting, which the policy
        // treats as an active camera session and starts location updates during the BLE
        // handshake (~2-4s), so a fresh fix is ready by the time the session is usable.
        pairingSession.connectToAdvertisedCamera(camera, address, advertisedId)
        return true
    }

    /** Start watching for the preferred saved camera whenever the app is idle. */
    private fun maybeStartWatching(hot: Boolean = false) {
        if (state.value != ConnectionState.Idle && state.value != ConnectionState.Waiting &&
            state.value != ConnectionState.Standby
        ) return
        if (userStopped) return
        if (!settingsRepository.autoConnectEnabled()) return
        if (!hasBluetoothPermission()) return
        if (retryJob?.isActive == true) return
        val cameras = settingsRepository.loadSavedCameras()
        if (cameras.isEmpty()) return
        val defaultName = settingsRepository.defaultConnectCameraName()
        val preferred = defaultName?.let { n -> cameras.firstOrNull { it.name == n } }
            ?: if (cameras.size == 1) cameras.first() else null
        if (preferred == null) {
            logEvent(getString(R.string.log_multiple_cameras_no_default))
            return
        }
        startWatchingForCamera(preferred, hot)
    }

    /**
     * With no saved cameras (typically right after a reinstall), look for a camera still
     * advertising this device's stable controller identity and recover the pairing.
     */
    private fun startRecoveryIfNeeded() {
        if (userStopped || pairingInProgress) return
        if (!settingsRepository.autoConnectEnabled()) return
        if (settingsRepository.loadSavedCameras().isNotEmpty()) return
        if (settingsRepository.isAutoRecoveryBlocked()) return
        if (!hasBluetoothPermission()) return
        if (state.value != ConnectionState.Idle) return
        pairingSession.startRecoveryScan()
    }

    private fun startWatchingForCamera(camera: PairedCamera, hot: Boolean = false) {
        _activeCameraName.value = camera.name
        availabilityScanner?.start(listOf(camera), hot = hot)
        updateServiceState(ConnectionState.Waiting)
        logEvent(getString(R.string.log_watching_for_camera, camera.displayName))
    }

    private fun stopWatchingForCamera() {
        availabilityScanner?.stop()
    }

    private fun currentPreferredCamera(): PairedCamera? {
        val cameras = settingsRepository.loadSavedCameras()
        if (cameras.isEmpty()) return null
        val active = _activeCameraName.value
        if (active != null) cameras.firstOrNull { it.name == active }?.let { return it }
        val defaultName = settingsRepository.defaultConnectCameraName()
        return defaultName?.let { n -> cameras.firstOrNull { it.name == n } }
            ?: if (cameras.size == 1) cameras.first() else null
    }

    // -------------------------------------------------------------------------
    // Location / GPS
    // -------------------------------------------------------------------------

    private fun handleLocation(location: Location) {
        lastLocation = location
        val now = System.currentTimeMillis()
        val rejection = evaluateLocationQuality(
            location,
            now,
            requireFresh = false,
            checkAccuracy = false
        )
        locationStatusMachine.onFixEvaluated(rejection)
        recordFix(location, now)
        if (rejection == null) maybeSendGeo(location)
    }

    /** Publish a fix's displayable fields. */
    private fun recordFix(location: Location, now: Long) {
        _gpsState.update {
            it.copy(
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMeters = location.accuracy,
                altitudeMeters = LocationFix.altitudeMeters(
                    hasAltitude = location.hasAltitude(),
                    altitude = location.altitude,
                    hasVerticalAccuracy = location.hasVerticalAccuracy(),
                    verticalAccuracyMeters = location.verticalAccuracyMeters
                ),
                lastFixTime = now,
                status = locationStatusMachine.status
            )
        }
    }

    private fun maybeSendGeo(location: Location) {
        if (!GpsPolicy.canSendGeo(settingsRepository.gpsEnabled(), state.value)) return
        if (geoTransfer.isPaused || geoTransfer.isSending) return
        val now = System.currentTimeMillis()
        val rejection = evaluateLocationQuality(location, now)
        if (rejection != null) return
        val mode = settingsRepository.locationRefreshMode()
        val last = geoTransfer.lastSentLocation
        val lastSentTime = geoTransfer.lastSentTime ?: 0L
        val distance = if (last != null) distanceMeters(last, location) else Float.MAX_VALUE
        if (last == null || distance > mode.minSendDistanceM || now - lastSentTime > mode.maxSendIntervalMs) {
            sendGeo(location)
        }
    }

    private fun sendGeo(
        location: Location,
        forceMilestone: Boolean = false,
        requireFresh: Boolean = true,
        checkAccuracy: Boolean = true
    ): Boolean {
        if (!GpsPolicy.canSendGeo(settingsRepository.gpsEnabled(), state.value)) return false
        val rejection = evaluateLocationQuality(
            location,
            requireFresh = requireFresh,
            checkAccuracy = checkAccuracy
        )
        if (rejection != null) return false
        val token = geoTransfer.beginSend(GeoFix(location.latitude, location.longitude)) ?: return false
        pendingMilestone = forceMilestone || !locationMilestoneSentForConnection
        val altitude = LocationFix.altitudeMeters(
            hasAltitude = location.hasAltitude(),
            altitude = location.altitude,
            hasVerticalAccuracy = location.hasVerticalAccuracy(),
            verticalAccuracyMeters = location.verticalAccuracyMeters
        ) ?: 0.0
        val payload = GeoPayloadGenerator.build(
            latitude = location.latitude,
            longitude = location.longitude,
            altitude = altitude,
            timestamp = ZonedDateTime.now(ZoneOffset.UTC)
        )
        pairingSession.writeGeo(payload)
        publishGpsState()
        updateServiceState(ConnectionState.Busy)
        logEvent(getString(R.string.log_gps_sending_coords, location.latitude, location.longitude))
        scheduleGeoWriteTimeout(token)
        return true
    }

    private fun distanceMeters(from: GeoFix, to: Location): Float {
        val results = FloatArray(1)
        Location.distanceBetween(from.latitude, from.longitude, to.latitude, to.longitude, results)
        return results[0]
    }

    private fun failGeoWrite(token: Long, reason: String, fail: (Long, String) -> Boolean) {
        if (!fail(token, reason)) return
        pendingMilestone = false
        publishGpsState()
        val message = getString(R.string.gps_not_sent, reason)
        logEvent(message)
        milestone(ActivityKind.Error, message)
    }

    private fun scheduleGeoWriteTimeout(token: Long) {
        geoTimeoutJob?.cancel()
        geoTimeoutJob = serviceScope.launch {
            delay(GEO_WRITE_TIMEOUT_MS)
            if (geoTransfer.pendingToken != token) return@launch
            val reason = getString(R.string.gps_send_timeout)
            if (!geoTransfer.onTimedOut(token, reason)) return@launch
            geoTimeoutJob = null
            pendingMilestone = false
            publishGpsState()
            if (state.value is ConnectionState.Busy) {
                updateServiceState(ConnectionState.Ready)
            }
            val message = getString(R.string.gps_not_sent, reason)
            logEvent(getString(R.string.log_gps_write_timeout))
            logEvent(message)
            milestone(ActivityKind.Error, message)
        }
    }

    private fun Location.toQualityFix(): LocationQuality.Fix = LocationQuality.Fix(
        latitude = latitude,
        longitude = longitude,
        // Android fixes without a vertical solution report hasAltitude/hasVerticalAccuracy false;
        // treat those as invalid so they are rejected like iOS's negative verticalAccuracy.
        altitudeMeters = if (hasAltitude()) altitude else null,
        horizontalAccuracyMeters = accuracy,
        verticalAccuracyMeters = if (hasVerticalAccuracy()) verticalAccuracyMeters else null,
        timestampMs = time
    )

    private fun evaluateLocationQuality(
        location: Location?,
        nowMs: Long = System.currentTimeMillis(),
        requireFresh: Boolean = true,
        checkAccuracy: Boolean = true
    ): LocationQuality.Rejection? = LocationQuality.rejection(
        location?.toQualityFix(),
        nowMs,
        settingsRepository.locationAccuracy().meters,
        requireFresh,
        checkAccuracy
    )

    private fun refuseManualSend(rejection: LocationQuality.Rejection) {
        locationStatusMachine.onFixEvaluated(rejection)
        _gpsState.update {
            it.copy(status = locationStatusMachine.status)
        }
        val message = when (rejection) {
            LocationQuality.Rejection.NoFix, LocationQuality.Rejection.InvalidCoordinates ->
                getString(R.string.gps_send_refused_no_fix)
            LocationQuality.Rejection.Stale ->
                getString(R.string.gps_send_refused_stale)
            is LocationQuality.Rejection.AccuracyTooLow ->
                getString(R.string.gps_send_refused_accuracy, rejection.maximumMeters)
            LocationQuality.Rejection.Altitude ->
                getString(R.string.gps_send_refused_altitude)
        }
        logEvent(message)
    }

    private fun publishGpsState() {
        _gpsState.update {
            it.copy(
                lastSentTime = geoTransfer.lastSentTime,
                transferState = geoTransfer.transferState,
                sentCount = geoTransfer.sentCount,
                status = locationStatusMachine.status
            )
        }
    }

    private fun resetGeoTransferForConnection() {
        geoTimeoutJob?.cancel()
        geoTimeoutJob = null
        geoTransfer.resetForConnection()
        pendingMilestone = false
        publishGpsState()
    }

    private fun endGeoTransferSession() {
        geoTimeoutJob?.cancel()
        geoTimeoutJob = null
        geoTransfer.onConnectionEnded()
        pendingMilestone = false
        publishGpsState()
    }

    /**
     * Single reconcile path for location acquisition. Evaluates the policy from the GPS
     * switch, app foreground state and current connection state, then starts or stops
     * LocationManager updates, the keep-alive send loop and the paused status accordingly.
     */
    private fun reconcileLocationTracking() {
        val gpsEnabled = settingsRepository.gpsEnabled()
        val connection = state.value
        val acquire = GpsPolicy.shouldAcquireLocation(gpsEnabled, appInForeground, connection)
        if (!acquire) {
            stopKeepAlive()
            if (locationManager != null) stopLocationUpdates()
            if (gpsEnabled) {
                // GPS is on but acquisition is deferred by policy: keep the status distinct
                // from the user turning the switch off. The last fix stays in memory.
                locationStatusMachine.pause()
            } else {
                locationStatusMachine.stop()
            }
            publishGpsState()
            return
        }
        if (locationManager == null) {
            startLocationUpdates(sendCached = false)
        }
        if (connection.isConnected) {
            if (keepAliveJob == null) startKeepAlive()
        } else {
            stopKeepAlive()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates(sendCached: Boolean = true) {
        stopLocationUpdates()
        val permission = currentLocationPermission()
        val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null) {
            locationStatusMachine.start(permission, servicesEnabled = false)
            locationStatusMachine.fail(getString(R.string.log_no_location_source))
            publishGpsState()
            logEvent(getString(R.string.log_no_location_source))
            return
        }
        val servicesEnabled = lm.isLocationEnabled
        locationStatusMachine.start(permission, servicesEnabled)
        if (permission == LocationPermission.Denied) {
            publishGpsState()
            logEvent(getString(R.string.log_missing_location_permission))
            return
        }
        if (!servicesEnabled) {
            publishGpsState()
            logEvent(getString(R.string.log_location_services_disabled))
            return
        }
        val providers = selectLocationProviders(
            permission = permission,
            hasGpsProvider = lm.getProvider(LocationManager.GPS_PROVIDER) != null,
            hasNetworkProvider = lm.getProvider(LocationManager.NETWORK_PROVIDER) != null
        )
        if (providers.isEmpty) {
            locationStatusMachine.fail(getString(R.string.log_no_location_source))
            publishGpsState()
            logEvent(getString(R.string.log_no_location_source))
            return
        }

        val mode = settingsRepository.locationRefreshMode()
        val maximumAccuracyMeters = settingsRepository.locationAccuracy().meters
        val gpsInterval = mode.gpsIntervalMs
        val networkInterval = maxOf(mode.gpsIntervalMs, 15_000L)
        publishGpsState()
        try {
            val now = System.currentTimeMillis()
            val cachedCandidates = listOf(
                lastLocation,
                if (providers.requestNetwork) {
                    lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                } else null,
                if (providers.requestGps) {
                    lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                } else null
            ).filterNotNull()
            // Cached fixes ignore age and the accuracy threshold here: a stationary phone
            // reuses its last known location for the next connection instead of waiting for
            // a live update. The threshold still gates continuous automatic sends.
            lastLocation = LocationQuality.selectBestUsable(
                cachedCandidates,
                now,
                maximumAccuracyMeters,
                requireFresh = false,
                checkAccuracy = false
            ) { it.toQualityFix() }
            val selected = lastLocation
            if (selected != null) {
                locationStatusMachine.onFixEvaluated(null)
                recordFix(selected, now)
            } else if (cachedCandidates.isNotEmpty()) {
                val best = cachedCandidates.minByOrNull { it.accuracy } ?: cachedCandidates.first()
                locationStatusMachine.onFixEvaluated(
                    LocationQuality.rejection(
                        best.toQualityFix(),
                        now,
                        maximumAccuracyMeters,
                        requireFresh = false,
                        checkAccuracy = false
                    )
                )
            } else {
                locationStatusMachine.onFixEvaluated(LocationQuality.Rejection.NoFix)
            }
            publishGpsState()
            if (sendCached) {
                selected?.let { sendGeo(it, requireFresh = false, checkAccuracy = false) }
            }

            val executor = ContextCompat.getMainExecutor(this)
            @Suppress("DEPRECATION")
            val legacyRequest: (String, Long, Float, LocationListener) -> Unit = { provider, interval, dist, listener ->
                lm.requestLocationUpdates(provider, interval, dist, listener, Looper.getMainLooper())
            }
            val requestProvider: (String, Long, Float) -> Unit = { provider, interval, dist ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    lm.requestLocationUpdates(provider, interval, dist, executor, locationListener)
                } else {
                    legacyRequest(provider, interval, dist, locationListener)
                }
            }
            locationManager = lm
            if (providers.requestGps) {
                try {
                    requestProvider(LocationManager.GPS_PROVIDER, gpsInterval, mode.gpsMinDistanceM)
                } catch (e: SecurityException) {
                    logEvent(getString(R.string.log_missing_location_permission))
                }
            }
            if (providers.requestNetwork) {
                try {
                    requestProvider(LocationManager.NETWORK_PROVIDER, networkInterval, mode.gpsMinDistanceM)
                } catch (e: SecurityException) {
                    locationStatusMachine.updateEnvironment(currentLocationPermission(), servicesEnabled)
                    publishGpsState()
                    logEvent(getString(R.string.log_missing_location_permission))
                }
            }
            logEvent(getString(R.string.log_location_tracking_enabled))
        } catch (e: SecurityException) {
            locationStatusMachine.updateEnvironment(currentLocationPermission(), servicesEnabled)
            publishGpsState()
            try {
                locationManager?.removeUpdates(locationListener)
            } catch (_: Exception) {
            }
            locationManager = null
            logEvent(getString(R.string.log_missing_location_permission))
        }
    }

    private fun stopLocationUpdates() {
        try {
            locationManager?.removeUpdates(locationListener)
        } catch (_: Exception) {
        }
        locationManager = null
        locationStatusMachine.stop()
        publishGpsState()
    }

    private fun startKeepAlive() {
        stopKeepAlive()
        if (!GpsPolicy.shouldAcquireLocation(
                settingsRepository.gpsEnabled(),
                appInForeground,
                state.value
            )
        ) return
        keepAliveJob = serviceScope.launch {
            while (isActive) {
                val mode = settingsRepository.locationRefreshMode()
                delay(mode.keepAliveIntervalMs)
                val loc = lastLocation
                if (loc != null &&
                    GpsPolicy.canSendGeo(settingsRepository.gpsEnabled(), state.value) &&
                    !geoTransfer.isPaused &&
                    !geoTransfer.isSending &&
                    evaluateLocationQuality(loc) == null &&
                    System.currentTimeMillis() - (geoTransfer.lastSentTime ?: 0L) >= mode.maxSendIntervalMs
                ) {
                    sendGeo(loc)
                }
            }
        }
    }

    private fun stopKeepAlive() {
        keepAliveJob?.cancel()
        keepAliveJob = null
    }

    /** Permission or system location settings may have changed while the app was in the background. */
    private fun refreshLocationEnvironment() {
        if (locationManager == null) return
        val previous = locationStatusMachine.status
        val servicesEnabled = (getSystemService(Context.LOCATION_SERVICE) as? LocationManager)
            ?.isLocationEnabled == true
        locationStatusMachine.updateEnvironment(currentLocationPermission(), servicesEnabled)
        publishGpsState()
        val blocked = previous == LocationStatus.ServicesDisabled ||
            previous == LocationStatus.AuthorizationDenied
        val nowBlocked = locationStatusMachine.status == LocationStatus.ServicesDisabled ||
            locationStatusMachine.status == LocationStatus.AuthorizationDenied
        if (blocked && !nowBlocked &&
            GpsPolicy.shouldAcquireLocation(
                settingsRepository.gpsEnabled(),
                appInForeground,
                state.value
            )
        ) {
            startLocationUpdates(sendCached = false)
        }
    }

    // -------------------------------------------------------------------------
    // Startup auto-reconnect
    // -------------------------------------------------------------------------

    private fun autoReconnectLastCamera() {
        if (state.value != ConnectionState.Idle) return
        if (!hasBluetoothPermission()) return
        val cameras = settingsRepository.loadSavedCameras()
        if (cameras.isEmpty()) {
            startRecoveryIfNeeded()
            return
        }
        userStopped = false
        if (!settingsRepository.autoConnectEnabled()) {
            _activeCameraName.value = settingsRepository.defaultConnectCameraName()
                ?: cameras.firstOrNull()?.name
            return
        }
        val defaultName = settingsRepository.defaultConnectCameraName()
        val camera = defaultName?.let { name -> cameras.firstOrNull { it.name == name } }
            ?: if (cameras.size == 1) cameras.first() else null
            ?: run {
                logEvent(getString(R.string.log_multiple_cameras_no_default))
                return
            }
        failureCount = 0
        lastLostAt = 0L
        markUserActivity()
        _activeCameraName.value = camera.name
        logEvent(getString(R.string.log_service_reconnect, camera.displayName))
        // Low-power watcher only: if the camera is already awake it advertises and we connect
        // within seconds; a sleeping camera stays asleep until the user wakes it.
        startWatchingForCamera(camera, hot = false)
    }

    private fun hasBluetoothPermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }

    // -------------------------------------------------------------------------
    // Foreground service
    // -------------------------------------------------------------------------

    private fun startForegroundCompat() {
        val notification = NotificationHelper.build(this, buildNotificationContent())
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            startForeground(NotificationHelper.NOTIFICATION_ID, notification)
            return
        }
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        // Keep the location foreground-service type for as long as the GPS switch is on, even
        // while acquisition is paused in the background, so a camera connecting later can
        // resume requestLocationUpdates without starting a location FGS from the background
        // on Android 14+. Battery is saved by stopping LocationManager requests, not by
        // dropping the type.
        if (settingsRepository.gpsEnabled() && hasLocationPermission()) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        }
        if (startForegroundWithType(notification, type)) return
        val fallbackType = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        if (!startForegroundWithType(notification, fallbackType)) {
            Log.w(TAG, "startForeground(connectedDevice) failed too")
            stopSelf()
        }
    }

    /**
     * Starting or updating a location foreground service can be denied on Android 14+ when
     * location permission is missing or the app is in the background; report the failure so
     * callers can fall back to the connected-device type instead of crashing.
     */
    private fun startForegroundWithType(notification: android.app.Notification, type: Int): Boolean {
        return try {
            startForeground(NotificationHelper.NOTIFICATION_ID, notification, type)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "startForeground(type=$type) failed: ${e.message}")
            false
        } catch (e: android.app.ForegroundServiceStartNotAllowedException) {
            Log.w(TAG, "startForeground(type=$type) not allowed: ${e.message}")
            false
        }
    }

    private fun buildNotificationContent(): NotificationContent {
        val connection = _state.value
        return when (
            GpsPolicy.notificationMode(
                settingsRepository.gpsEnabled(),
                appInForeground,
                connection
            )
        ) {
            ServiceNotificationMode.GpsOnly -> NotificationContent(
                title = getString(R.string.notif_gps_only_title),
                text = if (connection is ConnectionState.Idle) {
                    getString(R.string.notif_gps_only_no_camera)
                } else {
                    connection.label(this)
                },
                commands = listOf(NotificationCommand.DisableGps)
            )
            ServiceNotificationMode.Camera -> NotificationContent(
                title = connection.label(this),
                text = activeCameraDisplayName() ?: cameraInfo.value.model,
                commands = listOf(NotificationCommand.Disconnect)
            )
        }
    }

    private fun currentLocationPermission(): LocationPermission {
        val fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return LocationPermission.fromGrants(fine, coarse)
    }

    private fun hasLocationPermission(): Boolean =
        currentLocationPermission() != LocationPermission.Denied

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun displayNameFor(cameraName: String?): String? {
        if (cameraName.isNullOrBlank()) return null
        return savedCameras.value.firstOrNull { it.name == cameraName }?.displayName ?: cameraName
    }

    private fun activeCameraDisplayName(): String? = displayNameFor(_activeCameraName.value)

    private fun updateServiceState(newState: ConnectionState) {
        val old = _state.value
        _state.value = newState
        // Every connection-state transition re-evaluates acquisition: Connecting/Reconnecting/
        // Bonding start location updates for a background wake, while Waiting/Standby/Error/Idle
        // in the background stop them.
        reconcileLocationTracking()
        NotificationHelper.update(this, buildNotificationContent())
        // Automatic failures never loop immediately: show the error briefly, settle into
        // calm waiting, then retry with exponential backoff (5s, 10s, ... up to 5min).
        if (newState is ConnectionState.Error) {
            pendingWake = false
            wakeProbeRetries = 0
        }
        if (newState is ConnectionState.Error && !pairingInProgress && !userStopped &&
            settingsRepository.autoConnectEnabled() && currentPreferredCamera() != null
        ) {
            stopKeepAlive()
            failureCount++
            val backoff = backoffMs(failureCount)
            milestone(ActivityKind.Error, getString(R.string.milestone_retrying))
            retryJob?.cancel()
            retryJob = serviceScope.launch {
                delay(ERROR_VISIBLE_MS)
                if (_state.value is ConnectionState.Error) {
                    updateServiceState(ConnectionState.Waiting)
                    delay((backoff - ERROR_VISIBLE_MS).coerceAtLeast(0))
                    retryJob = null
                    if (_state.value == ConnectionState.Waiting && !userStopped) {
                        maybeStartWatching(hot = false)
                    }
                }
            }
        }
        if (old != newState && newState == ConnectionState.Idle && !userStopped) {
            maybeStartWatching()
        }
    }

    private fun scheduleRetry(delayMs: Long) {
        updateServiceState(ConnectionState.Waiting)
        retryJob?.cancel()
        retryJob = serviceScope.launch {
            delay(delayMs)
            retryJob = null
            if (_state.value == ConnectionState.Waiting && !userStopped) {
                maybeStartWatching(hot = false)
            }
        }
    }

    private fun backoffMs(attempt: Int): Long {
        val shift = (attempt - 1).coerceIn(0, 6)
        return (RETRY_BASE_MS shl shift).coerceAtMost(RETRY_MAX_MS)
    }

    /**
     * Remember real user activity (manual connect / Wake camera / successful awake session).
     * A short window after activity allows a manually initiated wake probe to keep retrying,
     * while completely passive standby never starts a wake on its own.
     */
    private fun markUserActivity() {
        lastActivityAt = SystemClock.elapsedRealtime()
    }

    private fun milestone(kind: ActivityKind, text: String, minIntervalMs: Long = 0) {
        val now = System.currentTimeMillis()
        val last = lastMilestoneAt[kind]
        if (minIntervalMs > 0 && last != null && now - last < minIntervalMs) return
        lastMilestoneAt[kind] = now
        _activityEvents.update { (listOf(ActivityEvent(kind, text, now)) + it).take(20) }
    }

    private fun logEvent(message: String) {
        _events.tryEmit(message)
    }

    inner class LocalBinder : Binder() {
        val service: CameraConnectionService
            get() = this@CameraConnectionService
    }

    companion object {
        const val ACTION_KEEP_ALIVE = "info.skyblond.nsp.KEEP_ALIVE"
        private const val GEO_WRITE_TIMEOUT_MS = 10_000L
        private const val SLEEP_GRACE_MS = 2_000L
        private const val WAKE_ACTIVE_WINDOW_MS = 5 * 60_000L
        private const val MAX_WAKE_PROBE_RETRIES = 2
        private const val ERROR_VISIBLE_MS = 3_000L
        private const val RETRY_BASE_MS = 5_000L
        private const val RETRY_MAX_MS = 300_000L
        private const val REPEAT_LOSS_WINDOW_MS = 30_000L
    }
}
