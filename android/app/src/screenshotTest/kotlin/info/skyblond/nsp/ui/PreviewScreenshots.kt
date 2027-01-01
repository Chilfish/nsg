package info.skyblond.nsp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.android.tools.screenshot.PreviewTest
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import info.skyblond.nsp.ble.CameraInfo
import info.skyblond.nsp.data.DiscoveredCamera
import info.skyblond.nsp.data.PairedCamera
import info.skyblond.nsp.map.MapConnectivityStatus
import info.skyblond.nsp.map.MapSource
import info.skyblond.nsp.map.MapSources
import info.skyblond.nsp.service.ActivityEvent
import info.skyblond.nsp.service.ActivityKind
import info.skyblond.nsp.service.ConnectionState
import info.skyblond.nsp.service.GpsState
import info.skyblond.nsp.service.LocationPermission
import info.skyblond.nsp.service.LocationQuality
import info.skyblond.nsp.service.LocationStatus
import info.skyblond.nsp.service.LocationTransferState
import info.skyblond.nsp.ui.theme.NikonSmartGPSTheme
import info.skyblond.nsp.update.DownloadState
import info.skyblond.nsp.update.UpdateAsset
import info.skyblond.nsp.update.UpdateManifest
import info.skyblond.nsp.update.UpdateSnapshot
import info.skyblond.nsp.update.UpdateUiState

private val previewCamera = PairedCamera(
    name = "Mock_Camera_0001",
    address = "00:11:22:33:44:55",
    addressType = 2,
    device = 0x0A0B0C0DL,
    nonce = 0x01020304L,
    controllerName = "Mock_Controller_0001",
    classicAddress = "00:11:22:33:44:56",
    serial = "MOCK0001"
)

private val previewGps = GpsState(
    status = LocationStatus.Ready,
    latitude = 12.3456,
    longitude = 123.4567,
    accuracyMeters = 8f,
    altitudeMeters = 12.0,
    lastFixTime = 1_767_000_000_000L,
    lastSentTime = 1_767_000_000_000L
)

private val previewActivity = listOf(
    ActivityEvent(ActivityKind.Location, "Location shared with camera", 1_767_000_000_000L),
    ActivityEvent(ActivityKind.Clock, "Camera clock updated", 1_766_999_940_000L),
    ActivityEvent(ActivityKind.Connected, "Camera connected", 1_766_999_880_000L),
    ActivityEvent(ActivityKind.Info, "Camera woken over Bluetooth (screen stays off)", 1_766_999_700_000L)
)

private fun previewState(
    connectionState: ConnectionState = ConnectionState.Idle,
    cameras: List<PairedCamera> = listOf(previewCamera),
    gps: GpsState = GpsState(),
    discovered: List<DiscoveredCamera> = emptyList(),
    autoConnect: Boolean = true,
    fixedDeviceId: String = "",
    activity: List<ActivityEvent> = previewActivity,
    gpsEnabled: Boolean = true,
    mapSource: MapSource = MapSources.OpenFreeMap,
    showMapPreview: Boolean = true,
    mapPrivacyMask: Boolean = false,
    initialLoadComplete: Boolean = true
) = MainViewModel.UiState(
    serviceBound = true,
    initialLoadComplete = initialLoadComplete,
    connectionState = connectionState,
    savedCameras = cameras,
    discoveredCameras = discovered,
    defaultCameraName = cameras.firstOrNull()?.name,
    activeCameraName = cameras.firstOrNull()?.name,
    cameraInfo = CameraInfo(model = "Mock Camera", serial = "MOCK0001", batteryPercent = 78),
    gpsState = gps,
    activityEvents = activity,
    autoConnect = autoConnect,
    syncClock = true,
    fixedDeviceId = fixedDeviceId,
    gpsEnabled = gpsEnabled,
    mapSource = mapSource,
    showMapPreview = showMapPreview,
    mapPrivacyMask = mapPrivacyMask
)

@Composable
private fun PreviewApp(
    state: MainViewModel.UiState,
    batteryExempt: Boolean = true,
    connectivityOverride: MapConnectivityStatus? = null,
    revealOverride: Boolean? = null
) {
    NikonSmartGPSTheme(dynamicColor = false) {
        CompositionLocalProvider(
            LocalMapRendering provides MapRendering.Placeholder,
            LocalMapConnectivityOverride provides connectivityOverride,
            LocalMapRevealOverride provides revealOverride
        ) {
            NikonApp(uiState = state, actions = AppActions(), batteryExempt = batteryExempt)
        }
    }
}

@Composable
private fun PreviewMapPage(
    state: MainViewModel.UiState,
    connectivityOverride: MapConnectivityStatus? = null,
    revealOverride: Boolean? = null
) {
    NikonSmartGPSTheme(dynamicColor = false) {
        CompositionLocalProvider(
            LocalMapRendering provides MapRendering.Placeholder,
            LocalMapConnectivityOverride provides connectivityOverride,
            LocalMapRevealOverride provides revealOverride
        ) {
            MapScreen(uiState = state, onBack = {})
        }
    }
}

