package info.skyblond.nsp.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import info.skyblond.nsp.R
import info.skyblond.nsp.data.LocationAccuracy
import info.skyblond.nsp.data.LocationRefreshMode
import info.skyblond.nsp.data.PairedCamera
import info.skyblond.nsp.data.PairingDataSelection
import info.skyblond.nsp.map.MapSource
import info.skyblond.nsp.service.ConnectionState
import info.skyblond.nsp.service.LocationPermission
import info.skyblond.nsp.ui.theme.Motion

@Composable
internal fun CamerasPage(
    uiState: MainViewModel.UiState,
    onAddCamera: () -> Unit,
    onConnectCamera: (PairedCamera) -> Unit,
    onDisconnect: () -> Unit,
    onSetDefault: (PairedCamera) -> Unit,
    onAutoExtract: (PairedCamera) -> Unit,
    onOpenDetails: (PairedCamera) -> Unit,
    onEditAlias: (PairedCamera) -> Unit,
    onConnectWithFixedId: () -> Unit,
    onForget: (PairedCamera) -> Unit,
    onRemovePairingData: () -> Unit
) {
    SettingsCard {
        Column {
            if (uiState.savedCameras.isEmpty()) {
                Text(
                    text = stringResource(R.string.cameras_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp)
                )
            } else {
                uiState.savedCameras.forEach { camera ->
                    SavedCameraCard(
                        camera = camera,
                        isDefault = uiState.defaultCameraName == camera.name,
                        isConnected = uiState.connectionState.isConnected &&
                            uiState.activeCameraName == camera.name,
                        isActive = uiState.activeCameraName == camera.name,
                        connectionState = uiState.connectionState,
                        batteryPercent = uiState.cameraInfo.batteryPercent
                            .takeIf { uiState.activeCameraName == camera.name && uiState.connectionState.isConnected },
                        onConnect = { onConnectCamera(camera) },
                        onDisconnect = onDisconnect,
                        onToggleDefault = { onSetDefault(camera) },
                        onDetails = { onOpenDetails(camera) },
                        onEditAlias = { onEditAlias(camera) },
                        onAutoExtract = { onAutoExtract(camera) },
                        onForget = { onForget(camera) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            InCardActionRow(
                title = stringResource(R.string.cameras_add),
                onClick = onAddCamera
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            if (uiState.fixedDeviceId.isNotBlank()) {
                InCardActionRow(
                    title = stringResource(R.string.cameras_fixed_id),
                    onClick = onConnectWithFixedId
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
            if (uiState.savedCameras.isNotEmpty() ||
                uiState.spoofName.isNotBlank() ||
                uiState.fixedDeviceId.isNotBlank()
            ) {
                InCardActionRow(
                    title = stringResource(R.string.cameras_pairing_data),
                    destructive = true,
                    onClick = onRemovePairingData
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
internal fun ConnectionPage(
    autoConnect: Boolean,
    syncClock: Boolean,
    onAutoConnectChange: (Boolean) -> Unit,
    onSyncClockChange: (Boolean) -> Unit
) {
    SettingsCard {
        SettingSwitchRow(
            title = stringResource(R.string.settings_auto_connect_title),
            body = stringResource(R.string.settings_auto_connect_body).ifBlank { null },
            checked = autoConnect,
            onCheckedChange = onAutoConnectChange
        ) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        SettingSwitchRow(
            title = stringResource(R.string.settings_sync_clock_title),
            body = stringResource(R.string.settings_sync_clock_body).ifBlank { null },
            checked = syncClock,
            onCheckedChange = onSyncClockChange
        ) {
            ClockGlyph(modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun LocationPage(
    gpsEnabled: Boolean,
    mode: LocationRefreshMode,
    accuracy: LocationAccuracy,
    onGpsEnabledChange: (Boolean) -> Unit,
    onLocationRefreshChange: (LocationRefreshMode) -> Unit,
    onLocationAccuracyChange: (LocationAccuracy) -> Unit
) {
    SettingsCard {
        SettingSwitchRow(
            title = stringResource(R.string.settings_gps_title),
            body = stringResource(R.string.settings_gps_body).ifBlank { null },
            checked = gpsEnabled,
            onCheckedChange = onGpsEnabledChange
        ) {
            Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        LocationRefreshSetting(
            mode = mode,
            onChange = onLocationRefreshChange
        )
        LocationAccuracySetting(
            accuracy = accuracy,
            onChange = onLocationAccuracyChange
        )
    }
}

@Composable
internal fun MapPage(
    showMapPreview: Boolean,
    source: MapSource,
    privacyMask: Boolean,
    onMapPreviewChange: (Boolean) -> Unit,
    onMapSourceChange: (MapSource) -> Unit,
    onMapPrivacyMaskChange: (Boolean) -> Unit
) {
    SettingsCard {
        SettingSwitchRow(
            title = stringResource(R.string.settings_map_preview_title),
            body = null,
            checked = showMapPreview,
            onCheckedChange = onMapPreviewChange
        ) {
            Icon(Icons.Filled.Place, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        SettingSwitchRow(
            title = stringResource(R.string.settings_map_privacy_title),
            body = stringResource(R.string.settings_map_privacy_body),
            checked = privacyMask,
            onCheckedChange = onMapPrivacyMaskChange
        ) {
            PrivacyGlyph(modifier = Modifier.size(18.dp))
        }
        MapSourceSetting(
            source = source,
            onChange = onMapSourceChange
        )
    }
}

@Composable
internal fun BackgroundPermissionsPage(
    batteryExempt: Boolean,
    permissions: PermissionStatus,
    onAllowBackground: () -> Unit
) {
    val context = LocalContext.current
    SettingsCard {
        SettingStatusRow(
            title = stringResource(R.string.settings_background_title),
            body = stringResource(R.string.settings_background_body).ifBlank { null },
            status = stringResource(
                if (batteryExempt) R.string.settings_background_on else R.string.settings_background_off
            ),
            ok = batteryExempt,
            onClick = onAllowBackground
        ) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        SettingStatusRow(
            title = stringResource(R.string.settings_location_title),
            body = if (permissions.location == LocationPermission.CoarseOnly) {
                stringResource(R.string.settings_location_approximate_body)
            } else null,
            status = stringResource(
                when (permissions.location) {
                    LocationPermission.Precise -> R.string.settings_location_granted
                    LocationPermission.CoarseOnly -> R.string.settings_location_approximate
                    LocationPermission.Denied -> R.string.settings_location_denied
                }
            ),
            ok = permissions.location == LocationPermission.Precise,
            onClick = { openAppSettings(context) }
        ) {
            Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        SettingStatusRow(
            title = stringResource(R.string.settings_notifications_title),
            status = stringResource(
                if (permissions.notifications) R.string.settings_notifications_granted
                else R.string.settings_notifications_denied
            ),
            ok = permissions.notifications,
            onClick = { openAppSettings(context) }
        ) {
            Icon(Icons.Filled.Notifications, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun AdvancedPage(
    uiState: MainViewModel.UiState,
    eventLogExpanded: Boolean,
    onEventLogExpandedChange: (Boolean) -> Unit,
    onSpoofNameChange: (String) -> Unit,
    onFixedDeviceIdChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text(
            text = stringResource(R.string.settings_advanced_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        SettingsSection(title = stringResource(R.string.settings_advanced_title)) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = uiState.spoofName,
                    onValueChange = onSpoofNameChange,
                    label = { Text(stringResource(R.string.settings_controller_name_title)) },
                    placeholder = { Text(stringResource(R.string.settings_controller_name_placeholder)) },
                    supportingText = { Text(stringResource(R.string.settings_controller_name_support)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = uiState.fixedDeviceId,
                    onValueChange = onFixedDeviceIdChange,
                    label = { Text(stringResource(R.string.settings_fixed_id_title)) },
                    placeholder = { Text(stringResource(R.string.settings_fixed_id_placeholder)) },
                    supportingText = { Text(stringResource(R.string.settings_fixed_id_support)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        SettingsCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable { onEventLogExpandedChange(!eventLogExpanded) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlyphBadge(
                    size = 36.dp,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = stringResource(R.string.settings_events_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (eventLogExpanded) {
                        Icons.Filled.KeyboardArrowUp
                    } else {
                        Icons.Filled.KeyboardArrowDown
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            AnimatedVisibility(
                visible = eventLogExpanded,
                enter = expandVertically(tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)) +
                    fadeIn(tween(Motion.DurationMedium)),
                exit = shrinkVertically(tween(Motion.DurationShort, easing = Motion.EmphasizedAccelerate)) +
                    fadeOut(tween(Motion.DurationShort))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (uiState.lastEvents.isEmpty()) {
                        Text(
                            text = stringResource(R.string.events_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        uiState.lastEvents.take(30).forEach { event ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 6.dp)
                                        .size(4.dp)
                                        .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape)
                                )
                                Text(
                                    text = event,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RemovePairingDataDialog(
    uiState: MainViewModel.UiState,
    onDismiss: () -> Unit,
    onConfirm: (PairingDataSelection) -> Unit
) {
    var selectedCameras by remember { mutableStateOf(emptySet<String>()) }
    var removeControllerName by remember { mutableStateOf(false) }
    var removeFixedId by remember { mutableStateOf(false) }
    val hasControllerName = uiState.spoofName.isNotBlank()
    val hasFixedId = uiState.fixedDeviceId.isNotBlank()
    val hasAny = uiState.savedCameras.isNotEmpty() || hasControllerName || hasFixedId
    val allSelected = uiState.savedCameras.all { it.name in selectedCameras } &&
        (!hasControllerName || removeControllerName) &&
        (!hasFixedId || removeFixedId)
    val hasSelection = selectedCameras.isNotEmpty() || removeControllerName || removeFixedId
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cameras_pairing_data_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.cameras_pairing_data_body),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (!hasAny) {
                    Text(
                        text = stringResource(R.string.cameras_pairing_data_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    TextButton(
                        onClick = {
                            if (allSelected) {
                                selectedCameras = emptySet()
                                removeControllerName = false
                                removeFixedId = false
                            } else {
                                selectedCameras = uiState.savedCameras.map { it.name }.toSet()
                                removeControllerName = hasControllerName
                                removeFixedId = hasFixedId
                            }
                        }
                    ) {
                        Text(
                            stringResource(
                                if (allSelected) R.string.cameras_pairing_data_clear_selection
                                else R.string.cameras_pairing_data_select_all
                            )
                        )
                    }
                    Column(
                        modifier = Modifier
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        uiState.savedCameras.forEach { camera ->
                            PairingDataRow(
                                checked = camera.name in selectedCameras,
                                title = camera.displayName,
                                subtitle = camera.serial?.let { stringResource(R.string.cameras_serial, it) }
                                    ?: stringResource(R.string.cameras_controller_id, camera.device),
                                onCheckedChange = { checked ->
                                    selectedCameras = if (checked) {
                                        selectedCameras + camera.name
                                    } else {
                                        selectedCameras - camera.name
                                    }
                                }
                            )
                        }
                        if (hasControllerName) {
                            PairingDataRow(
                                checked = removeControllerName,
                                title = stringResource(R.string.settings_controller_name_title),
                                subtitle = uiState.spoofName,
                                onCheckedChange = { removeControllerName = it }
                            )
                        }
                        if (hasFixedId) {
                            PairingDataRow(
                                checked = removeFixedId,
                                title = stringResource(R.string.cameras_pairing_data_fixed_id),
                                subtitle = uiState.fixedDeviceId,
                                onCheckedChange = { removeFixedId = it }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        PairingDataSelection(
                            cameraNames = selectedCameras,
                            removeControllerName = removeControllerName,
                            removeFixedId = removeFixedId
                        )
                    )
                },
                enabled = hasSelection
            ) {
                Text(
                    stringResource(R.string.cameras_pairing_data_confirm),
                    color = if (hasSelection) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun PairingDataRow(
    checked: Boolean,
    title: String,
    subtitle: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun SavedCameraCard(
    camera: PairedCamera,
    isDefault: Boolean,
    isConnected: Boolean,
    isActive: Boolean,
    connectionState: ConnectionState,
    batteryPercent: Int?,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onToggleDefault: () -> Unit,
    onDetails: () -> Unit,
    onEditAlias: () -> Unit,
    onAutoExtract: () -> Unit,
    onForget: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val connecting = isActive && connectionState.isInProgress
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        // Identity: glyph + name/serial + overflow menu.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlyphBadge(
                size = 44.dp,
                shape = RoundedCornerShape(14.dp),
                containerColor = if (isConnected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (isConnected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            ) {
                CameraGlyph(modifier = Modifier.size(22.dp))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = camera.displayName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = camera.serial?.let { stringResource(R.string.cameras_serial, it) }
                        ?: stringResource(R.string.cameras_controller_id, camera.device),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cd_more))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.home_camera_details)) },
                        onClick = {
                            menuOpen = false
                            onDetails()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.cameras_edit_alias)) },
                        onClick = {
                            menuOpen = false
                            onEditAlias()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.cameras_recover_id)) },
                        onClick = {
                            menuOpen = false
                            onAutoExtract()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.cameras_forget)) },
                        onClick = {
                            menuOpen = false
                            onForget()
                        }
                    )
                }
            }
        }

        // Live state chips: neutral chips unless something needs your attention.
        val hasState = isConnected || connecting || isDefault || batteryPercent != null
        if (hasState) Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when {
                isConnected -> StatusPill(
                    text = stringResource(R.string.home_camera_connected),
                    icon = Icons.Filled.CheckCircle,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                connecting -> StatusPill(
                    text = cameraStatusText(connectionState, autoConnect = true),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            if (isDefault) {
                StatusPill(
                    text = stringResource(R.string.cameras_default_badge),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (batteryPercent != null) {
                StatusPill(
                    text = stringResource(R.string.home_battery_value, batteryPercent),
                    containerColor = if (batteryPercent < 20) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    contentColor = if (batteryPercent < 20) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }

        // Configuration shortcuts: one tonal action + a compact text action side by side.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when {
                isConnected -> FilledTonalButton(
                    onClick = onDisconnect,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                ) { Text(stringResource(R.string.home_disconnect)) }
                connecting -> OutlinedButton(
                    onClick = onDisconnect,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                ) { Text(stringResource(R.string.action_cancel)) }
                else -> FilledTonalButton(
                    onClick = onConnect,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                ) { Text(stringResource(R.string.cameras_connect_now)) }
            }
            TextButton(
                onClick = onToggleDefault,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    stringResource(
                        if (isDefault) R.string.cameras_stop_auto_short else R.string.cameras_make_default
                    ),
                    maxLines = 1
                )
            }
        }
    }
}
