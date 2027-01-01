package info.skyblond.nsp.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import info.skyblond.nsp.BuildConfig
import info.skyblond.nsp.R
import info.skyblond.nsp.data.LocationRefreshMode
import info.skyblond.nsp.data.PairedCamera

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    uiState: MainViewModel.UiState,
    batteryExempt: Boolean,
    onBack: () -> Unit,
    onAddCamera: () -> Unit,
    onConnectCamera: (PairedCamera) -> Unit,
    onSetDefault: (PairedCamera) -> Unit,
    onDeleteCamera: (PairedCamera) -> Unit,
    onAutoExtract: (PairedCamera) -> Unit,
    onConnectWithFixedId: () -> Unit,
    onAutoConnectChange: (Boolean) -> Unit,
    onSyncClockChange: (Boolean) -> Unit,
    onLocationRefreshChange: (LocationRefreshMode) -> Unit,
    onSpoofNameChange: (String) -> Unit,
    onFixedDeviceIdChange: (String) -> Unit,
    onAllowBackground: () -> Unit,
    onOpenDetails: (PairedCamera) -> Unit
) {
    val context = LocalContext.current
    var pendingForget by remember { mutableStateOf<PairedCamera?>(null) }
    var advancedExpanded by remember { mutableStateOf(false) }
    var activityExpanded by remember { mutableStateOf(false) }
    val permissions = rememberPermissionStatus()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // ---------------- Cameras ----------------
                SectionHeader(stringResource(R.string.cameras_title))
                if (uiState.savedCameras.isEmpty()) {
                    SectionCard {
                        Text(
                            text = stringResource(R.string.cameras_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    uiState.savedCameras.forEach { camera ->
                        SavedCameraCard(
                            camera = camera,
                            isDefault = uiState.defaultCameraName == camera.name,
                            isConnected = uiState.connectionState.isConnected &&
                                uiState.activeCameraName == camera.name,
                            onConnect = { onConnectCamera(camera) },
                            onToggleDefault = { onSetDefault(camera) },
                            onDetails = { onOpenDetails(camera) },
                            onAutoExtract = { onAutoExtract(camera) },
                            onForget = { pendingForget = camera }
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onAddCamera,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = stringResource(R.string.cameras_add),
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                if (uiState.fixedDeviceId.isNotBlank()) {
                    TextButton(
                        onClick = onConnectWithFixedId,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.cameras_fixed_id))
                    }
                }

                // ---------------- Camera behaviour ----------------
                SectionHeader(stringResource(R.string.settings_section_camera))
                SectionCard {
                    SettingSwitchRow(
                        title = stringResource(R.string.settings_auto_connect_title),
                        body = stringResource(R.string.settings_auto_connect_body),
                        checked = uiState.autoConnect,
                        onCheckedChange = onAutoConnectChange
                    )
                    SettingSwitchRow(
                        title = stringResource(R.string.settings_sync_clock_title),
                        body = stringResource(R.string.settings_sync_clock_body),
                        checked = uiState.syncClock,
                        onCheckedChange = onSyncClockChange
                    )
                    LocationRefreshSetting(
                        mode = uiState.locationRefreshMode,
                        onChange = onLocationRefreshChange
                    )
                }

                // ---------------- Background & permissions ----------------
                SectionHeader(stringResource(R.string.settings_section_background))
                SectionCard {
                    SettingStatusRow(
                        title = stringResource(R.string.settings_background_title),
                        body = stringResource(R.string.settings_background_body),
                        status = stringResource(
                            if (batteryExempt) R.string.settings_background_on else R.string.settings_background_off
                        ),
                        ok = batteryExempt,
                        onClick = onAllowBackground
                    )
                    SettingStatusRow(
                        title = stringResource(R.string.settings_location_title),
                        status = stringResource(
                            if (permissions.location) R.string.settings_location_granted
                            else R.string.settings_location_denied
                        ),
                        ok = permissions.location,
                        onClick = { openAppSettings(context) }
                    )
                    SettingStatusRow(
                        title = stringResource(R.string.settings_notifications_title),
                        status = stringResource(
                            if (permissions.notifications) R.string.settings_notifications_granted
                            else R.string.settings_notifications_denied
                        ),
                        ok = permissions.notifications,
                        onClick = { openAppSettings(context) }
                    )
                }

                // ---------------- Advanced ----------------
                SectionHeader(stringResource(R.string.settings_advanced_title))
                SectionCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { advancedExpanded = !advancedExpanded },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_advanced_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = stringResource(R.string.settings_advanced_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = advancedExpanded, onCheckedChange = { advancedExpanded = it })
                    }
                    if (advancedExpanded) {
                        Column(
                            modifier = Modifier.padding(top = 16.dp),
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
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { activityExpanded = !activityExpanded },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.events_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(checked = activityExpanded, onCheckedChange = { activityExpanded = it })
                            }
                            if (activityExpanded) {
                                if (uiState.lastEvents.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.events_empty),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        uiState.lastEvents.take(30).forEach { event ->
                                            Text(
                                                text = "• $event",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ---------------- About ----------------
                SectionHeader(stringResource(R.string.settings_section_about))
                SectionCard {
                    Text(
                        text = stringResource(R.string.settings_about_body, BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = stringResource(R.string.settings_about_text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }

    pendingForget?.let { camera ->
        AlertDialog(
            onDismissRequest = { pendingForget = null },
            title = { Text(stringResource(R.string.cameras_forget_title, camera.name)) },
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
}

@Composable
private fun SavedCameraCard(
    camera: PairedCamera,
    isDefault: Boolean,
    isConnected: Boolean,
    onConnect: () -> Unit,
    onToggleDefault: () -> Unit,
    onDetails: () -> Unit,
    onAutoExtract: () -> Unit,
    onForget: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = camera.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = camera.serial?.let { stringResource(R.string.cameras_serial, it) }
                        ?: stringResource(R.string.cameras_controller_id, camera.device),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isDefault) {
                StatusPill(
                    text = stringResource(R.string.cameras_default_badge),
                    icon = Icons.Filled.Star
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!isConnected) {
                Button(onClick = onConnect, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.cameras_connect_now))
                }
            }
            if (isDefault) {
                FilledTonalButton(onClick = onToggleDefault, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.cameras_remove_default))
                }
            } else {
                FilledTonalButton(onClick = onToggleDefault, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.cameras_make_default))
                }
            }
        }
    }
}

@Composable
private fun LocationRefreshSetting(
    mode: LocationRefreshMode,
    onChange: (LocationRefreshMode) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_location_refresh_title),
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = stringResource(R.string.settings_location_refresh_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
        ) {
            LocationRefreshMode.entries.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = mode == option,
                    onClick = { onChange(option) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = LocationRefreshMode.entries.size
                    ),
                    label = { Text(stringResource(option.labelRes())) }
                )
            }
        }
        Text(
            text = stringResource(mode.descriptionRes()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

private fun LocationRefreshMode.labelRes(): Int = when (this) {
    LocationRefreshMode.POWER_SAVER -> R.string.settings_location_refresh_power_saver
    LocationRefreshMode.BALANCED -> R.string.settings_location_refresh_balanced
    LocationRefreshMode.REALTIME -> R.string.settings_location_refresh_realtime
}

private fun LocationRefreshMode.descriptionRes(): Int = when (this) {
    LocationRefreshMode.POWER_SAVER -> R.string.settings_location_refresh_power_saver_desc
    LocationRefreshMode.BALANCED -> R.string.settings_location_refresh_balanced_desc
    LocationRefreshMode.REALTIME -> R.string.settings_location_refresh_realtime_desc
}

@Composable
private fun SettingSwitchRow(
    title: String,
    body: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingStatusRow(
    title: String,
    status: String,
    ok: Boolean,
    body: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            if (body != null) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        StatusPill(
            text = status,
            containerColor = if (ok) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.errorContainer,
            contentColor = if (ok) MaterialTheme.colorScheme.onSecondaryContainer
            else MaterialTheme.colorScheme.onErrorContainer
        )
    }
}

data class PermissionStatus(val location: Boolean, val notifications: Boolean)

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
    location = RequiredPermissions.locationGranted(context),
    notifications = RequiredPermissions.notificationsGranted(context)
)