@Composable
private fun PreviewPair(state: MainViewModel.UiState) {
    NikonSmartGPSTheme(dynamicColor = false) {
        PairScreen(
            uiState = state,
            onSelect = {},
            onSearchAgain = {},
            onCancel = {},
            onDone = {}
        )
    }
}

@Composable
private fun PreviewSettings(
    state: MainViewModel.UiState,
    page: SettingsPage = SettingsPage.Root,
    batteryExempt: Boolean = true,
    permissionStatus: PermissionStatus = PermissionStatus(
        location = LocationPermission.Precise,
        notifications = true
    )
) {
    NikonSmartGPSTheme(dynamicColor = false) {
        SettingsScreen(
            uiState = state,
            batteryExempt = batteryExempt,
            onBack = {},
            onAddCamera = {},
            onConnectCamera = {},
            onDisconnect = {},
            onSetDefault = {},
            onDeleteCamera = {},
            onRemovePairingData = {},
            onAutoExtract = {},
            onConnectWithFixedId = {},
            onAutoConnectChange = {},
            onSyncClockChange = {},
            onGpsEnabledChange = {},
            onLocationRefreshChange = {},
            onLocationAccuracyChange = {},
            onMapPreviewChange = {},
            onMapSourceChange = {},
            onSpoofNameChange = {},
            onFixedDeviceIdChange = {},
            onAllowBackground = {},
            onOpenDetails = {},
            onOpenAbout = {},
            permissionStatus = permissionStatus,
            page = page
        )
    }
}

// ---------------------------------------------------------------------------
// Home
// ---------------------------------------------------------------------------

