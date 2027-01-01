package info.skyblond.nsp.ui

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import info.skyblond.nsp.BuildConfig
import info.skyblond.nsp.R
import info.skyblond.nsp.data.LocationAccuracy
import info.skyblond.nsp.data.LocationRefreshMode
import info.skyblond.nsp.data.PairedCamera
import info.skyblond.nsp.data.PairingDataSelection
import info.skyblond.nsp.map.MapSource
import info.skyblond.nsp.service.LocationPermission
import info.skyblond.nsp.ui.theme.Motion

/** Pages of the Settings stack: the hub plus one focused subpage per category. */
enum class SettingsPage(val titleRes: Int) {
    Root(R.string.settings_title),
    Cameras(R.string.cameras_title),
    Connection(R.string.settings_section_camera),
    Location(R.string.settings_section_location),
    Map(R.string.settings_section_map),
    BackgroundPermissions(R.string.settings_page_background_permissions),
    Advanced(R.string.settings_page_advanced)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: MainViewModel.UiState,
    batteryExempt: Boolean,
    onBack: () -> Unit,
    onAddCamera: () -> Unit,
    onConnectCamera: (PairedCamera) -> Unit,
    onDisconnect: () -> Unit,
    onSetDefault: (PairedCamera) -> Unit,
    onDeleteCamera: (PairedCamera) -> Unit,
    onRemovePairingData: (PairingDataSelection) -> Unit,
    onAutoExtract: (PairedCamera) -> Unit,
    onConnectWithFixedId: () -> Unit,
    onAutoConnectChange: (Boolean) -> Unit,
    onSyncClockChange: (Boolean) -> Unit,
    onGpsEnabledChange: (Boolean) -> Unit,
    onLocationRefreshChange: (LocationRefreshMode) -> Unit,
    onLocationAccuracyChange: (LocationAccuracy) -> Unit,
    onMapPreviewChange: (Boolean) -> Unit,
    onMapSourceChange: (MapSource) -> Unit,
    onMapPrivacyMaskChange: (Boolean) -> Unit = {},
    onSpoofNameChange: (String) -> Unit,
    onFixedDeviceIdChange: (String) -> Unit,
    onAllowBackground: () -> Unit,
    onOpenDetails: (PairedCamera) -> Unit,
    onCameraAliasChange: (PairedCamera, String) -> Unit = { _, _ -> },
    onOpenAbout: () -> Unit = {},
    permissionStatus: PermissionStatus? = null,
    page: SettingsPage = SettingsPage.Root,
    onPageChange: (SettingsPage) -> Unit = {}
) {
    val context = LocalContext.current
    var pendingForget by remember { mutableStateOf<PairedCamera?>(null) }
    var pendingRename by remember { mutableStateOf<PairedCamera?>(null) }
    var showPairingDataDialog by remember { mutableStateOf(false) }
    var eventLogExpanded by rememberSaveable { mutableStateOf(false) }
    val permissions = permissionStatus ?: rememberPermissionStatus()

    Scaffold { padding ->
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState != SettingsPage.Root
                val spec = tween<Float>(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)
                if (forward) {
                    (slideInHorizontally(tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)) { it / 4 } +
                        fadeIn(spec)) togetherWith
                        fadeOut(tween(Motion.DurationShort, easing = Motion.EmphasizedAccelerate))
                } else {
                    fadeIn(spec) togetherWith
                        (slideOutHorizontally(tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)) { it / 4 } +
                            fadeOut(tween(Motion.DurationShort, easing = Motion.EmphasizedAccelerate)))
                }
            },
            modifier = Modifier.fillMaxSize(),
            label = "settingsPage"
        ) { target ->
            ScreenColumn(
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                SettingsHeader(
                    title = stringResource(target.titleRes),
                    onBack = {
                        if (target == SettingsPage.Root) onBack() else onPageChange(SettingsPage.Root)
                    }
                )
                when (target) {
                    SettingsPage.Root -> SettingsRootContent(
                        uiState = uiState,
                        batteryExempt = batteryExempt,
                        permissions = permissions,
                        onPageChange = onPageChange,
                        onOpenAbout = onOpenAbout
                    )

                    SettingsPage.Cameras -> CamerasPage(
                        uiState = uiState,
                        onAddCamera = onAddCamera,
                        onConnectCamera = onConnectCamera,
                        onDisconnect = onDisconnect,
                        onSetDefault = onSetDefault,
                        onAutoExtract = onAutoExtract,
                        onOpenDetails = onOpenDetails,
                        onEditAlias = { pendingRename = it },
                        onConnectWithFixedId = onConnectWithFixedId,
                        onForget = { pendingForget = it },
                        onRemovePairingData = { showPairingDataDialog = true }
                    )

                    SettingsPage.Connection -> ConnectionPage(
                        autoConnect = uiState.autoConnect,
                        syncClock = uiState.syncClock,
                        onAutoConnectChange = onAutoConnectChange,
                        onSyncClockChange = onSyncClockChange
                    )

                    SettingsPage.Location -> LocationPage(
                        gpsEnabled = uiState.gpsEnabled,
                        mode = uiState.locationRefreshMode,
                        accuracy = uiState.locationAccuracy,
                        onGpsEnabledChange = onGpsEnabledChange,
                        onLocationRefreshChange = onLocationRefreshChange,
                        onLocationAccuracyChange = onLocationAccuracyChange
                    )

                    SettingsPage.Map -> MapPage(
                        showMapPreview = uiState.showMapPreview,
                        source = uiState.mapSource,
                        privacyMask = uiState.mapPrivacyMask,
                        onMapPreviewChange = onMapPreviewChange,
                        onMapSourceChange = onMapSourceChange,
                        onMapPrivacyMaskChange = onMapPrivacyMaskChange
                    )

                    SettingsPage.BackgroundPermissions -> BackgroundPermissionsPage(
                        batteryExempt = batteryExempt,
                        permissions = permissions,
                        onAllowBackground = onAllowBackground
                    )

                    SettingsPage.Advanced -> AdvancedPage(
                        uiState = uiState,
                        eventLogExpanded = eventLogExpanded,
                        onEventLogExpandedChange = { eventLogExpanded = it },
                        onSpoofNameChange = onSpoofNameChange,
                        onFixedDeviceIdChange = onFixedDeviceIdChange
                    )
                }
            }
        }
    }

    pendingForget?.let { camera ->
        AlertDialog(
            onDismissRequest = { pendingForget = null },
            title = { Text(stringResource(R.string.cameras_forget_title, camera.displayName)) },
            text = { Text(stringResource(R.string.cameras_forget_body)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingForget = null
                    onDeleteCamera(camera)
                }) {
                    Text(
                        stringResource(R.string.cameras_forget_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingForget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    pendingRename?.let { camera ->
        CameraAliasDialog(
            camera = camera,
            onDismiss = { pendingRename = null },
            onConfirm = { alias ->
                pendingRename = null
                onCameraAliasChange(camera, alias)
            }
        )
    }

    if (showPairingDataDialog) {
        RemovePairingDataDialog(
            uiState = uiState,
            onDismiss = { showPairingDataDialog = false },
            onConfirm = { selection ->
                showPairingDataDialog = false
                onRemovePairingData(selection)
            }
        )
    }
}

@Composable
private fun SettingsRootContent(
    uiState: MainViewModel.UiState,
    batteryExempt: Boolean,
    permissions: PermissionStatus,
    onPageChange: (SettingsPage) -> Unit,
    onOpenAbout: () -> Unit
) {
    SettingsSection(title = stringResource(R.string.settings_group_camera)) {
        SettingsNavRow(
            title = stringResource(R.string.cameras_title),
            summary = camerasSummary(uiState),
            onClick = { onPageChange(SettingsPage.Cameras) }
        ) {
            CameraGlyph(modifier = Modifier.size(20.dp))
        }
        SettingsNavRow(
            title = stringResource(R.string.settings_section_camera),
            summary = connectionSummary(uiState.autoConnect, uiState.syncClock),
            onClick = { onPageChange(SettingsPage.Connection) }
        ) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }

    SettingsSection(title = stringResource(R.string.settings_section_location)) {
        SettingsNavRow(
            title = stringResource(R.string.settings_section_location),
            summary = locationSummary(uiState),
            onClick = { onPageChange(SettingsPage.Location) }
        ) {
            Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        SettingsNavRow(
            title = stringResource(R.string.settings_section_map),
            summary = mapSummary(uiState),
            onClick = { onPageChange(SettingsPage.Map) }
        ) {
            Icon(Icons.Filled.Place, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }

    SettingsSection(title = stringResource(R.string.settings_group_app)) {
        SettingsNavRow(
            title = stringResource(R.string.settings_page_background_permissions),
            summary = permissionsSummary(batteryExempt, permissions),
            onClick = { onPageChange(SettingsPage.BackgroundPermissions) }
        ) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        SettingsNavRow(
            title = stringResource(R.string.settings_page_advanced),
            summary = advancedSummary(uiState.spoofName, uiState.fixedDeviceId),
            onClick = { onPageChange(SettingsPage.Advanced) }
        ) {
            Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }

    SettingsSection(title = stringResource(R.string.settings_section_about)) {
        SettingsNavRow(
            title = stringResource(R.string.settings_about_open),
            summary = stringResource(R.string.settings_summary_about, BuildConfig.VERSION_NAME),
            onClick = onOpenAbout
        ) {
            Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun camerasSummary(uiState: MainViewModel.UiState): String {
    val connectedCamera = uiState.activeCameraName
        ?.takeIf { uiState.connectionState.isConnected }
        ?.let { name ->
            uiState.savedCameras.firstOrNull { it.name == name }?.displayName ?: name
        }
    return when {
        connectedCamera != null ->
            stringResource(R.string.settings_summary_cameras_connected, connectedCamera)
        uiState.savedCameras.isEmpty() -> stringResource(R.string.cameras_empty)
        else -> pluralStringResource(
            R.plurals.settings_summary_cameras_count,
            uiState.savedCameras.size,
            uiState.savedCameras.size
        )
    }
}

@Composable
private fun connectionSummary(autoConnect: Boolean, syncClock: Boolean): String {
    val on = stringResource(R.string.home_state_on)
    val off = stringResource(R.string.home_state_off)
    return stringResource(
        R.string.settings_summary_connection,
        if (autoConnect) on else off,
        if (syncClock) on else off
    )
}

@Composable
private fun locationSummary(uiState: MainViewModel.UiState): String =
    if (!uiState.gpsEnabled) {
        stringResource(R.string.settings_summary_location_off)
    } else {
        stringResource(
            R.string.settings_summary_location,
            stringResource(uiState.locationRefreshMode.labelRes()),
            uiState.locationAccuracy.meters
        )
    }

@Composable
private fun mapSummary(uiState: MainViewModel.UiState): String = stringResource(
    if (uiState.showMapPreview) R.string.settings_summary_map_on else R.string.settings_summary_map_off,
    uiState.mapSource.label
)

@Composable
private fun permissionsSummary(batteryExempt: Boolean, permissions: PermissionStatus): String {
    val background = stringResource(
        if (batteryExempt) R.string.settings_summary_background_on
        else R.string.settings_summary_background_off
    )
    val locationDenied = permissions.location == LocationPermission.Denied
    val locationApproximate = permissions.location == LocationPermission.CoarseOnly
    val permissionState = when {
        locationDenied && !permissions.notifications -> R.string.settings_summary_permissions_none
        locationDenied -> R.string.settings_summary_permissions_location_denied
        locationApproximate -> R.string.settings_summary_permissions_approximate
        !permissions.notifications -> R.string.settings_summary_permissions_notifications_denied
        else -> R.string.settings_summary_permissions_ok
    }
    return stringResource(R.string.settings_summary_permissions, background, stringResource(permissionState))
}

@Composable
private fun advancedSummary(spoofName: String, fixedDeviceId: String): String {
    val identity = spoofName.ifBlank { fixedDeviceId }
    return if (identity.isBlank()) {
        stringResource(R.string.settings_summary_advanced_default)
    } else {
        stringResource(R.string.settings_summary_advanced_custom, identity)
    }
}

data class PermissionStatus(val location: LocationPermission, val notifications: Boolean)

@Composable
fun rememberPermissionStatus(): PermissionStatus {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var status by remember {
        mutableStateOf(readPermissionStatus(context))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = readPermissionStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return status
}

private fun readPermissionStatus(context: Context): PermissionStatus = PermissionStatus(
    location = RequiredPermissions.locationPermission(context),
    notifications = RequiredPermissions.notificationsGranted(context)
)
