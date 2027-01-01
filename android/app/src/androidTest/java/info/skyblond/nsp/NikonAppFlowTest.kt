package info.skyblond.nsp

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import info.skyblond.nsp.ble.CameraInfo
import info.skyblond.nsp.data.DiscoveredCamera
import info.skyblond.nsp.data.PairedCamera
import info.skyblond.nsp.data.PairingDataSelection
import info.skyblond.nsp.map.MapConnectivityStatus
import info.skyblond.nsp.map.MapSources
import info.skyblond.nsp.service.ConnectionState
import info.skyblond.nsp.service.GpsState
import info.skyblond.nsp.service.LocationQuality
import info.skyblond.nsp.service.LocationStatus
import info.skyblond.nsp.service.LocationTransferState
import info.skyblond.nsp.ui.AppActions
import info.skyblond.nsp.ui.HomeSkeletonTestTags
import info.skyblond.nsp.ui.LocalMapConnectivityOverride
import info.skyblond.nsp.ui.LocalMapRendering
import info.skyblond.nsp.ui.LocalMapRevealOverride
import info.skyblond.nsp.ui.LocationMapTestTags
import info.skyblond.nsp.ui.MainViewModel
import info.skyblond.nsp.ui.MapRendering
import info.skyblond.nsp.ui.NikonApp
import info.skyblond.nsp.ui.formatTime
import info.skyblond.nsp.ui.readDependencies
import info.skyblond.nsp.ui.theme.NikonSmartGPSTheme
import info.skyblond.nsp.update.DownloadState
import info.skyblond.nsp.update.UpdateAsset
import info.skyblond.nsp.update.UpdateManifest
import info.skyblond.nsp.update.UpdateSnapshot
import info.skyblond.nsp.update.UpdateUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end UI flows for [NikonApp], driven through a mutable [MainViewModel.UiState] so the
 * whole navigation, dialog and state-machine wiring is exercised without Bluetooth or a service.
 */
