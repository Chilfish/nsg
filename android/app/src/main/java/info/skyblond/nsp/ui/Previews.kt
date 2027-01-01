package info.skyblond.nsp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import info.skyblond.nsp.ble.CameraInfo
import info.skyblond.nsp.data.DiscoveredCamera
import info.skyblond.nsp.data.PairedCamera
import info.skyblond.nsp.service.ActivityEvent
import info.skyblond.nsp.service.ActivityKind
import info.skyblond.nsp.service.ConnectionState
import info.skyblond.nsp.service.GpsState
import info.skyblond.nsp.service.LocationQuality
import info.skyblond.nsp.service.LocationStatus
import info.skyblond.nsp.service.LocationTransferState
import info.skyblond.nsp.ui.theme.NikonSmartGPSTheme
import info.skyblond.nsp.update.DownloadState
import info.skyblond.nsp.update.VersionNotes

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

private fun previewState(
    connectionState: ConnectionState = ConnectionState.Idle,
    cameras: List<PairedCamera> = listOf(previewCamera),
    gps: GpsState = GpsState(),
    discovered: List<DiscoveredCamera> = emptyList(),
    autoConnect: Boolean = true,
    gpsEnabled: Boolean = true,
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
    activityEvents = if (cameras.isEmpty()) emptyList() else listOf(
        ActivityEvent(ActivityKind.Location, "Location shared with camera", 1_767_000_000_000L),
        ActivityEvent(ActivityKind.Clock, "Camera clock updated", 1_766_999_990_000L),
        ActivityEvent(ActivityKind.Connected, "Connected to Mock_Camera_0001", 1_766_999_980_000L)
    ),
    gpsState = gps,
    autoConnect = autoConnect,
    syncClock = true,
    gpsEnabled = gpsEnabled
)

@Composable
private fun PreviewApp(state: MainViewModel.UiState, batteryExempt: Boolean = true) {
    NikonSmartGPSTheme(dynamicColor = false) {
        NikonApp(uiState = state, actions = AppActions(), batteryExempt = batteryExempt)
    }
}

@PreviewLightDark
@Preview(name = "Home – loading", showSystemUi = true)
@Composable
private fun PreviewHomeLoading() {
    PreviewApp(previewState(cameras = emptyList(), initialLoadComplete = false))
}

@PreviewLightDark
@Preview(name = "Home – no camera", showSystemUi = true)
@Composable
private fun PreviewHomeEmpty() {
    PreviewApp(previewState(cameras = emptyList()))
}

@PreviewLightDark
@Preview(name = "Home – waiting for camera", showSystemUi = true)
@Composable
private fun PreviewHomeWaiting() {
    PreviewApp(previewState(connectionState = ConnectionState.Waiting))
}

@PreviewLightDark
@Preview(name = "Home – camera asleep", showSystemUi = true)
@Composable
private fun PreviewHomeStandby() {
    PreviewApp(previewState(connectionState = ConnectionState.Standby))
}

@PreviewLightDark
@Preview(name = "Home – reconnecting", showSystemUi = true)
@Composable
private fun PreviewHomeReconnecting() {
    PreviewApp(previewState(connectionState = ConnectionState.Reconnecting))
}

@PreviewLightDark
@Preview(name = "Home – connected", showSystemUi = true)
@Composable
private fun PreviewHomeConnected() {
    PreviewApp(previewState(connectionState = ConnectionState.Ready, gps = previewGps))
}

@PreviewLightDark
@Preview(name = "Home – location paused", showSystemUi = true)
@Composable
private fun PreviewHomeLocationPaused() {
    PreviewApp(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = previewGps.copy(status = LocationStatus.Paused)
        )
    )
}

@PreviewLightDark
@Preview(name = "Home – approximate location", showSystemUi = true)
@Composable
private fun PreviewHomeApproximate() {
    PreviewApp(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = previewGps.copy(status = LocationStatus.AccuracyLimited)
        )
    )
}

@PreviewLightDark
@Preview(name = "Home – sending location", showSystemUi = true)
@Composable
private fun PreviewHomeSending() {
    PreviewApp(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = previewGps.copy(transferState = LocationTransferState.Sending)
        )
    )
}

@PreviewLightDark
@Preview(name = "Home – location transfer failed", showSystemUi = true)
@Composable
private fun PreviewHomeTransferFailed() {
    PreviewApp(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = previewGps.copy(
                transferState = LocationTransferState.Failed("the camera did not respond in time")
            )
        )
    )
}

@PreviewLightDark
@Preview(name = "Home – rejected fix", showSystemUi = true)
@Composable
private fun PreviewHomeRejected() {
    PreviewApp(
        previewState(
            connectionState = ConnectionState.Ready,
            gps = previewGps.copy(status = LocationStatus.Rejected(LocationQuality.Rejection.Stale))
        )
    )
}

@PreviewLightDark
@Preview(name = "Home – error + background banner", showSystemUi = true)
@Composable
private fun PreviewHomeError() {
    PreviewApp(
        previewState(connectionState = ConnectionState.Error("Camera disconnected")),
        batteryExempt = false
    )
}

@PreviewLightDark
@Preview(name = "Pair – searching", showSystemUi = true)
@Composable
private fun PreviewPairSearching() {
    PreviewApp(previewState(cameras = emptyList(), connectionState = ConnectionState.Scanning))
}

@PreviewLightDark
@Preview(name = "Pair – found", showSystemUi = true)
@Composable
private fun PreviewPairFound() {
    PreviewApp(
        previewState(
            cameras = emptyList(),
            connectionState = ConnectionState.Scanning,
            discovered = listOf(
                DiscoveredCamera(
                    name = "Mock_Camera_0001",
                    address = "00:11:22:33:44:55",
                    manufacturerData = null,
                    isNew = true
                )
            )
        )
    )
}

