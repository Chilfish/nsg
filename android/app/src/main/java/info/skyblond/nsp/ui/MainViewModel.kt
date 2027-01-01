package info.skyblond.nsp.ui

import android.annotation.SuppressLint
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import info.skyblond.nsp.BuildConfig
import info.skyblond.nsp.ble.CameraInfo
import info.skyblond.nsp.data.DiscoveredCamera
import info.skyblond.nsp.data.LocationAccuracy
import info.skyblond.nsp.data.LocationRefreshMode
import info.skyblond.nsp.data.PairedCamera
import info.skyblond.nsp.data.PairingDataSelection
import info.skyblond.nsp.data.SettingsRepository
import info.skyblond.nsp.map.MapSource
import info.skyblond.nsp.map.MapSources
import info.skyblond.nsp.service.ActivityEvent
import info.skyblond.nsp.service.CameraConnectionService
import info.skyblond.nsp.service.ConnectionState
import info.skyblond.nsp.service.GpsState
import info.skyblond.nsp.update.UpdateCenter
import info.skyblond.nsp.update.UpdateSnapshot
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

@SuppressLint("StaticFieldLeak")
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application)

    private val updateCenter = UpdateCenter(
        context = application,
        currentVersionName = BuildConfig.VERSION_NAME,
        scope = viewModelScope
    )

    private var service: CameraConnectionService? = null

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    val updateState: StateFlow<UpdateSnapshot> = updateCenter.state

    private var startedService = false
    private val serviceJobs = mutableListOf<Job>()

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val localBinder = binder as? CameraConnectionService.LocalBinder ?: return
            service = localBinder.service
            applyServiceSnapshot(localBinder.service)
            collectServiceData()
            // Returning to the app is a strong signal that the user is about to shoot:
            // let the service wake a sleeping camera right away.
            service?.onAppForeground()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            _uiState.update { it.copy(serviceBound = false) }
            serviceJobs.forEach { it.cancel() }
            serviceJobs.clear()
        }
    }

    init {
        loadSettings()
    }

    private fun loadSettings() {
        _uiState.update {
            it.copy(
                autoConnect = settingsRepository.autoConnectEnabled(),
                syncClock = settingsRepository.syncClockEnabled(),
                gpsEnabled = settingsRepository.gpsEnabled(),
                spoofName = settingsRepository.spoofControllerName() ?: "",
                fixedDeviceId = settingsRepository.fixedDeviceIdRaw() ?: "",
                locationRefreshMode = settingsRepository.locationRefreshMode(),
                locationAccuracy = settingsRepository.locationAccuracy(),
                showMapPreview = settingsRepository.mapPreviewEnabled(),
                mapSource = settingsRepository.mapSource(),
                mapPrivacyMask = settingsRepository.mapPrivacyMaskEnabled()
            )
        }
    }

    fun startAndBindService() {
        val context = getApplication<Application>()
        if (!startedService) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, CameraConnectionService::class.java)
            )
            startedService = true
        }
        val bound = context.bindService(
            Intent(context, CameraConnectionService::class.java),
            serviceConnection,
            Context.BIND_AUTO_CREATE
        )
        if (!bound) {
            // Without a service there will be no snapshot; leave the skeleton instead of waiting forever.
            _uiState.update { it.copy(initialLoadComplete = true) }
        }
    }

    fun unbindService() {
        val context = getApplication<Application>()
        try {
            // The activity is stopping: let the service pause background acquisition when no
            // camera session is active.
            service?.onAppBackground()
            service?.let { context.unbindService(serviceConnection) }
        } catch (_: IllegalArgumentException) {
            // already unbound
        } finally {
            serviceJobs.forEach { it.cancel() }
            serviceJobs.clear()
            service = null
            startedService = false
            _uiState.update { it.copy(serviceBound = false) }
        }
    }

    /**
     * Copies the service's current StateFlow snapshots into [UiState] and only then marks the
     * initial load complete. Home renders its skeleton until this flag is set; ongoing flow
     * collectors are started afterwards and keep the state current.
     */
    private fun applyServiceSnapshot(svc: CameraConnectionService) {
        val savedCameras = svc.savedCameras.value
        if (savedCameras.isNotEmpty()) loadSettings()
        _uiState.update {
            it.copy(
                serviceBound = true,
                connectionState = svc.state.value,
                discoveredCameras = svc.discoveredCameras.value,
                savedCameras = savedCameras,
                defaultCameraName = svc.defaultCameraName.value,
                activeCameraName = svc.activeCameraName.value,
                gpsState = svc.gpsState.value,
                gpsEnabled = svc.gpsEnabled.value,
                cameraInfo = svc.cameraInfo.value,
                activityEvents = svc.activityEvents.value,
                initialLoadComplete = true
            )
        }
    }

    private fun collectServiceData() {
        val svc = service ?: return
        serviceJobs.forEach { it.cancel() }
        serviceJobs.clear()

        svc.state
            .onEach { state -> _uiState.update { it.copy(connectionState = state) } }
            .launchIn(viewModelScope)
            .also { serviceJobs.add(it) }

        svc.discoveredCameras
            .onEach { list -> _uiState.update { it.copy(discoveredCameras = list) } }
            .launchIn(viewModelScope)
            .also { serviceJobs.add(it) }

        svc.savedCameras
            .onEach { list ->
                _uiState.update { it.copy(savedCameras = list) }
                // Pairing/recovery may have generated the controller name or changed the fixed ID.
                if (list.isNotEmpty()) loadSettings()
            }
            .launchIn(viewModelScope)
            .also { serviceJobs.add(it) }

        svc.defaultCameraName
            .onEach { name -> _uiState.update { it.copy(defaultCameraName = name) } }
            .launchIn(viewModelScope)
            .also { serviceJobs.add(it) }

        svc.gpsState
            .onEach { gps -> _uiState.update { it.copy(gpsState = gps) } }
            .launchIn(viewModelScope)
            .also { serviceJobs.add(it) }

        svc.gpsEnabled
            .onEach { enabled -> _uiState.update { it.copy(gpsEnabled = enabled) } }
            .launchIn(viewModelScope)
            .also { serviceJobs.add(it) }

        svc.cameraInfo
            .onEach { info -> _uiState.update { it.copy(cameraInfo = info) } }
            .launchIn(viewModelScope)
            .also { serviceJobs.add(it) }

        svc.activeCameraName
            .onEach { name -> _uiState.update { it.copy(activeCameraName = name) } }
            .launchIn(viewModelScope)
            .also { serviceJobs.add(it) }

        svc.events
            .onEach { message ->
                _uiState.update { state ->
                    val events = (listOf(message) + state.lastEvents).take(100)
                    state.copy(lastEvents = events)
                }
            }
            .launchIn(viewModelScope)
            .also { serviceJobs.add(it) }

        svc.activityEvents
            .onEach { events -> _uiState.update { it.copy(activityEvents = events) } }
            .launchIn(viewModelScope)
            .also { serviceJobs.add(it) }
    }

    // -------------------------------------------------------------------------
    // Pairing
    // -------------------------------------------------------------------------

    fun onPairClicked() {
        ensureServiceStarted()
        service?.startPairingScan()
    }

    fun onPairAgainClicked() {
        ensureServiceStarted()
        service?.startPairingScan()
    }

    fun onPairCancelled() {
        service?.stopScan()
    }

    fun onDiscoveredCameraSelected(camera: DiscoveredCamera) {
        service?.selectDiscoveredCamera(camera)
    }

    // -------------------------------------------------------------------------
    // Connection
    // -------------------------------------------------------------------------

    fun onConnectClicked(camera: PairedCamera) {
        ensureServiceStarted()
        service?.connectToSavedCamera(camera)
    }

    fun onDisconnectClicked() {
        service?.disconnect()
        if (!settingsRepository.gpsEnabled()) startedService = false
    }

    fun onSyncNowClicked() {
        service?.syncClockNow()
    }

    fun onSendLocationClicked() {
        service?.sendGeoNow()
    }

    // -------------------------------------------------------------------------
    // Cameras
    // -------------------------------------------------------------------------

    fun onAutoExtractClicked(camera: PairedCamera) {
        ensureServiceStarted()
        service?.startAutoExtract(camera)
    }

    fun onSetDefaultCamera(camera: PairedCamera) {
        service?.setDefaultCamera(camera)
    }

    fun onDeleteCamera(camera: PairedCamera) {
        service?.deleteCamera(camera)
    }

    fun onCameraAliasChanged(camera: PairedCamera, alias: String) {
        val normalized = PairedCamera.normalizeAlias(alias)
        if (service != null) {
            service?.setCameraAlias(camera.name, normalized)
        } else {
            settingsRepository.updateCameraAlias(camera.name, normalized)
        }
        _uiState.update { state ->
            state.copy(
                savedCameras = state.savedCameras.map { saved ->
                    if (saved.name == camera.name) saved.copy(alias = normalized) else saved
                }
            )
        }
    }

    fun onResetPairingClicked() {
        ensureServiceStarted()
        service?.resetPairing()
    }

    fun onRemovePairingData(selection: PairingDataSelection) {
        if (selection.isEmpty) return
        val svc = service
        if (svc != null) {
            svc.removePairingData(selection)
        } else {
            val cameras = settingsRepository.loadSavedCameras()
            cameras.filter { it.name in selection.cameraNames }
                .forEach { settingsRepository.removeCamera(it) }
            if (selection.removeControllerName) settingsRepository.clearSpoofControllerName()
            if (selection.removeFixedId) settingsRepository.setFixedDeviceId(null)
            if (settingsRepository.loadSavedCameras().isEmpty()) {
                settingsRepository.blockAutoRecovery()
            }
        }
        loadSettings()
        _uiState.update { state ->
            val activeRemoved = state.activeCameraName?.let { it in selection.cameraNames } == true
            state.copy(
                savedCameras = state.savedCameras.filterNot { it.name in selection.cameraNames },
                defaultCameraName = state.defaultCameraName?.takeIf { it !in selection.cameraNames },
                activeCameraName = state.activeCameraName?.takeIf { it !in selection.cameraNames },
                discoveredCameras = if (activeRemoved) emptyList() else state.discoveredCameras,
                connectionState = if (activeRemoved) ConnectionState.Idle else state.connectionState
            )
        }
    }

    fun onConnectWithFixedIdClicked() {
        ensureServiceStarted()
        service?.connectWithFixedIdentity()
    }

    // -------------------------------------------------------------------------
    // Settings
    // -------------------------------------------------------------------------

    fun setAutoConnect(enabled: Boolean) {
        settingsRepository.setAutoConnectEnabled(enabled)
        _uiState.update { it.copy(autoConnect = enabled) }
        service?.onAutoConnectChanged()
    }

    fun setSyncClock(enabled: Boolean) {
        settingsRepository.setSyncClockEnabled(enabled)
        _uiState.update { it.copy(syncClock = enabled) }
    }

    fun setGpsEnabled(enabled: Boolean) {
        settingsRepository.setGpsEnabled(enabled)
        _uiState.update { it.copy(gpsEnabled = enabled) }
        if (enabled) {
            ensureServiceStarted()
        } else if (!_uiState.value.connectionState.isConnected &&
            !_uiState.value.connectionState.isInProgress
        ) {
            startedService = false
        }
        service?.setGpsEnabled(enabled)
    }

    fun setLocationRefreshMode(mode: LocationRefreshMode) {
        settingsRepository.setLocationRefreshMode(mode)
        _uiState.update { it.copy(locationRefreshMode = mode) }
        service?.onLocationRefreshChanged()
    }

    fun setLocationAccuracy(accuracy: LocationAccuracy) {
        settingsRepository.setLocationAccuracy(accuracy)
        _uiState.update { it.copy(locationAccuracy = accuracy) }
        service?.onLocationAccuracyChanged()
    }

    fun setSpoofName(value: String) {
        val sanitized = value.filter { it.code < 128 }.take(32)
        settingsRepository.setSpoofControllerName(sanitized)
        _uiState.update { it.copy(spoofName = sanitized) }
    }

    fun setFixedDeviceId(value: String) {
        val sanitized = value.filter { it.code < 128 }.take(16)
        settingsRepository.setFixedDeviceId(sanitized)
        _uiState.update { it.copy(fixedDeviceId = sanitized) }
    }

    fun setShowMapPreview(enabled: Boolean) {
        settingsRepository.setMapPreviewEnabled(enabled)
        _uiState.update { it.copy(showMapPreview = enabled) }
    }

    fun setMapSource(source: MapSource) {
        settingsRepository.setMapSource(source)
        _uiState.update { it.copy(mapSource = source) }
    }

    fun setMapPrivacyMask(enabled: Boolean) {
        settingsRepository.setMapPrivacyMaskEnabled(enabled)
        _uiState.update { it.copy(mapPrivacyMask = enabled) }
    }

    // -------------------------------------------------------------------------
    // Updates (manual only; nothing runs in the background)
    // -------------------------------------------------------------------------

    fun onCheckUpdateClicked() = updateCenter.checkNow()

    fun onDownloadUpdateClicked() = updateCenter.startDownload()

    fun onCancelUpdateDownloadClicked() = updateCenter.cancelDownload()

    fun onInstallUpdateClicked() = updateCenter.install()

    fun onUpdateScreenResumed() = updateCenter.refreshDownloadState()

    private fun ensureServiceStarted() {
        val context = getApplication<Application>()
        ContextCompat.startForegroundService(
            context,
            Intent(context, CameraConnectionService::class.java).apply {
                action = CameraConnectionService.ACTION_KEEP_ALIVE
            }
        )
        startedService = true
    }

    data class UiState(
        val serviceBound: Boolean = false,
        /** True once the first service snapshot has been copied into this state. Never reset. */
        val initialLoadComplete: Boolean = false,
        val connectionState: ConnectionState = ConnectionState.Idle,
        val discoveredCameras: List<DiscoveredCamera> = emptyList(),
        val savedCameras: List<PairedCamera> = emptyList(),
        val defaultCameraName: String? = null,
        val activeCameraName: String? = null,
        val cameraInfo: CameraInfo = CameraInfo(),
        val lastEvents: List<String> = emptyList(),
        val activityEvents: List<ActivityEvent> = emptyList(),
        val gpsState: GpsState = GpsState(),
        val autoConnect: Boolean = true,
        val syncClock: Boolean = true,
        val gpsEnabled: Boolean = true,
        val locationRefreshMode: LocationRefreshMode = LocationRefreshMode.BALANCED,
        val locationAccuracy: LocationAccuracy = LocationAccuracy.DEFAULT,
        val spoofName: String = "",
        val fixedDeviceId: String = "",
        val showMapPreview: Boolean = true,
        val mapSource: MapSource = MapSources.OpenFreeMap,
        val mapPrivacyMask: Boolean = false
    )
}