@RunWith(AndroidJUnit4::class)
class NikonAppFlowTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val camera = PairedCamera(
        name = "Mock_Camera_0001",
        address = "00:11:22:33:44:55",
        addressType = 2,
        device = 0x0A0B0C0DL,
        nonce = 0x01020304L,
        controllerName = "Mock_Controller_0001",
        classicAddress = "00:11:22:33:44:56",
        serial = "MOCK0001"
    )

    private val calls = mutableListOf<String>()
    private var lastSpoofName: String? = null
    private var lastFixedId: String? = null
    private var lastRemoval: PairingDataSelection? = null

    private lateinit var state: MutableState<MainViewModel.UiState>

    private val actions = AppActions(
        onPair = { calls += "pair" },
        onPairAgain = { calls += "pairAgain" },
        onPairCancelled = { calls += "pairCancelled" },
        onSelectDiscovered = { calls += "select:${it.name}" },
        onConnect = { calls += "connect:${it.name}" },
        onDisconnect = { calls += "disconnect" },
        onSyncNow = { calls += "syncNow" },
        onSendLocation = { calls += "sendLocation" },
        onAutoExtract = { calls += "autoExtract:${it.name}" },
        onSetDefault = { calls += "setDefault:${it.name}" },
        onDelete = { calls += "delete:${it.name}" },
        onResetPairing = { calls += "resetPairing" },
        onRemovePairingData = {
            lastRemoval = it
            calls += "removePairingData"
        },
        onConnectWithFixedId = { calls += "connectFixedId" },
        onAutoConnectChange = { calls += "autoConnect:$it" },
        onSyncClockChange = { calls += "syncClock:$it" },
        onGpsEnabledChange = { calls += "gpsEnabled:$it" },
        onLocationRefreshChange = { calls += "locationRefresh:${it.storageValue}" },
        onLocationAccuracyChange = { calls += "locationAccuracy:${it.meters}" },
        onMapPreviewChange = { calls += "mapPreview:$it" },
        onMapSourceChange = { calls += "mapSource:${it.id}" },
        onMapPrivacyMaskChange = { calls += "mapPrivacy:$it" },
        onSpoofNameChange = {
            lastSpoofName = it
            calls += "spoofName:$it"
        },
        onFixedDeviceIdChange = {
            lastFixedId = it
            calls += "fixedId:$it"
        },
        onAllowBackground = { calls += "allowBackground" },
        onCheckUpdate = { calls += "checkUpdate" },
        onDownloadUpdate = { calls += "downloadUpdate" },
        onCancelUpdateDownload = { calls += "cancelUpdateDownload" },
        onInstallUpdate = { calls += "installUpdate" }
    )

    private lateinit var updateState: MutableState<UpdateSnapshot>
    private var connectivityOverride: MutableState<MapConnectivityStatus?>? = null
    private var revealOverride: MutableState<Boolean?>? = null

    private fun setApp(
        initial: MainViewModel.UiState,
        batteryExempt: Boolean = true,
        initialUpdate: UpdateSnapshot = UpdateSnapshot(),
        initialConnectivity: MapConnectivityStatus? = null,
        initialReveal: Boolean? = null
    ) {
        state = mutableStateOf(initial)
        updateState = mutableStateOf(initialUpdate)
        connectivityOverride = mutableStateOf(initialConnectivity)
        revealOverride = mutableStateOf(initialReveal)
        rule.setContent {
            NikonSmartGPSTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(
                    LocalMapRendering provides MapRendering.Placeholder,
                    LocalMapConnectivityOverride provides connectivityOverride?.value,
                    LocalMapRevealOverride provides revealOverride?.value
                ) {
                    NikonApp(
                        uiState = state.value,
                        actions = actions,
                        batteryExempt = batteryExempt,
                        updateState = updateState.value
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun updateConnectivity(status: MapConnectivityStatus?) {
        rule.runOnIdle { connectivityOverride?.value = status }
        rule.waitForIdle()
    }

    private fun updateReveal(revealed: Boolean?) {
        rule.runOnIdle { revealOverride?.value = revealed }
        rule.waitForIdle()
    }

    private fun updateUpdate(transform: (UpdateSnapshot) -> UpdateSnapshot) {
        rule.runOnIdle { updateState.value = transform(updateState.value) }
        rule.waitForIdle()
    }

    private val testManifest = UpdateManifest(
        versionName = "1.0.4",
        versionCode = 5,
        tag = "v1.0.4",
        publishedAt = "2027-01-01T12:00:00Z",
        notes = "- Fixed waking the camera",
        apk = UpdateAsset(
            name = "nsg.apk",
            url = "https://github.com/Chilfish/nsg/releases/download/v1.0.4/nsg.apk",
            sizeBytes = 8_716_288L,
            sha256 = "abc123"
        )
    )

    private fun update(transform: (MainViewModel.UiState) -> MainViewModel.UiState) {
        rule.runOnIdle { state.value = transform(state.value) }
        rule.waitForIdle()
    }

    private fun text(id: Int, vararg args: Any): String = rule.activity.getString(id, *args)

    private fun pressBack() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun openSettings() {
        rule.onNodeWithContentDescription(text(R.string.home_settings)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.settings_title)).assertIsDisplayed()
    }

    private fun openSettingsPage(titleRes: Int) {
        rule.onNode(hasText(text(titleRes)) and hasClickAction())
            .performScrollTo()
            .performClick()
        rule.waitForIdle()
    }

    // -------------------------------------------------------------------------
    // Home
    // -------------------------------------------------------------------------

    @Test
    fun emptyHome_showsPairPromptAndBackgroundBanner() {
        setApp(
            MainViewModel.UiState(serviceBound = true, initialLoadComplete = true),
            batteryExempt = false
        )

        rule.onNodeWithText(text(R.string.home_no_camera_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.banner_background_title)).assertIsDisplayed()

        rule.onNodeWithText(text(R.string.banner_background_action)).performClick()
        rule.onNodeWithText(text(R.string.home_pair_camera)).performClick()
        rule.waitForIdle()

        assert("allowBackground" in calls)
        assert("pair" in calls)
        rule.onNodeWithText(text(R.string.pair_instructions_title)).assertIsDisplayed()
    }

    @Test
    fun home_coldStartShowsSkeletonUntilFirstSnapshotAndKeepsLoadedAcrossRebind() {
        setApp(
            MainViewModel.UiState(serviceBound = false),
            batteryExempt = false
        )

        // Cold start: skeleton mirrors Home, real header/banner stay, no map or empty-camera state.
        rule.onNodeWithTag(HomeSkeletonTestTags.SKELETON).assertIsDisplayed()
        rule.onNodeWithTag(HomeSkeletonTestTags.HERO).assertIsDisplayed()
        rule.onNodeWithTag(HomeSkeletonTestTags.MAP).assertIsDisplayed()
        rule.onNodeWithTag(HomeSkeletonTestTags.TILES).assertIsDisplayed()
        rule.onNodeWithTag(LocationMapTestTags.MAP).assertDoesNotExist()
        rule.onNodeWithTag(LocationMapTestTags.MARKER).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.home_no_camera_title)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.app_name)).assertIsDisplayed()
        rule.onNodeWithContentDescription(text(R.string.home_settings)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.banner_background_title)).assertIsDisplayed()

        // First service snapshot arrives: cameras and GPS state appear together.
        update {
            MainViewModel.UiState(
                serviceBound = true,
                initialLoadComplete = true,
                connectionState = ConnectionState.Ready,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                activeCameraName = camera.name,
                cameraInfo = CameraInfo(model = "Mock Camera", serial = "MOCK0001", batteryPercent = 78),
                gpsState = GpsState(
                    status = LocationStatus.Ready,
                    latitude = 39.9,
                    longitude = 116.4,
                    accuracyMeters = 8f
                )
            )
        }
        rule.onNodeWithTag(HomeSkeletonTestTags.SKELETON).assertDoesNotExist()
        rule.onNodeWithText(camera.name).assertIsDisplayed()
        rule.onNodeWithTag(LocationMapTestTags.MAP).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(LocationMapTestTags.MARKER).assertIsDisplayed()

        // Unbind/rebind on activity stop/start keeps the loaded state; the skeleton never returns.
        update { it.copy(serviceBound = false) }
        rule.onNodeWithTag(HomeSkeletonTestTags.SKELETON).assertDoesNotExist()
        rule.onNodeWithText(camera.name).assertIsDisplayed()
        update { it.copy(serviceBound = true) }
        rule.onNodeWithTag(HomeSkeletonTestTags.SKELETON).assertDoesNotExist()
        rule.onNodeWithText(camera.name).assertIsDisplayed()
    }

    @Test
    fun connectedHome_syncDisconnectAndDetails() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                connectionState = ConnectionState.Ready,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                activeCameraName = camera.name,
                cameraInfo = CameraInfo(model = "Mock Camera", serial = "MOCK0001", batteryPercent = 78),
                gpsState = GpsState(
                    status = LocationStatus.Ready,
                    latitude = 39.9,
                    longitude = 116.4,
                    accuracyMeters = 8f,
                    altitudeMeters = 12.0,
                    lastSentTime = 1_767_000_000_000L
                )
            )
        )

        rule.onNodeWithText(camera.name).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.home_camera_connected)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.home_tile_battery)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.home_battery_value, 78)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.home_location_sharing)).assertIsDisplayed()

        rule.onNodeWithText(text(R.string.home_sync_now)).performClick()
        rule.onNodeWithText(text(R.string.home_disconnect)).performClick()
        rule.waitForIdle()
        assert("syncNow" in calls)
        assert("disconnect" in calls)

        // Camera details sheet -> facts, Send now, and reset pairing confirm dialog.
        rule.onNodeWithText(text(R.string.home_camera_details)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.details_title)).assertIsDisplayed()
        rule.onNodeWithText("Mock Camera").assertIsDisplayed()
        rule.onNodeWithText("78%").assertIsDisplayed()
        rule.onNodeWithText("0x0A0B0C0D").assertIsDisplayed()
        rule.onNodeWithText(text(R.string.details_latitude_north, "39.900000")).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.details_longitude_east, "116.400000")).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.details_accuracy, 8f)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.details_altitude_value, 12.0)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.details_send_now)).assertIsEnabled().performClick()
        rule.waitForIdle()
        assert("sendLocation" in calls)

        rule.onNodeWithText(text(R.string.cameras_reset_pairing)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.cameras_reset_pairing_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.cameras_reset_pairing_confirm)).performClick()
        rule.waitForIdle()
        assert("resetPairing" in calls)
    }

    @Test
    fun cameraDetails_sendNowDisabledReasonsAndUnavailableAltitude() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                connectionState = ConnectionState.Ready,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                activeCameraName = camera.name,
                gpsState = GpsState(
                    status = LocationStatus.Ready,
                    latitude = 39.9,
                    longitude = 116.4,
                    accuracyMeters = 8f,
                    altitudeMeters = 12.0,
                    lastSentTime = 1_767_000_000_000L
                )
            )
        )
        rule.onNodeWithText(text(R.string.home_camera_details)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.details_send_now)).assertIsEnabled()

        // GPS switch off.
        update { it.copy(gpsEnabled = false) }
        rule.onNodeWithText(text(R.string.details_send_now)).assertIsNotEnabled()
        rule.onNodeWithText(text(R.string.send_now_unavailable_gps_off)).assertIsDisplayed()

        // Waiting for a fix.
        update {
            it.copy(
                gpsEnabled = true,
                gpsState = it.gpsState.copy(status = LocationStatus.Waiting)
            )
        }
        rule.onNodeWithText(text(R.string.details_send_now)).assertIsNotEnabled()
        rule.onNodeWithText(text(R.string.send_now_unavailable_no_fix)).assertIsDisplayed()

        // Quality rejection, and altitude shown as unavailable when the fix has none.
        update {
            it.copy(
                gpsState = it.gpsState.copy(
                    status = LocationStatus.Rejected(LocationQuality.Rejection.Stale)
                )
            )
        }
        rule.onNodeWithText(text(R.string.send_now_unavailable_stale)).assertIsDisplayed()

        update {
            it.copy(
                gpsState = it.gpsState.copy(
                    status = LocationStatus.Rejected(LocationQuality.Rejection.Altitude),
                    altitudeMeters = null
                )
            )
        }
        rule.onNodeWithText(text(R.string.send_now_unavailable_altitude)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.details_unavailable)).assertIsDisplayed()

        // Transfer in progress and paused after failure.
        update {
            it.copy(
                gpsState = it.gpsState.copy(
                    status = LocationStatus.Ready,
                    altitudeMeters = 12.0,
                    transferState = LocationTransferState.Sending
                )
            )
        }
        rule.onNodeWithText(text(R.string.send_now_unavailable_sending)).assertIsDisplayed()

        update {
            it.copy(
                gpsState = it.gpsState.copy(
                    transferState = LocationTransferState.Failed("the camera did not respond in time")
                )
            )
        }
        rule.onNodeWithText(text(R.string.send_now_unavailable_failed)).assertIsDisplayed()

        // Not connected.
        update {
            it.copy(
                connectionState = ConnectionState.Idle,
                gpsState = it.gpsState.copy(transferState = LocationTransferState.Idle)
            )
        }
        rule.onNodeWithText(text(R.string.details_send_now)).assertIsNotEnabled()
        rule.onNodeWithText(text(R.string.send_now_unavailable_not_connected)).assertIsDisplayed()
    }

    @Test
    fun home_showsLocationTransferStates() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                connectionState = ConnectionState.Ready,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                activeCameraName = camera.name,
                gpsState = GpsState(
                    status = LocationStatus.Ready,
                    latitude = 39.9,
                    longitude = 116.4,
                    accuracyMeters = 8f,
                    altitudeMeters = 12.0
                )
            )
        )
        rule.onNodeWithText(text(R.string.home_location_sharing)).assertIsDisplayed()

        update {
            it.copy(gpsState = it.gpsState.copy(transferState = LocationTransferState.Sending))
        }
        rule.onNodeWithText(text(R.string.home_location_sending)).assertIsDisplayed()

        update {
            it.copy(
                gpsState = it.gpsState.copy(
                    transferState = LocationTransferState.Sent,
                    lastSentTime = 1_767_000_000_000L
                )
            )
        }
        rule.onNodeWithText(
            text(R.string.home_location_last_sent, formatTime(1_767_000_000_000L))
        ).assertIsDisplayed()

        update {
            it.copy(
                gpsState = it.gpsState.copy(
                    transferState = LocationTransferState.Failed("the camera did not respond in time")
                )
            )
        }
        rule.onNodeWithText(
            text(R.string.gps_not_sent, "the camera did not respond in time")
        ).assertIsDisplayed()
    }

    @Test
    fun locationPausedStatusIsDistinctFromLocationOff() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                connectionState = ConnectionState.Ready,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                activeCameraName = camera.name,
                gpsEnabled = true,
                gpsState = GpsState(
                    status = LocationStatus.Paused,
                    latitude = 39.9,
                    longitude = 116.4,
                    accuracyMeters = 8f
                )
            )
        )
        // GPS switch is on but acquisition is deferred: not "Location is off".
        rule.onNodeWithText(text(R.string.home_location_paused)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.home_location_off)).assertDoesNotExist()

        rule.onNodeWithText(text(R.string.home_camera_details)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.details_send_now)).assertIsNotEnabled()
        rule.onNodeWithText(text(R.string.send_now_unavailable_paused)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.send_now_unavailable_location_off)).assertDoesNotExist()

        // Location status Off (GPS switch off) uses the distinct "Location is off" copy.
        update {
            it.copy(
                gpsEnabled = false,
                gpsState = it.gpsState.copy(status = LocationStatus.Off)
            )
        }
        rule.onNodeWithText(text(R.string.send_now_unavailable_gps_off)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.send_now_unavailable_paused)).assertDoesNotExist()

        update {
            it.copy(
                gpsEnabled = true,
                gpsState = it.gpsState.copy(status = LocationStatus.Off)
            )
        }
        rule.onNodeWithText(text(R.string.send_now_unavailable_location_off)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.send_now_unavailable_paused)).assertDoesNotExist()
    }

    @Test
    fun idleHome_connectStartsPairingAction() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name
            )
        )

        rule.onNodeWithText(text(R.string.home_camera_waiting)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.home_connect)).performClick()
        rule.waitForIdle()

        assert("connect:${camera.name}" in calls)
    }

    @Test
    fun errorHome_showsReasonAndDetails() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                connectionState = ConnectionState.Error("Camera disconnected"),
                savedCameras = listOf(camera),
                defaultCameraName = camera.name
            )
        )

        rule.onNodeWithText(text(R.string.home_error_title)).assertIsDisplayed()
        rule.onNodeWithText("Camera disconnected").assertIsDisplayed()
        rule.onNodeWithText(text(R.string.home_error_hint)).assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // Pair flow
    // -------------------------------------------------------------------------

    @Test
    fun pairFlow_searchSelectSuccessAndDone() {
        setApp(MainViewModel.UiState(serviceBound = true, initialLoadComplete = true))

        rule.onNodeWithText(text(R.string.home_pair_camera)).performClick()
        rule.waitForIdle()
        assert("pair" in calls)
        rule.onNodeWithText(text(R.string.pair_instructions_title)).assertIsDisplayed()

        // Camera is switched on and starts advertising in pairing mode.
        update {
            it.copy(
                connectionState = ConnectionState.Scanning,
                discoveredCameras = listOf(
                    DiscoveredCamera(
                        name = camera.name,
                        address = camera.address,
                        manufacturerData = null,
                        isNew = true
                    )
                )
            )
        }
        rule.onNodeWithText(text(R.string.pair_found_title)).assertIsDisplayed()
        rule.onNodeWithText(camera.name).performClick()
        rule.waitForIdle()
        assert("select:${camera.name}" in calls)

        // Pairing is in progress -> progress card.
        update { it.copy(connectionState = ConnectionState.Bonding) }
        rule.onNodeWithText(text(R.string.pair_progress_bonding)).assertIsDisplayed()

        // Camera is paired and connected -> success card.
        update {
            it.copy(
                connectionState = ConnectionState.Ready,
                savedCameras = listOf(camera),
                activeCameraName = camera.name,
                defaultCameraName = camera.name
            )
        }
        rule.onNodeWithText(text(R.string.pair_success_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.pair_success_body, camera.name)).assertIsDisplayed()

        rule.onNodeWithText(text(R.string.pair_success_done)).performClick()
        rule.waitForIdle()
        assert("pairCancelled" in calls)
        rule.onNodeWithText(text(R.string.home_camera_connected)).assertIsDisplayed()
    }

    @Test
    fun pairFlow_errorAllowsRetry() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                discoveredCameras = listOf(
                    DiscoveredCamera(camera.name, camera.address, null, isNew = true)
                )
            )
        )
        rule.onNodeWithText(text(R.string.home_pair_camera)).performClick()
        rule.waitForIdle()

        rule.onNodeWithText(camera.name).performClick()
        rule.waitForIdle()
        assert("select:${camera.name}" in calls)

        update { it.copy(connectionState = ConnectionState.Error("Pairing timed out")) }
        rule.onNodeWithText(text(R.string.pair_error_title)).assertIsDisplayed()
        rule.onNodeWithText("Pairing timed out").assertIsDisplayed()

        rule.onNodeWithText(text(R.string.pair_search_again)).performClick()
        rule.waitForIdle()
        assert("pairAgain" in calls)
        // Back to search; no cameras found after scanning finished.
        rule.onNodeWithText(text(R.string.pair_not_found)).assertIsDisplayed()
    }

    @Test
    fun pairFlow_alreadySavedCameraIsLabelled() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                savedCameras = listOf(camera),
                discoveredCameras = listOf(
                    DiscoveredCamera(camera.name, camera.address, null, isNew = false)
                )
            )
        )
        // Home -> settings -> Cameras -> add camera to enter Pair screen from settings.
        openSettings()
        openSettingsPage(R.string.cameras_title)
        rule.onNodeWithText(text(R.string.cameras_add)).performClick()
        rule.waitForIdle()

        rule.onNodeWithText(text(R.string.pair_already_paired_hint)).assertIsDisplayed()
        rule.onNodeWithText(camera.name).assertIsDisplayed()

        // Closing pair returns to the Settings Cameras page, not home.
        rule.onNodeWithContentDescription(text(R.string.action_close)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.cameras_title)).assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // Settings
    // -------------------------------------------------------------------------

    @Test
    fun settings_rootShowsGroupedCategoriesAndLiveSummaries() {
        setApp(
            MainViewModel.UiState(
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                autoConnect = true,
                syncClock = true,
                gpsEnabled = true,
                showMapPreview = true,
                mapSource = MapSources.OpenFreeMap
            )
        )

        openSettings()
        // Grouped category cards: Camera, Location, App, About.
        rule.onNodeWithText(text(R.string.settings_group_camera)).performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText(text(R.string.settings_section_location))[0].performScrollTo()
            .assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_group_app)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_section_about)).performScrollTo().assertIsDisplayed()

        // Live one-line summaries for every navigation row.
        rule.onNodeWithText(text(R.string.cameras_title)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("1 camera saved").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Auto-connect On · Clock sync On").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("GPS on · Balanced · ±20 m").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Map preview on · OpenFreeMap").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_page_background_permissions)).performScrollTo()
            .assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_page_advanced)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_summary_advanced_default)).performScrollTo()
            .assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_about_open)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_summary_about, BuildConfig.VERSION_NAME))
            .performScrollTo()
            .assertIsDisplayed()

        // Summaries follow live state.
        update { it.copy(autoConnect = false, gpsEnabled = false, showMapPreview = false) }
        rule.onNodeWithText("Auto-connect Off · Clock sync On").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_summary_location_off)).performScrollTo()
            .assertIsDisplayed()
        rule.onNodeWithText("Map preview off · OpenFreeMap").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settings_camerasConnectDefaultAndForget() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                autoConnect = true,
                syncClock = true
            )
        )

        openSettings()
        openSettingsPage(R.string.cameras_title)
        rule.onNodeWithText(text(R.string.cameras_serial, "MOCK0001")).assertIsDisplayed()
        rule.onAllNodesWithText(text(R.string.cameras_default_badge))[0].assertIsDisplayed()

        // Make / stop automatic and connect now.
        rule.onNodeWithText(text(R.string.cameras_remove_default)).performClick()
        rule.onNodeWithText(text(R.string.cameras_connect_now)).performClick()
        rule.waitForIdle()
        assert("setDefault:${camera.name}" in calls)
        assert("connect:${camera.name}" in calls)

        // Overflow menu -> Forget -> confirm dialog.
        rule.onNodeWithContentDescription(text(R.string.cd_more)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.cameras_forget)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.cameras_forget_title, camera.name)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.cameras_forget_confirm)).performClick()
        rule.waitForIdle()
        assert("delete:${camera.name}" in calls)
    }

    @Test
    fun settings_connectionTogglesAutoConnectAndClockSync() {
        setApp(
            MainViewModel.UiState(
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                autoConnect = true,
                syncClock = true
            )
        )

        openSettings()
        openSettingsPage(R.string.settings_section_camera)
        rule.onNodeWithText(text(R.string.settings_auto_connect_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_sync_clock_title)).assertIsDisplayed()

        // 0 = auto-connect, 1 = sync clock.
        rule.onAllNodes(isToggleable())[0].performClick()
        rule.onAllNodes(isToggleable())[1].performClick()
        rule.waitForIdle()
        assert("autoConnect:false" in calls)
        assert("syncClock:false" in calls)
    }

    @Test
    fun settings_locationAccuracySelectsThreshold() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name
            )
        )

        openSettings()
        openSettingsPage(R.string.settings_section_location)
        rule.onNodeWithText(text(R.string.settings_location_accuracy_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_location_accuracy_50)).performClick()
        rule.waitForIdle()
        assert("locationAccuracy:50" in calls)

        rule.onNodeWithText(text(R.string.settings_location_refresh_realtime)).performClick()
        rule.waitForIdle()
        assert("locationRefresh:realtime" in calls)
    }

    @Test
    fun settings_removePairingDataSelectsOnlyChosenItems() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                spoofName = "Mock_Controller_0001",
                fixedDeviceId = "445D4B24"
            )
        )

        openSettings()
        openSettingsPage(R.string.cameras_title)
        rule.onNodeWithText(text(R.string.cameras_pairing_data)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.cameras_pairing_data_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.cameras_pairing_data_confirm)).assertIsNotEnabled()

        rule.onNode(hasText(camera.name) and hasClickAction()).performClick()
        rule.onNode(hasText(text(R.string.cameras_pairing_data_fixed_id)) and hasClickAction())
            .performClick()
        rule.onNodeWithText(text(R.string.cameras_pairing_data_confirm)).performClick()
        rule.waitForIdle()

        assert(
            lastRemoval == PairingDataSelection(
                cameraNames = setOf(camera.name),
                removeControllerName = false,
                removeFixedId = true
            )
        )
        assert("removePairingData" in calls)
    }

    @Test
    fun settings_advancedFieldsEventLogAndBackNavigation() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                lastEvents = listOf("Camera connected", "Location shared with camera")
            )
        )

        openSettings()
        openSettingsPage(R.string.settings_page_advanced)
        rule.onNodeWithText(text(R.string.settings_controller_name_title)).performScrollTo()
            .assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_fixed_id_title)).performScrollTo()
            .assertIsDisplayed()

        rule.onAllNodes(hasSetTextAction())[0].performTextInput("MyPhone")
        rule.waitForIdle()
        assert(lastSpoofName == "MyPhone")

        rule.onAllNodes(hasSetTextAction())[1].performTextInput("445D4B24")
        rule.waitForIdle()
        assert(lastFixedId == "445D4B24")

        // Event log disclosure reveals recent events inline.
        rule.onNodeWithText(text(R.string.settings_events_title)).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Camera connected").assertIsDisplayed()
        rule.onNodeWithText("Location shared with camera").assertIsDisplayed()

        // Back arrow returns to the Settings root, then home.
        rule.onNodeWithContentDescription(text(R.string.cd_back)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.settings_title)).assertIsDisplayed()

        // Fixed ID button appears on Cameras only when a fixed ID is configured.
        update { it.copy(fixedDeviceId = "445D4B24") }
        openSettingsPage(R.string.cameras_title)
        rule.onNodeWithText(text(R.string.cameras_fixed_id)).performScrollTo().performClick()
        rule.waitForIdle()
        assert("connectFixedId" in calls)

        rule.onNodeWithContentDescription(text(R.string.cd_back)).performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription(text(R.string.cd_back)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.app_name)).assertIsDisplayed()
    }

    @Test
    fun settings_gpsSwitchTogglesWithoutTouchingCameraConnection() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                activeCameraName = camera.name,
                connectionState = ConnectionState.Ready,
                gpsEnabled = true
            )
        )

        openSettings()
        openSettingsPage(R.string.settings_section_location)
        rule.onNodeWithText(text(R.string.settings_gps_title)).assertIsDisplayed()

        // The Location page only carries the GPS switch plus cadence and accuracy.
        rule.onAllNodes(isToggleable())[0].performClick()
        rule.waitForIdle()
        assert("gpsEnabled:false" in calls)

        update { it.copy(gpsEnabled = false) }
        rule.onAllNodes(isToggleable())[0].performClick()
        rule.waitForIdle()
        assert("gpsEnabled:true" in calls)

        assert(calls.none { it == "connect:${camera.name}" || it == "disconnect" })
    }

    @Test
    fun settings_backgroundPermissionsPageShowsStatuses() {
        setApp(
            MainViewModel.UiState(serviceBound = true),
            batteryExempt = false
        )

        openSettings()
        openSettingsPage(R.string.settings_page_background_permissions)
        rule.onNodeWithText(text(R.string.settings_background_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_background_off)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_location_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_notifications_title)).assertIsDisplayed()

        rule.onNodeWithText(text(R.string.settings_background_title)).performClick()
        rule.waitForIdle()
        assert("allowBackground" in calls)
    }

    @Test
    fun settings_backNavigationReturnsToRootBeforeHome() {
        setApp(
            MainViewModel.UiState(
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name
            )
        )

        openSettings()
        openSettingsPage(R.string.settings_section_location)
        rule.onNodeWithText(text(R.string.settings_gps_title)).assertIsDisplayed()

        // Header back pops the subpage to the Settings root.
        rule.onNodeWithContentDescription(text(R.string.cd_back)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.settings_title)).assertIsDisplayed()

        // System back from a subpage also pops to the root first.
        openSettingsPage(R.string.settings_section_map)
        rule.onNodeWithText(text(R.string.settings_map_source_title)).assertIsDisplayed()
        pressBack()
        rule.onNodeWithText(text(R.string.settings_title)).assertIsDisplayed()

        // Root system back leaves Settings for Home.
        pressBack()
        rule.onNodeWithText(text(R.string.app_name)).assertIsDisplayed()
    }

    @Test
    fun settings_systemBackFromAddCameraReturnsToSettings() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name
            )
        )

        openSettings()
        openSettingsPage(R.string.cameras_title)
        rule.onNodeWithText(text(R.string.cameras_add)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.pair_title)).assertIsDisplayed()

        // Closing Pair returns to Cameras, then back pops to root and Home.
        pressBack()
        rule.onNodeWithText(text(R.string.cameras_title)).assertIsDisplayed()

        pressBack()
        rule.onNodeWithText(text(R.string.settings_title)).assertIsDisplayed()

        pressBack()
        rule.onNodeWithText(text(R.string.app_name)).assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // About
    // -------------------------------------------------------------------------

    @Test
    fun settings_aboutOpensDetailsLicencesAndBack() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name
            )
        )

        rule.onNodeWithContentDescription(text(R.string.home_settings)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.settings_about_open)).performScrollTo().performClick()
        rule.waitForIdle()

        rule.onNodeWithText(text(R.string.about_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.app_name)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.about_source_code)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.about_report_issue)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.about_license, "GNU AGPL-3.0-only")).assertIsDisplayed()

        // Expanding the list reveals one row per dependency from res/raw/dependencies.json.
        val dependencies = rule.activity.resources.let { readDependencies(it) }
        assert(dependencies.isNotEmpty())
        rule.onNodeWithText(text(R.string.about_open_source_licenses)).performClick()
        rule.waitForIdle()
        dependencies.forEach { dependency ->
            rule.onNodeWithText(dependency.name).assertIsDisplayed()
        }

        // Back arrow returns to Settings, then to Home.
        rule.onNodeWithContentDescription(text(R.string.cd_back)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.settings_title)).assertIsDisplayed()
        rule.onNodeWithContentDescription(text(R.string.cd_back)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.app_name)).assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // Manual update check (About)
    // -------------------------------------------------------------------------

    private fun openAbout() {
        rule.onNodeWithContentDescription(text(R.string.home_settings)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.settings_about_open)).performScrollTo().performClick()
        rule.waitForIdle()
    }

    @Test
    fun about_updateCheckIsManualAndShowsAvailableThenDownload() {
        setApp(MainViewModel.UiState(serviceBound = true, initialLoadComplete = true))
        openAbout()

        rule.onNodeWithText(text(R.string.about_update_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.about_update_idle)).assertIsDisplayed()

        rule.onNodeWithText(text(R.string.about_update_check)).performClick()
        rule.waitForIdle()
        assert("checkUpdate" in calls)
        updateUpdate { it.copy(check = UpdateUiState.Checking) }
        rule.onNodeWithText(text(R.string.about_update_checking)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.about_update_check)).assertIsNotEnabled()

        updateUpdate { it.copy(check = UpdateUiState.Available(testManifest)) }
        rule.onNodeWithText(text(R.string.about_update_available, "1.0.4")).assertIsDisplayed()
        // The update card shows a plain-text teaser; tapping it opens the Markdown dialog.
        rule.onNodeWithText("Fixed waking the camera").assertIsDisplayed()
        rule.onNodeWithText(text(R.string.about_update_release_notes)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.about_release_notes_title)).assertIsDisplayed()
        rule.onAllNodesWithText("Fixed waking the camera").assertCountEquals(2)
        rule.onNodeWithText(text(R.string.about_release_notes_view_on_github)).assertIsDisplayed()
        rule.onAllNodesWithText(text(R.string.about_update_download_size, "8.3 MB")).assertCountEquals(2)
        rule.onNodeWithContentDescription(text(R.string.action_close)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.about_release_notes_view_on_github)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.about_update_download_size, "8.3 MB")).performClick()
        rule.waitForIdle()
        assert("downloadUpdate" in calls)

        updateUpdate { it.copy(download = DownloadState.DOWNLOADING) }
        rule.onNodeWithText(text(R.string.about_update_cancel_download)).performClick()
        rule.waitForIdle()
        assert("cancelUpdateDownload" in calls)

        updateUpdate { it.copy(download = DownloadState.READY) }
        rule.onNodeWithText(text(R.string.about_update_install)).performClick()
        rule.waitForIdle()
        assert("installUpdate" in calls)

        updateUpdate { it.copy(download = DownloadState.FAILED, downloadError = "timeout") }
        rule.onNodeWithText(text(R.string.about_update_download_failed, "timeout")).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.about_update_download_size, "8.3 MB")).assertIsDisplayed()
    }

    @Test
    fun about_updateUpToDateAndFailedStates() {
        setApp(MainViewModel.UiState(serviceBound = true, initialLoadComplete = true))
        openAbout()

        updateUpdate { it.copy(check = UpdateUiState.UpToDate("1.0.3")) }
        rule.onNodeWithText(text(R.string.about_update_up_to_date)).assertIsDisplayed()

        updateUpdate { it.copy(check = UpdateUiState.Failed("HTTP 404"), checkError = "HTTP 404") }
        rule.onNodeWithText(text(R.string.about_update_failed, "HTTP 404")).assertIsDisplayed()

        // A failed re-check keeps the version already offered, and shows why the check failed.
        updateUpdate { it.copy(check = UpdateUiState.Available(testManifest), checkError = "timeout") }
        rule.onNodeWithText(text(R.string.about_update_available, "1.0.4")).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.about_update_failed, "timeout")).assertIsDisplayed()
    }

    @Test
    fun about_releaseNotesDialogClosesOnBackWithoutLeavingAbout() {
        setApp(MainViewModel.UiState(serviceBound = true, initialLoadComplete = true))
        openAbout()
        updateUpdate { it.copy(check = UpdateUiState.Available(testManifest)) }

        rule.onNodeWithText(text(R.string.about_update_release_notes)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.about_release_notes_title)).assertIsDisplayed()

        pressBack()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.about_release_notes_title)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.about_title)).assertIsDisplayed()
    }

    @Test
    fun settings_aboutSystemBackReturnsToSettings() {
        setApp(MainViewModel.UiState(serviceBound = true, initialLoadComplete = true))

        rule.onNodeWithContentDescription(text(R.string.home_settings)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.settings_about_open)).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.about_title)).assertIsDisplayed()

        pressBack()
        rule.onNodeWithText(text(R.string.settings_title)).assertIsDisplayed()
    }

    @Test
    fun home_showsDetailsWhenNotConnected() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                connectionState = ConnectionState.Idle
            )
        )

        rule.onAllNodesWithText(text(R.string.home_camera_details))[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.details_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.details_model)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.details_unknown)).assertIsDisplayed()
        rule.onNodeWithText("0x0A0B0C0D").assertIsDisplayed()
        rule.onNodeWithText(text(R.string.details_send_now)).assertIsNotEnabled()
        rule.onNodeWithText(text(R.string.send_now_unavailable_not_connected)).assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // Map
    // -------------------------------------------------------------------------

    @Test
    fun home_mapPreviewShowsMarkerNoLocationAndExpandsToInteractivePage() {
        // Fresh install (no camera, no fix): the preview is still visible with an explicit
        // "No location available" overlay and no marker.
        setApp(MainViewModel.UiState(serviceBound = true, initialLoadComplete = true))

        rule.onNodeWithTag(LocationMapTestTags.MAP).performScrollTo().assertIsDisplayed()
        rule.onNodeWithContentDescription(text(R.string.map_expand)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(text(R.string.map_no_location)).assertIsDisplayed()
        rule.onNodeWithTag(LocationMapTestTags.MARKER).assertDoesNotExist()

        // Expanded map without a fix has no recenter action; back returns home.
        rule.onNodeWithContentDescription(text(R.string.map_expand)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.map_title)).assertIsDisplayed()
        rule.onNodeWithTag(LocationMapTestTags.MAP).assertIsDisplayed()
        rule.onNodeWithContentDescription(text(R.string.map_recenter)).assertDoesNotExist()

        rule.onNodeWithContentDescription(text(R.string.cd_back)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.app_name)).assertIsDisplayed()

        // Live fix arrives: marker replaces the overlay, preview follows the new fix.
        update {
            it.copy(
                gpsState = GpsState(
                    status = LocationStatus.Ready,
                    latitude = 39.9,
                    longitude = 116.4,
                    accuracyMeters = 8f
                )
            )
        }
        rule.onNodeWithTag(LocationMapTestTags.MARKER).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.map_no_location)).assertDoesNotExist()

        update {
            it.copy(gpsState = it.gpsState.copy(latitude = 31.230416, longitude = 121.473701))
        }
        rule.onNodeWithTag(LocationMapTestTags.MARKER).assertIsDisplayed()

        // Expanded map offers recenter; new fixes do not close the page or remove the action.
        rule.onNodeWithContentDescription(text(R.string.map_expand)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.map_title)).assertIsDisplayed()
        rule.onNodeWithContentDescription(text(R.string.map_recenter)).assertIsDisplayed().performClick()
        rule.waitForIdle()
        update {
            it.copy(gpsState = it.gpsState.copy(latitude = 31.2305, longitude = 121.4738))
        }
        rule.onNodeWithContentDescription(text(R.string.map_recenter)).assertIsDisplayed()
        rule.onNodeWithTag(LocationMapTestTags.MARKER).assertIsDisplayed()

        // Predictive/system back from the map returns home.
        pressBack()
        rule.onNodeWithText(text(R.string.app_name)).assertIsDisplayed()
    }

    @Test
    fun home_mapPrivacyMaskCoversMapAndTogglesFromCardAndMapPage() {
        setApp(
            MainViewModel.UiState(
                serviceBound = true,
                initialLoadComplete = true,
                gpsState = GpsState(
                    status = LocationStatus.Ready,
                    latitude = 39.9,
                    longitude = 116.4,
                    accuracyMeters = 8f
                )
            )
        )

        // Mask is off by default: no overlay, the map is visible.
        rule.onNodeWithTag(LocationMapTestTags.PRIVACY_MASK).assertDoesNotExist()
        rule.onNodeWithContentDescription(text(R.string.map_privacy_mask_hide)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithContentDescription(text(R.string.map_privacy_mask_hide)).performClick()
        rule.waitForIdle()
        assertEquals("mapPrivacy:true", calls.last())

        // Turning the mask on covers the map with the frosted overlay.
        update { it.copy(mapPrivacyMask = true) }
        rule.onNodeWithTag(LocationMapTestTags.PRIVACY_MASK).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(text(R.string.map_privacy_mask_chip)).assertIsDisplayed()
        rule.onNodeWithContentDescription(text(R.string.map_privacy_mask_show)).assertIsDisplayed()

        // The toggle also works on the expanded map page.
        rule.onNodeWithContentDescription(text(R.string.map_expand)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.map_title)).assertIsDisplayed()
        rule.onNodeWithTag(LocationMapTestTags.PRIVACY_MASK).assertIsDisplayed()
        rule.onNodeWithContentDescription(text(R.string.map_privacy_mask_show)).performClick()
        rule.waitForIdle()
        assertEquals("mapPrivacy:false", calls.last())
    }

    @Test
    fun home_mapConnectivityBadgeShowsOnlyOfflineAndUnavailable() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                gpsState = GpsState(
                    status = LocationStatus.Ready,
                    latitude = 39.9,
                    longitude = 116.4,
                    accuracyMeters = 8f
                )
            ),
            initialConnectivity = MapConnectivityStatus.Offline
        )
        rule.onNodeWithTag(LocationMapTestTags.CONNECTIVITY_BADGE).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(text(R.string.map_status_offline)).assertIsDisplayed()

        // Network path exists but tiles failed: distinct from offline.
        updateConnectivity(MapConnectivityStatus.Unavailable)
        rule.onNodeWithTag(LocationMapTestTags.CONNECTIVITY_BADGE).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.map_status_unavailable)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.map_status_offline)).assertDoesNotExist()

        // Healthy or still-loading states render no chip at all.
        listOf(
            MapConnectivityStatus.Available,
            MapConnectivityStatus.Checking,
            MapConnectivityStatus.Loading
        ).forEach { status ->
            updateConnectivity(status)
            rule.onNodeWithTag(LocationMapTestTags.CONNECTIVITY_BADGE).assertDoesNotExist()
            rule.onNodeWithText(text(R.string.map_status_unavailable)).assertDoesNotExist()
            rule.onNodeWithText(text(R.string.map_status_offline)).assertDoesNotExist()
        }
    }

    @Test
    fun home_mapPreviewRevealWaitsForReadyAndUsesInitialFix() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                connectionState = ConnectionState.Ready,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                activeCameraName = camera.name,
                gpsState = GpsState(
                    status = LocationStatus.Ready,
                    latitude = 39.9,
                    longitude = 116.4,
                    accuracyMeters = 8f
                )
            ),
            initialReveal = false
        )

        // Held behind the neutral placeholder: no fallback view, marker or overlay yet.
        rule.onNodeWithTag(LocationMapTestTags.MAP).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(LocationMapTestTags.PLACEHOLDER).assertIsDisplayed()
        rule.onNodeWithTag(LocationMapTestTags.CONTENT).assertDoesNotExist()
        rule.onNodeWithTag(LocationMapTestTags.MARKER).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.map_no_location)).assertDoesNotExist()

        // Ready: the surface reveals with the snapshot fix already placed (no fallback snap).
        updateReveal(true)
        rule.onNodeWithTag(LocationMapTestTags.PLACEHOLDER).assertDoesNotExist()
        rule.onNodeWithTag(LocationMapTestTags.CONTENT).assertIsDisplayed()
        rule.onNodeWithTag(LocationMapTestTags.MARKER).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.map_no_location)).assertDoesNotExist()
    }

    @Test
    fun home_mapPreviewAppliesFixArrivingWhileLoadingBeforeReveal() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name
            ),
            initialReveal = false
        )
        rule.onNodeWithTag(LocationMapTestTags.MAP).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(LocationMapTestTags.PLACEHOLDER).assertIsDisplayed()
        rule.onNodeWithTag(LocationMapTestTags.MARKER).assertDoesNotExist()

        // Fix arrives while the map is still held; it must not render behind the placeholder.
        update {
            it.copy(
                gpsState = GpsState(
                    status = LocationStatus.Ready,
                    latitude = 39.9,
                    longitude = 116.4,
                    accuracyMeters = 8f
                )
            )
        }
        rule.onNodeWithTag(LocationMapTestTags.PLACEHOLDER).assertIsDisplayed()
        rule.onNodeWithTag(LocationMapTestTags.MARKER).assertDoesNotExist()

        // Reveal applies the queued fix first; the no-location overlay never appears.
        updateReveal(true)
        rule.onNodeWithTag(LocationMapTestTags.PLACEHOLDER).assertDoesNotExist()
        rule.onNodeWithTag(LocationMapTestTags.CONTENT).assertIsDisplayed()
        rule.onNodeWithTag(LocationMapTestTags.MARKER).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.map_no_location)).assertDoesNotExist()
    }

    @Test
    fun home_mapPreviewHiddenWhenSettingDisabled() {
        setApp(MainViewModel.UiState(serviceBound = true, showMapPreview = false, initialLoadComplete = true))

        rule.onNodeWithTag(LocationMapTestTags.MAP).assertDoesNotExist()

        update { it.copy(showMapPreview = true) }
        rule.onNodeWithTag(LocationMapTestTags.MAP).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settings_mapSectionTogglesPreviewAndSelectsSource() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                mapSource = MapSources.OpenFreeMap,
                showMapPreview = true
            )
        )

        openSettings()
        openSettingsPage(R.string.settings_section_map)
        rule.onNodeWithText(text(R.string.settings_map_preview_title))
            .performScrollTo()
            .assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_map_source_title)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(text(R.string.map_source_openfreemap_desc)).performScrollTo().assertIsDisplayed()

        // The Map page only carries the preview switch and the source picker.
        rule.onAllNodes(isToggleable())[0].performClick()
        rule.waitForIdle()
        assert("mapPreview:false" in calls)

        rule.onNodeWithText("AMap").performScrollTo().performClick()
        rule.waitForIdle()
        assert("mapSource:amap" in calls)
        update { it.copy(mapSource = MapSources.AMap) }
        rule.onNodeWithText(text(R.string.map_source_amap_desc)).performScrollTo().assertIsDisplayed()

        rule.onNodeWithText("Google").performScrollTo().performClick()
        rule.waitForIdle()
        assert("mapSource:google" in calls)
        update { it.copy(mapSource = MapSources.Google) }
        rule.onNodeWithText(text(R.string.map_source_google_desc)).performScrollTo().assertIsDisplayed()

        rule.onNodeWithText("OpenFreeMap").performScrollTo().performClick()
        rule.waitForIdle()
        assert("mapSource:openfreemap" in calls)
        update { it.copy(mapSource = MapSources.OpenFreeMap) }
        rule.onNodeWithText(text(R.string.map_source_openfreemap_desc)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun mapSourceAmapKeepsNumericCoordinatesInWgs84() {
        setApp(
            MainViewModel.UiState(
                initialLoadComplete = true,
                serviceBound = true,
                connectionState = ConnectionState.Ready,
                savedCameras = listOf(camera),
                defaultCameraName = camera.name,
                activeCameraName = camera.name,
                mapSource = MapSources.AMap,
                gpsState = GpsState(
                    status = LocationStatus.Ready,
                    latitude = 31.230416,
                    longitude = 121.473701,
                    accuracyMeters = 8f,
                    altitudeMeters = 12.0
                )
            )
        )

        // Home preview renders with AMap selected; the numeric UI still shows the WGS-84 fix.
        rule.onNodeWithTag(LocationMapTestTags.MARKER).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.home_camera_details)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.details_latitude_north, "31.230416")).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.details_longitude_east, "121.473701")).assertIsDisplayed()
    }
}
