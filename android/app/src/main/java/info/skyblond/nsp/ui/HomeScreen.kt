package info.skyblond.nsp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import info.skyblond.nsp.R
import info.skyblond.nsp.data.PairedCamera
import info.skyblond.nsp.service.ActivityEvent
import info.skyblond.nsp.service.ActivityKind
import info.skyblond.nsp.service.ConnectionState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: MainViewModel.UiState,
    batteryExempt: Boolean,
    onOpenSettings: () -> Unit,
    onOpenPair: () -> Unit,
    onConnect: (PairedCamera) -> Unit,
    onDisconnect: () -> Unit,
    onSyncNow: () -> Unit,
    onOpenDetails: (PairedCamera) -> Unit,
    onAllowBackground: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.home_title)) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.home_settings))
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
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val cameras = uiState.savedCameras
                if (cameras.isEmpty()) {
                    EmptyCameraCard(onPair = onOpenPair)
                } else {
                    val camera = cameras.firstOrNull { it.name == uiState.activeCameraName }
                        ?: uiState.defaultCameraName?.let { name -> cameras.firstOrNull { it.name == name } }
                        ?: cameras.first()
                    CameraHeroCard(
                        camera = camera,
                        uiState = uiState,
                        onConnect = { onConnect(camera) },
                        onDisconnect = onDisconnect,
                        onSyncNow = onSyncNow,
                        onOpenDetails = { onOpenDetails(camera) }
                    )
                    LocationCard(uiState = uiState)
                    ActivityCard(events = uiState.activityEvents)
                }
                if (!batteryExempt) {
                    BackgroundBanner(onAllowBackground = onAllowBackground)
                }
                HowItWorksCard()
            }
        }
    }
}