@Preview(name = "Home – loading", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeLoading() {
    PreviewApp(previewState(cameras = emptyList(), initialLoadComplete = false))
}

@PreviewLightDark
@Preview(name = "Home – no camera", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeEmpty() {
    PreviewApp(previewState(cameras = emptyList()))
}

@Preview(name = "Home – no camera + banner", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeEmptyBanner() {
    PreviewApp(previewState(cameras = emptyList()), batteryExempt = false)
}

@Preview(name = "Home – waiting", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeWaiting() {
    PreviewApp(previewState(connectionState = ConnectionState.Waiting))
}

@Preview(name = "Home – asleep", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeStandby() {
    PreviewApp(previewState(connectionState = ConnectionState.Standby))
}

@Preview(name = "Home – reconnecting", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeReconnecting() {
    PreviewApp(previewState(connectionState = ConnectionState.Reconnecting))
}

@PreviewLightDark
@Preview(name = "Home – connected", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeConnected() {
    PreviewApp(previewState(connectionState = ConnectionState.Ready, gps = previewGps))
}

@Preview(name = "Home – location paused", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeLocationPaused() {
    PreviewApp(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = previewGps.copy(status = LocationStatus.Paused)
        )
    )
}

@Preview(name = "Home – locating", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeLocating() {
    PreviewApp(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = GpsState(status = LocationStatus.Waiting)
        )
    )
}

@Preview(name = "Home – approximate location", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeApproximate() {
    PreviewApp(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = previewGps.copy(status = LocationStatus.AccuracyLimited)
        )
    )
}

@Preview(name = "Home – rejected fix", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeRejected() {
    PreviewApp(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = previewGps.copy(status = LocationStatus.Rejected(LocationQuality.Rejection.Stale))
        )
    )
}

@Preview(name = "Home – sending location", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeSending() {
    PreviewApp(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = previewGps.copy(transferState = LocationTransferState.Sending)
        )
    )
}

@Preview(name = "Home – location transfer failed", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeTransferFailed() {
    PreviewApp(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = previewGps.copy(
                transferState = LocationTransferState.Failed("the camera did not respond in time")
            )
        )
    )
}

@Preview(name = "Home – error + banner", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeError() {
    PreviewApp(
        previewState(connectionState = ConnectionState.Error("Camera disconnected")),
        batteryExempt = false
    )
}

@Preview(name = "Home – AMap preview", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeMapAmap() {
    PreviewApp(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = previewGps.copy(latitude = 31.230416, longitude = 121.473701),
            mapSource = MapSources.AMap
        )
    )
}

@Preview(name = "Home – map offline", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeMapOffline() {
    PreviewApp(
        previewState(connectionState = ConnectionState.Ready, gps = previewGps),
        connectivityOverride = MapConnectivityStatus.Offline
    )
}

@Preview(name = "Home – map data unavailable", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeMapUnavailable() {
    PreviewApp(
        previewState(connectionState = ConnectionState.Ready, gps = previewGps),
        connectivityOverride = MapConnectivityStatus.Unavailable
    )
}

@Preview(name = "Home – map loading", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeMapLoading() {
    PreviewApp(
        previewState(connectionState = ConnectionState.Ready, gps = previewGps),
        revealOverride = false
    )
}

@Preview(name = "Home – map privacy mask", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotHomeMapPrivacyMask() {
    PreviewApp(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = previewGps,
            mapPrivacyMask = true
        )
    )
}

// ---------------------------------------------------------------------------
// Map
// ---------------------------------------------------------------------------

@PreviewLightDark
@Preview(name = "Map – live", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotMapLive() {
    PreviewMapPage(
        previewState(connectionState = ConnectionState.Ready, gps = previewGps)
    )
}

@Preview(name = "Map – no location", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotMapNoLocation() {
    PreviewMapPage(previewState(connectionState = ConnectionState.Ready, gps = GpsState()))
}

@Preview(name = "Map – offline", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotMapOffline() {
    PreviewMapPage(
        previewState(connectionState = ConnectionState.Ready, gps = previewGps),
        connectivityOverride = MapConnectivityStatus.Offline
    )
}

@Preview(name = "Map – data unavailable", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotMapUnavailable() {
    PreviewMapPage(
        previewState(connectionState = ConnectionState.Ready, gps = previewGps),
        connectivityOverride = MapConnectivityStatus.Unavailable
    )
}

@Preview(name = "Map – loading", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotMapLoading() {
    PreviewMapPage(
        previewState(connectionState = ConnectionState.Ready, gps = previewGps),
        revealOverride = false
    )
}

@Preview(name = "Map – privacy mask", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotMapPrivacyMask() {
    PreviewMapPage(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = previewGps,
            mapPrivacyMask = true
        )
    )
}

// ---------------------------------------------------------------------------
// Pair
// ---------------------------------------------------------------------------

@Preview(name = "Pair – searching", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotPairSearching() {
    PreviewPair(previewState(cameras = emptyList(), connectionState = ConnectionState.Scanning))
}

@Preview(name = "Pair – found", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotPairFound() {
    PreviewPair(
        previewState(
            cameras = emptyList(),
            connectionState = ConnectionState.Scanning,
            discovered = listOf(
                DiscoveredCamera(
                    name = "Mock_Camera_0001",
                    address = "00:11:22:33:44:55",
                    manufacturerData = null,
                    isNew = true
                ),
                DiscoveredCamera(
                    name = "Mock_Camera_0002",
                    address = "00:11:22:33:44:66",
                    manufacturerData = null,
                    isNew = false
                )
            )
        )
    )
}

@Preview(name = "Pair – not found", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotPairNotFound() {
    // The scan has finished (searchFinished) with no cameras discovered.
    PreviewPair(previewState(cameras = emptyList(), connectionState = ConnectionState.Error("")))
}

@Preview(name = "Pair – bonding", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotPairBonding() {
    PreviewPair(previewState(cameras = emptyList(), connectionState = ConnectionState.Bonding))
}

// ---------------------------------------------------------------------------
// Settings
// ---------------------------------------------------------------------------

@PreviewLightDark
@Preview(name = "Settings – root", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotSettings() {
    PreviewSettings(previewState(connectionState = ConnectionState.Ready, gps = previewGps))
}

@Preview(name = "Settings – root, empty + banner", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotSettingsEmpty() {
    PreviewSettings(
        previewState(cameras = emptyList(), fixedDeviceId = "445D4B24"),
        batteryExempt = false
    )
}

@Preview(name = "Settings – Cameras", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotSettingsCameras() {
    PreviewSettings(
        previewState(connectionState = ConnectionState.Ready, gps = previewGps),
        page = SettingsPage.Cameras
    )
}

@Preview(name = "Settings – Cameras, empty", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotSettingsCamerasEmpty() {
    PreviewSettings(
        previewState(cameras = emptyList(), fixedDeviceId = "445D4B24"),
        page = SettingsPage.Cameras
    )
}

@Preview(name = "Settings – Connection & sync", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotSettingsConnection() {
    PreviewSettings(
        previewState(connectionState = ConnectionState.Ready, gps = previewGps),
        page = SettingsPage.Connection
    )
}

@Preview(name = "Settings – Location", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotSettingsLocation() {
    PreviewSettings(
        previewState(connectionState = ConnectionState.Ready, gps = previewGps),
        page = SettingsPage.Location
    )
}

@Preview(name = "Settings – Map", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotSettingsMap() {
    PreviewSettings(
        previewState(connectionState = ConnectionState.Ready, gps = previewGps),
        page = SettingsPage.Map
    )
}

@Preview(name = "Settings – Background & permissions, approximate", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotSettingsApproximate() {
    PreviewSettings(
        previewState(connectionState = ConnectionState.Ready, gps = previewGps),
        page = SettingsPage.BackgroundPermissions,
        batteryExempt = false,
        permissionStatus = PermissionStatus(
            location = LocationPermission.CoarseOnly,
            notifications = false
        )
    )
}

@Preview(name = "Settings – Advanced", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotSettingsAdvanced() {
    PreviewSettings(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = previewGps,
            fixedDeviceId = "445D4B24"
        ),
        page = SettingsPage.Advanced
    )
}

// ---------------------------------------------------------------------------
// About
// ---------------------------------------------------------------------------

@Composable
private fun PreviewAbout(
    dependencies: List<OpenSourceDependency>,
    expanded: Boolean = false,
    updateState: UpdateSnapshot = UpdateSnapshot()
) {
    NikonSmartGPSTheme(dynamicColor = false) {
        AboutScreen(
            onBack = {},
            onOpenUrl = {},
            dependencies = dependencies,
            initiallyExpanded = expanded,
            updateState = updateState
        )
    }
}

private val previewManifest = UpdateManifest(
    versionName = "1.0.4",
    versionCode = 5,
    tag = "v1.0.4",
    publishedAt = "2027-01-01T12:00:00Z",
    notes = "- Fixed waking the camera from standby\n- Tuned location send cadence",
    apk = UpdateAsset(
        name = "nsg.apk",
        url = "https://github.com/Chilfish/nsg/releases/download/v1.0.4/nsg.apk",
        sizeBytes = 8_716_288L,
        sha256 = "abc123"
    )
)

@PreviewLightDark
@Preview(name = "About", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotAbout() {
    PreviewAbout(
        listOf(
            OpenSourceDependency("AndroidX", "https://developer.android.com/jetpack/androidx", "Apache License 2.0"),
            OpenSourceDependency("Kotlin", "https://github.com/JetBrains/kotlin", "Apache License 2.0"),
            OpenSourceDependency("kotlinx.coroutines", "https://github.com/Kotlin/kotlinx.coroutines", "Apache License 2.0")
        )
    )
}

@Preview(name = "About – licences expanded", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotAboutLicences() {
    PreviewAbout(
        listOf(
            OpenSourceDependency("AndroidX", "https://developer.android.com/jetpack/androidx", "Apache License 2.0"),
            OpenSourceDependency("Kotlin", "https://github.com/JetBrains/kotlin", "Apache License 2.0"),
            OpenSourceDependency("kotlinx.coroutines", "https://github.com/Kotlin/kotlinx.coroutines", "Apache License 2.0")
        ),
        expanded = true
    )
}

@PreviewLightDark
@Preview(name = "About – update available", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotAboutUpdateAvailable() {
    PreviewAbout(
        dependencies = emptyList(),
        updateState = UpdateSnapshot(check = UpdateUiState.Available(previewManifest))
    )
}

@Preview(name = "About – update ready", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotAboutUpdateReady() {
    PreviewAbout(
        dependencies = emptyList(),
        updateState = UpdateSnapshot(
            check = UpdateUiState.Available(previewManifest),
            download = DownloadState.READY
        )
    )
}

@Preview(name = "About – checking", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotAboutChecking() {
    PreviewAbout(
        dependencies = emptyList(),
        updateState = UpdateSnapshot(check = UpdateUiState.Checking)
    )
}

// ---------------------------------------------------------------------------
// Camera details sheet
// ---------------------------------------------------------------------------

@Preview(name = "Camera details", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotCameraDetails() {
    NikonSmartGPSTheme(dynamicColor = false) {
        CameraDetailsSheet(
            camera = previewCamera,
            uiState = previewState(connectionState = ConnectionState.Ready, gps = previewGps),
            onDismiss = {},
            onResetPairing = {},
            onSendLocation = {}
        )
    }
}

@Preview(name = "Camera details – not connected", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotCameraDetailsNotConnected() {
    NikonSmartGPSTheme(dynamicColor = false) {
        CameraDetailsSheet(
            camera = previewCamera,
            uiState = previewState(connectionState = ConnectionState.Idle, gps = previewGps),
            onDismiss = {},
            onResetPairing = {},
            onSendLocation = {}
        )
    }
}

@Preview(name = "Camera details – GPS off", showSystemUi = true, widthDp = 412, heightDp = 915)
@PreviewTest
@Composable
private fun ScreenshotCameraDetailsGpsOff() {
    NikonSmartGPSTheme(dynamicColor = false) {
        CameraDetailsSheet(
            camera = previewCamera,
            uiState = previewState(
                connectionState = ConnectionState.Ready,
                gps = previewGps.copy(
                    status = LocationStatus.Off,
                    transferState = LocationTransferState.Idle
                ),
                gpsEnabled = false
            ),
            onDismiss = {},
            onResetPairing = {},
            onSendLocation = {}
        )
    }
}