@Composable
private fun PreviewSettingsPage(
    page: SettingsPage,
    state: MainViewModel.UiState = previewState(connectionState = ConnectionState.Ready, gps = previewGps),
    batteryExempt: Boolean = false,
    permissionStatus: PermissionStatus? = null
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

@PreviewLightDark
@Preview(name = "Settings – root", showSystemUi = true)
@Composable
private fun PreviewSettings() {
    PreviewSettingsPage(page = SettingsPage.Root)
}

@PreviewLightDark
@Preview(name = "Settings – Cameras", showSystemUi = true)
@Composable
private fun PreviewSettingsCameras() {
    PreviewSettingsPage(page = SettingsPage.Cameras)
}

@PreviewLightDark
@Preview(name = "Settings – Connection & sync", showSystemUi = true)
@Composable
private fun PreviewSettingsConnection() {
    PreviewSettingsPage(page = SettingsPage.Connection)
}

@PreviewLightDark
@Preview(name = "Settings – Location", showSystemUi = true)
@Composable
private fun PreviewSettingsLocation() {
    PreviewSettingsPage(page = SettingsPage.Location)
}

@PreviewLightDark
@Preview(name = "Settings – Map", showSystemUi = true)
@Composable
private fun PreviewSettingsMap() {
    PreviewSettingsPage(page = SettingsPage.Map)
}

@PreviewLightDark
@Preview(name = "Settings – Background & permissions", showSystemUi = true)
@Composable
private fun PreviewSettingsPermissions() {
    PreviewSettingsPage(page = SettingsPage.BackgroundPermissions)
}

@PreviewLightDark
@Preview(name = "Settings – Advanced", showSystemUi = true)
@Composable
private fun PreviewSettingsAdvanced() {
    PreviewSettingsPage(page = SettingsPage.Advanced)
}

@PreviewLightDark
@Preview(name = "Camera details – location facts", showSystemUi = true)
@Composable
private fun PreviewCameraDetailsConnected() {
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

@Preview(name = "Camera details – not connected", showSystemUi = true)
@Composable
private fun PreviewCameraDetailsNotConnected() {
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

@Preview(name = "Camera details – altitude unavailable", showSystemUi = true)
@Composable
private fun PreviewCameraDetailsAltitudeUnavailable() {
    NikonSmartGPSTheme(dynamicColor = false) {
        CameraDetailsSheet(
            camera = previewCamera,
            uiState = previewState(
                connectionState = ConnectionState.Ready,
                gps = previewGps.copy(
                    status = LocationStatus.Rejected(LocationQuality.Rejection.Altitude),
                    altitudeMeters = null,
                    transferState = LocationTransferState.Idle
                )
            ),
            onDismiss = {},
            onResetPairing = {},
            onSendLocation = {}
        )
    }
}

@PreviewLightDark
@Preview(name = "About", showSystemUi = true)
@Composable
private fun PreviewAbout() {
    NikonSmartGPSTheme(dynamicColor = false) {
        AboutScreen(
            onBack = {},
            onOpenUrl = {},
            dependencies = listOf(
                OpenSourceDependency("AndroidX", "https://developer.android.com/jetpack/androidx", "Apache License 2.0"),
                OpenSourceDependency("Kotlin", "https://github.com/JetBrains/kotlin", "Apache License 2.0"),
                OpenSourceDependency("kotlinx.coroutines", "https://github.com/Kotlin/kotlinx.coroutines", "Apache License 2.0")
            )
        )
    }
}

@PreviewLightDark
@Preview(name = "Release notes dialog", showSystemUi = true)
@Composable
private fun PreviewReleaseNotesDialog() {
    NikonSmartGPSTheme(dynamicColor = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            ReleaseNotesCard(
                versionName = "1.2.0",
                currentVersionName = "1.0.2",
                versions = listOf(
                    VersionNotes(
                        versionName = "1.2.0",
                        notes = """
                            ### 新增

                            - 首页新增实时位置地图，支持 **OpenFreeMap**、高德与 Google 数据源
                            - 地图隐私遮罩：截图分享时不会泄露当前位置
                            - 定位精度可选 `10`、`20`、`50`、`100` 米

                            ### 修复

                            1. 手动发送在无可用定位时不再发送占位数据
                            2. GATT 写入改为队列执行

                            完整变更见 [更新日志](https://github.com/example/nsg/blob/master/CHANGELOG.md)。

                            ### Added

                            - Live location map on Home with **OpenFreeMap**, AMap and Google sources
                            - Map privacy mask keeps screenshots from revealing your location
                            - Location accuracy presets at `10`, `20`, `50` and `100` m

                            ### Fixed

                            1. Manual send refuses without a usable fix
                            2. GATT writes run through one queue

                            Full list in the [changelog](https://github.com/example/nsg/blob/master/CHANGELOG.md).
                        """.trimIndent()
                    ),
                    VersionNotes(
                        versionName = "1.1.0",
                        notes = "- 关于页新增手动检查更新\n- 定位频率新增省电、均衡、实时三档\n\n- Manual update check on About\n- Power saver, balanced and realtime cadence presets"
                    )
                ),
                apkSizeLabel = "8.3 MB",
                apkUrl = "https://github.com/Chilfish/nsg/releases/download/v1.2.0/nsg.apk",
                download = DownloadState.IDLE,
                downloadError = null,
                onDismiss = {},
                onOpenUrl = {},
                onOpenReleasePage = {},
                onDownload = {},
                onCancelDownload = {},
                onInstall = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
            )
        }
    }
}