@Composable
private fun EmptyCameraCard(onPair: () -> Unit) {
    SectionCard(modifier = Modifier.padding(top = 24.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconBadge(icon = Icons.Filled.LocationOn, size = 72.dp)
            Text(
                text = stringResource(R.string.home_no_camera_title),
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = stringResource(R.string.home_no_camera_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onPair,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text = stringResource(R.string.home_pair_camera),
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun CameraHeroCard(
    camera: PairedCamera,
    uiState: MainViewModel.UiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onSyncNow: () -> Unit,
    onOpenDetails: () -> Unit
) {
    val state = uiState.connectionState
    val connected = state.isConnected
    val inProgress = state.isInProgress
    val error = state as? ConnectionState.Error

    SectionCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when {
                inProgress -> AppLoadingIndicator(size = 48.dp)
                connected -> IconBadge(
                    icon = Icons.Filled.CheckCircle,
                    size = 48.dp,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
                error != null -> IconBadge(
                    icon = Icons.Filled.Warning,
                    size = 48.dp,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                )
                else -> IconBadge(icon = Icons.Filled.LocationOn, size = 48.dp)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = camera.name, style = MaterialTheme.typography.titleLarge)
                Text(
                    text = cameraStatusText(state, uiState.autoConnect),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        when {
            error != null -> {
                Text(
                    text = stringResource(R.string.home_error_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp)
                )
                if (error.reason.isNotBlank()) {
                    Text(
                        text = error.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            (state is ConnectionState.Idle || state is ConnectionState.Waiting ||
                state is ConnectionState.Standby) && uiState.autoConnect -> {
                Text(
                    text = stringResource(
                        if (state is ConnectionState.Standby) R.string.home_camera_standby_hint
                        else R.string.home_camera_waiting_hint
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
            state is ConnectionState.Bonding -> {
                Text(
                    text = stringResource(R.string.pair_progress_bonding_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
        }

        // Camera facts: battery (live, when the camera exposes it) and serial (known after pairing).
        val chips = buildList {
            uiState.cameraInfo.batteryPercent?.let { pct ->
                add(stringResource(R.string.home_battery, pct))
            }
            camera.serial?.let { add(stringResource(R.string.home_serial, it)) }
        }
        if (chips.isNotEmpty()) {
            Row(
                modifier = Modifier.padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                chips.forEach { StatusPill(text = it) }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when {
                connected -> {
                    Button(onClick = onSyncNow, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(R.string.home_sync_now),
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                    OutlinedButton(onClick = onDisconnect) {
                        Text(stringResource(R.string.home_disconnect))
                    }
                }
                inProgress -> {
                    OutlinedButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.home_disconnect))
                    }
                }
                else -> {
                    FilledTonalButton(onClick = onConnect, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(
                                if (state is ConnectionState.Standby) R.string.home_wake_camera
                                else R.string.home_connect
                            ),
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                    OutlinedButton(onClick = onOpenDetails) {
                        Text(stringResource(R.string.home_camera_details))
                    }
                }
            }
        }
        if (connected || inProgress || error != null) {
            TextButton(
                onClick = onOpenDetails,
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Text(stringResource(R.string.home_camera_details))
            }
        }
    }
}

@Composable
private fun LocationCard(uiState: MainViewModel.UiState) {
    val gps = uiState.gpsState
    val connected = uiState.connectionState.isConnected
    val title = when {
        !connected -> stringResource(R.string.home_location_when_connected)
        gps.hasFix -> stringResource(R.string.home_location_sharing)
        else -> stringResource(R.string.home_location_locating)
    }
    val lastSent = gps.lastSentTime?.let { formatTime(it) }
    SectionCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            IconBadge(
                icon = Icons.Filled.LocationOn,
                size = 48.dp,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = lastSent?.let { stringResource(R.string.home_location_last_sent, it) }
                        ?: stringResource(R.string.home_location_never_sent),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Lightweight log of key moments (connected, clock set, location shared, ...). */
@Composable
private fun ActivityCard(events: List<ActivityEvent>) {
    val shown = events.take(3)
    if (shown.isEmpty()) return
    SectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Text(
            text = stringResource(R.string.home_activity_title),
            style = MaterialTheme.typography.titleSmall
        )
        Column(
            modifier = Modifier.padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            shown.forEach { event ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = event.kind.icon(),
                        contentDescription = null,
                        tint = when (event.kind) {
                            ActivityKind.Connected -> MaterialTheme.colorScheme.primary
                            ActivityKind.Error -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = event.text,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatTime(event.time),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun ActivityKind.icon(): ImageVector = when (this) {
    ActivityKind.Connected -> Icons.Filled.CheckCircle
    ActivityKind.Disconnected -> Icons.Filled.Info
    ActivityKind.Location -> Icons.Filled.LocationOn
    ActivityKind.Clock -> Icons.Filled.Info
    ActivityKind.Paired -> Icons.Filled.Star
    ActivityKind.Error -> Icons.Filled.Warning
    ActivityKind.Info -> Icons.Filled.Info
}

@Composable
private fun BackgroundBanner(onAllowBackground: () -> Unit) {
    SectionCard(containerColor = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            IconBadge(
                icon = Icons.Filled.Warning,
                size = 48.dp,
                containerColor = MaterialTheme.colorScheme.tertiary,
                contentColor = MaterialTheme.colorScheme.onTertiary
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.banner_background_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = stringResource(R.string.banner_background_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
        Button(
            onClick = onAllowBackground,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
        ) {
            Text(stringResource(R.string.banner_background_action))
        }
    }
}

@Composable
private fun HowItWorksCard() {
    SectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                Icons.Filled.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.home_how_it_works),
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = stringResource(R.string.home_how_it_works_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Friendly, non-technical status line for the connected camera. */
@Composable
fun cameraStatusText(state: ConnectionState, autoConnect: Boolean): String = when (state) {
    is ConnectionState.Idle, is ConnectionState.Waiting -> if (autoConnect) {
        stringResource(R.string.home_camera_waiting)
    } else {
        stringResource(R.string.home_camera_off)
    }
    is ConnectionState.Standby -> stringResource(R.string.home_camera_standby)
    is ConnectionState.Scanning -> stringResource(R.string.status_scanning)
    is ConnectionState.Connecting -> stringResource(R.string.home_camera_connecting)
    is ConnectionState.Reconnecting -> stringResource(R.string.home_camera_reconnecting)
    is ConnectionState.Discovering -> stringResource(R.string.status_discovering)
    is ConnectionState.Pairing -> stringResource(R.string.status_pairing)
    is ConnectionState.Bonding -> stringResource(R.string.status_bonding_confirm)
    is ConnectionState.Ready -> stringResource(R.string.home_camera_connected)
    is ConnectionState.Busy -> stringResource(R.string.home_location_sharing)
    is ConnectionState.Error -> stringResource(R.string.home_error_title)
}

fun formatTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("HH:mm"))
