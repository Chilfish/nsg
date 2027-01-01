package info.skyblond.nsp.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import info.skyblond.nsp.R
import info.skyblond.nsp.data.PairedCamera
import info.skyblond.nsp.service.ActivityEvent
import info.skyblond.nsp.service.ActivityKind
import info.skyblond.nsp.service.ConnectionState
import info.skyblond.nsp.service.LocationQuality
import info.skyblond.nsp.service.LocationStatus
import info.skyblond.nsp.service.LocationTransferState
import info.skyblond.nsp.ui.theme.Motion
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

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
    onOpenMap: () -> Unit,
    onAllowBackground: () -> Unit
) {
    Scaffold { padding ->
        ScreenColumn(
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            HomeHeader(onOpenSettings = onOpenSettings)
            val cameras = uiState.savedCameras
            AnimatedContent(
                targetState = cameras.isEmpty(),
                transitionSpec = {
                    (fadeIn(tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)) +
                        scaleIn(
                            tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate),
                            initialScale = 0.96f
                        )) togetherWith
                        fadeOut(tween(Motion.DurationShort, easing = Motion.EmphasizedAccelerate))
                },
                label = "homeContent"
            ) { empty ->
                if (empty) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        EmptyCameraState(onPair = onOpenPair)
                        if (uiState.showMapPreview) {
                            MapPreviewCard(
                                gpsState = uiState.gpsState,
                                source = uiState.mapSource,
                                onExpand = onOpenMap
                            )
                        }
                    }
                } else {
                    val camera = cameras.firstOrNull { it.name == uiState.activeCameraName }
                        ?: uiState.defaultCameraName?.let { name -> cameras.firstOrNull { it.name == name } }
                        ?: cameras.first()
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        CameraHero(
                            camera = camera,
                            uiState = uiState,
                            onConnect = { onConnect(camera) },
                            onDisconnect = onDisconnect,
                            onSyncNow = onSyncNow,
                            onOpenDetails = { onOpenDetails(camera) }
                        )
                        if (uiState.showMapPreview) {
                            MapPreviewCard(
                                gpsState = uiState.gpsState,
                                source = uiState.mapSource,
                                onExpand = onOpenMap
                            )
                        }
                        InfoTiles(camera = camera, uiState = uiState)
                        if (uiState.activityEvents.isNotEmpty()) {
                            ActivitySection(events = uiState.activityEvents)
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = !batteryExempt,
                enter = expandVertically(tween(Motion.DurationMedium)) + fadeIn(tween(Motion.DurationMedium)),
                exit = shrinkVertically(tween(Motion.DurationShort)) + fadeOut(tween(Motion.DurationShort))
            ) {
                BackgroundBanner(onAllowBackground = onAllowBackground)
            }
        }
    }
}

@Composable
private fun HomeHeader(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.weight(1f)
        )
        FilledTonalIconButton(onClick = onOpenSettings) {
            Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.home_settings))
        }
    }
}

@Composable
private fun EmptyCameraState(onPair: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconBadge(icon = Icons.Filled.LocationOn, size = 88.dp)
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.home_no_camera_title),
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.home_no_camera_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onPair,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                text = stringResource(R.string.home_pair_camera),
                modifier = Modifier.padding(start = 8.dp)
            )
        }
        Spacer(Modifier.height(28.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(modifier = Modifier.padding(8.dp)) {
                FeatureRow(
                    title = stringResource(R.string.home_empty_auto_title),
                    body = stringResource(R.string.home_empty_auto_body)
                ) { CameraGlyph(modifier = Modifier.size(18.dp)) }
                FeatureRow(
                    title = stringResource(R.string.home_empty_location_title),
                    body = stringResource(R.string.home_empty_location_body)
                ) { Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp)) }
                FeatureRow(
                    title = stringResource(R.string.home_empty_clock_title),
                    body = stringResource(R.string.home_empty_clock_body)
                ) { ClockGlyph(modifier = Modifier.size(18.dp)) }
            }
        }
    }
}

@Composable
private fun FeatureRow(
    title: String,
    body: String,
    glyph: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlyphBadge(
            size = 36.dp,
            shape = RoundedCornerShape(14.dp),
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        ) { glyph() }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CameraHero(
    camera: PairedCamera,
    uiState: MainViewModel.UiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onSyncNow: () -> Unit,
    onOpenDetails: () -> Unit
) {
    val state = uiState.connectionState
    val connected = state.isConnected
    val error = state as? ConnectionState.Error

    val targetContainer = when {
        connected -> MaterialTheme.colorScheme.primaryContainer
        state is ConnectionState.Standby -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val targetContent = when {
        connected -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val containerColor by animateColorAsState(
        targetValue = targetContainer,
        animationSpec = tween(Motion.DurationMedium),
        label = "heroContainer"
    )
    val contentColor by animateColorAsState(
        targetValue = targetContent,
        animationSpec = tween(Motion.DurationMedium),
        label = "heroContent"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)),
        shape = RoundedCornerShape(26.dp),
        color = containerColor,
        contentColor = contentColor
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HeroStatusPill(
                        state = state,
                        autoConnect = uiState.autoConnect,
                        containerColor = when {
                            error != null -> MaterialTheme.colorScheme.errorContainer
                            connected -> contentColor.copy(alpha = 0.12f)
                            else -> MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        contentColor = if (error != null) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            contentColor
                        }
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = onOpenDetails,
                        colors = ButtonDefaults.textButtonColors(contentColor = contentColor)
                    ) {
                        Text(stringResource(R.string.home_camera_details))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = camera.name,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                HeroDetail(state = state, uiState = uiState, contentColor = contentColor)
                Spacer(Modifier.height(20.dp))
                HeroActions(
                    state = state,
                    onConnect = onConnect,
                    onDisconnect = onDisconnect,
                    onSyncNow = onSyncNow
                )
        }
    }
}

@Composable
private fun HeroStatusPill(
    state: ConnectionState,
    autoConnect: Boolean,
    containerColor: Color,
    contentColor: Color
) {
    val label = cameraStatusText(state, autoConnect)
    Surface(
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedContent(
                targetState = state.isInProgress,
                transitionSpec = {
                    fadeIn(tween(Motion.DurationShort)) togetherWith fadeOut(tween(Motion.DurationShort))
                },
                label = "heroStatusIndicator"
            ) { inProgress ->
                if (inProgress) {
                    AppLoadingIndicator(size = 14.dp, color = contentColor)
                } else {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(contentColor, CircleShape)
                    )
                }
            }
            AnimatedContent(
                targetState = label,
                transitionSpec = {
                    fadeIn(tween(Motion.DurationShort)) togetherWith fadeOut(tween(Motion.DurationShort))
                },
                label = "heroStatusLabel"
            ) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor
                )
            }
        }
    }
}

@Composable
private fun HeroDetail(
    state: ConnectionState,
    uiState: MainViewModel.UiState,
    contentColor: Color
) {
    val muted = contentColor.copy(alpha = 0.78f)
    when {
        state is ConnectionState.Error -> {
            Column(
                modifier = Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (state.reason.isNotBlank()) {
                    Text(
                        text = state.reason,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (state.suggestBluetoothSettings) {
                    val context = LocalContext.current
                    FilledTonalButton(
                        onClick = {
                            try {
                                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                            } catch (_: Exception) {
                            }
                        },
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Text(stringResource(R.string.bt_open_settings))
                    }
                }
                Text(
                    text = stringResource(R.string.home_error_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        state.isConnected -> {
            val gps = uiState.gpsState
            val context = LocalContext.current
            val locationTitle = locationStatusTitle(gps.status)
            val statusDetail = locationStatusDetail(gps.status, gps.manualSendRejection)
            val settingsTarget = locationStatusSettingsTarget(gps.status)
            Row(
                modifier = Modifier.padding(top = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.LocationOn,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AnimatedContent(
                        targetState = locationTitle,
                        transitionSpec = {
                            fadeIn(tween(Motion.DurationShort)) togetherWith fadeOut(tween(Motion.DurationShort))
                        },
                        label = "heroLocation"
                    ) { text ->
                        Text(
                            text = text,
                            style = MaterialTheme.typography.titleSmall,
                            color = contentColor
                        )
                    }
                    statusDetail?.let { detail ->
                        Text(
                            text = detail.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (detail.isError) MaterialTheme.colorScheme.error else muted
                        )
                    }
                    if (settingsTarget != null) {
                        TextButton(
                            onClick = {
                                when (settingsTarget) {
                                    LocationSettingsTarget.AppSettings -> openAppSettings(context)
                                    LocationSettingsTarget.LocationServices -> openLocationSettings(context)
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                            colors = ButtonDefaults.textButtonColors(contentColor = contentColor)
                        ) {
                            Text(stringResource(R.string.permission_open_settings))
                        }
                    }
                    when (val transfer = gps.transferState) {
                        is LocationTransferState.Sending -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AppLoadingIndicator(size = 12.dp, color = muted)
                            Text(
                                text = stringResource(R.string.home_location_sending),
                                style = MaterialTheme.typography.bodySmall,
                                color = muted
                            )
                        }
                        is LocationTransferState.Failed -> Text(
                            text = stringResource(R.string.gps_not_sent, transfer.reason),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        LocationTransferState.Sent -> Text(
                            text = stringResource(R.string.home_location_sent),
                            style = MaterialTheme.typography.bodySmall,
                            color = muted
                        )
                        LocationTransferState.Idle -> Unit
                    }
                }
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
                color = muted,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
        state is ConnectionState.Bonding -> {
            Text(
                text = stringResource(R.string.pair_progress_bonding_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = muted,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}

private data class LocationStatusDetail(val message: String, val isError: Boolean)

private enum class LocationSettingsTarget { AppSettings, LocationServices }

@Composable
private fun locationStatusTitle(status: LocationStatus): String = when (status) {
    LocationStatus.Off -> stringResource(R.string.home_location_off)
    LocationStatus.Waiting -> stringResource(R.string.home_location_locating)
    LocationStatus.ServicesDisabled -> stringResource(R.string.home_location_services_disabled)
    LocationStatus.AuthorizationDenied -> stringResource(R.string.home_location_access_denied)
    LocationStatus.RequestingAuthorization -> stringResource(R.string.home_location_access_needed)
    LocationStatus.AccuracyLimited -> stringResource(R.string.home_location_approximate)
    LocationStatus.Ready -> stringResource(R.string.home_location_sharing)
    is LocationStatus.Rejected -> stringResource(R.string.home_location_waiting_fix)
    is LocationStatus.Failed -> stringResource(R.string.home_location_unavailable)
}

@Composable
private fun locationStatusDetail(
    status: LocationStatus,
    manualRejection: LocationQuality.Rejection?
): LocationStatusDetail? {
    val manualMessage = when (status) {
        LocationStatus.Off, LocationStatus.Waiting, LocationStatus.Ready ->
            manualRejection?.let { manualSendRejectionText(it) }
        else -> null
    }
    if (manualMessage != null) return LocationStatusDetail(manualMessage, isError = true)
    return when (status) {
        LocationStatus.Off, LocationStatus.Ready -> null
        LocationStatus.Waiting -> LocationStatusDetail(
            message = stringResource(R.string.location_hint_waiting),
            isError = false
        )
        LocationStatus.ServicesDisabled -> LocationStatusDetail(
            message = stringResource(R.string.location_hint_services_disabled),
            isError = true
        )
        LocationStatus.AuthorizationDenied -> LocationStatusDetail(
            message = stringResource(R.string.location_hint_authorization_denied),
            isError = true
        )
        LocationStatus.RequestingAuthorization -> LocationStatusDetail(
            message = stringResource(R.string.location_hint_requesting_authorization),
            isError = false
        )
        LocationStatus.AccuracyLimited -> LocationStatusDetail(
            message = stringResource(R.string.location_hint_accuracy_limited),
            isError = true
        )
        is LocationStatus.Rejected -> LocationStatusDetail(
            message = locationRejectionMessage(status.reason),
            isError = true
        )
        is LocationStatus.Failed -> LocationStatusDetail(
            message = stringResource(R.string.location_status_failed, status.message),
            isError = true
        )
    }
}

private fun locationStatusSettingsTarget(status: LocationStatus): LocationSettingsTarget? = when (status) {
    LocationStatus.ServicesDisabled -> LocationSettingsTarget.LocationServices
    LocationStatus.AuthorizationDenied, LocationStatus.AccuracyLimited -> LocationSettingsTarget.AppSettings
    else -> null
}

@Composable
private fun locationRejectionMessage(rejection: LocationQuality.Rejection): String = when (rejection) {
    LocationQuality.Rejection.NoFix -> stringResource(R.string.location_rejection_no_fix)
    LocationQuality.Rejection.InvalidCoordinates -> stringResource(R.string.location_rejection_invalid)
    LocationQuality.Rejection.Stale -> stringResource(R.string.location_rejection_stale)
    is LocationQuality.Rejection.AccuracyTooLow ->
        stringResource(R.string.location_rejection_accuracy, rejection.maximumMeters)
    LocationQuality.Rejection.Altitude -> stringResource(R.string.location_rejection_altitude)
}

@Composable
private fun manualSendRejectionText(rejection: LocationQuality.Rejection): String = when (rejection) {
    LocationQuality.Rejection.NoFix, LocationQuality.Rejection.InvalidCoordinates ->
        stringResource(R.string.gps_send_refused_no_fix)
    LocationQuality.Rejection.Stale ->
        stringResource(R.string.gps_send_refused_stale)
    is LocationQuality.Rejection.AccuracyTooLow ->
        stringResource(R.string.gps_send_refused_accuracy, rejection.maximumMeters)
    LocationQuality.Rejection.Altitude ->
        stringResource(R.string.gps_send_refused_altitude)
}

@Composable
private fun HeroActions(
    state: ConnectionState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onSyncNow: () -> Unit
) {
    when {
        state.isConnected -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(
                    onClick = onSyncNow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = stringResource(R.string.home_sync_now),
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                TextButton(
                    onClick = onDisconnect,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)
                ) {
                    Text(stringResource(R.string.home_disconnect))
                }
            }
        }
        state.isInProgress -> {
            FilledTonalButton(
                onClick = onDisconnect,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(stringResource(R.string.home_disconnect))
            }
        }
        else -> {
            Button(
                onClick = onConnect,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    text = stringResource(
                        if (state is ConnectionState.Standby) R.string.home_wake_camera
                        else R.string.home_connect
                    ),
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}

private enum class TileGlyph { Battery, Clock, Updates, AutoConnect }

private data class InfoTileData(
    val glyph: TileGlyph,
    val label: String,
    val value: String,
    val support: String? = null,
    val batteryLevel: Float? = null,
    val accent: Boolean = false,
    val warning: Boolean = false
)

@Composable
private fun InfoTiles(camera: PairedCamera, uiState: MainViewModel.UiState) {
    val connected = uiState.connectionState.isConnected
    val tiles = buildList {
        if (connected) {
            uiState.cameraInfo.batteryPercent?.let { percent ->
                add(
                    InfoTileData(
                        glyph = TileGlyph.Battery,
                        label = stringResource(R.string.home_tile_battery),
                        value = stringResource(R.string.home_battery_value, percent),
                        batteryLevel = percent / 100f,
                        warning = percent < 20
                    )
                )
            }
            add(
                InfoTileData(
                    glyph = TileGlyph.Clock,
                    label = stringResource(R.string.home_tile_clock),
                    value = stringResource(
                        if (uiState.syncClock) R.string.home_state_synced else R.string.home_state_off
                    ),
                    accent = uiState.syncClock
                )
            )
            add(
                InfoTileData(
                    glyph = TileGlyph.Updates,
                    label = stringResource(R.string.home_tile_updates),
                    value = stringResource(uiState.locationRefreshMode.labelRes())
                )
            )
        } else {
            add(
                InfoTileData(
                    glyph = TileGlyph.AutoConnect,
                    label = stringResource(R.string.home_tile_autoconnect),
                    value = stringResource(
                        if (uiState.autoConnect) R.string.home_state_on else R.string.home_state_off
                    ),
                    accent = uiState.autoConnect
                )
            )
            add(
                InfoTileData(
                    glyph = TileGlyph.Clock,
                    label = stringResource(R.string.settings_sync_clock_title),
                    value = stringResource(
                        if (uiState.syncClock) R.string.home_state_on else R.string.home_state_off
                    ),
                    accent = uiState.syncClock
                )
            )
            add(
                InfoTileData(
                    glyph = TileGlyph.Updates,
                    label = stringResource(R.string.home_tile_updates),
                    value = stringResource(uiState.locationRefreshMode.labelRes())
                )
            )
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(2).forEach { rowTiles ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val span = rowTiles.size.coerceAtLeast(1)
                rowTiles.forEach { tile ->
                    InfoTile(
                        tile = tile,
                        modifier = Modifier
                            .weight(span.toFloat())
                            .fillMaxHeight()
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoTile(tile: InfoTileData, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val tint = when {
                    tile.warning -> MaterialTheme.colorScheme.error
                    tile.accent -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                TileGlyphView(glyph = tile.glyph, tint = tint, level = tile.batteryLevel)
                Text(
                    text = tile.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = tile.value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (tile.support != null) {
                Text(
                    text = tile.support,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TileGlyphView(glyph: TileGlyph, tint: Color, level: Float?) {
    when (glyph) {
        TileGlyph.Battery -> BatteryGlyph(
            level = level,
            modifier = Modifier.size(width = 20.dp, height = 14.dp),
            tint = tint
        )
        TileGlyph.Clock -> ClockGlyph(modifier = Modifier.size(18.dp), tint = tint)
        TileGlyph.Updates -> Icon(
            Icons.Filled.Refresh,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        TileGlyph.AutoConnect -> Icon(
            Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ActivitySection(events: List<ActivityEvent>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.home_activity_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(modifier = Modifier.padding(8.dp)) {
                events.take(5).forEach { event -> ActivityRow(event = event) }
            }
        }
    }
}

@Composable
private fun ActivityRow(event: ActivityEvent) {
    val colorScheme = MaterialTheme.colorScheme
    val tint = when (event.kind) {
        ActivityKind.Connected, ActivityKind.Paired,
        ActivityKind.Location, ActivityKind.Clock -> colorScheme.primary
        ActivityKind.Error -> colorScheme.error
        ActivityKind.Disconnected, ActivityKind.Info -> colorScheme.onSurfaceVariant
    }
    val badgeContainer = when (event.kind) {
        ActivityKind.Connected, ActivityKind.Paired,
        ActivityKind.Location, ActivityKind.Clock -> colorScheme.primaryContainer
        ActivityKind.Error -> colorScheme.errorContainer
        ActivityKind.Disconnected, ActivityKind.Info -> colorScheme.surfaceContainerHighest
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlyphBadge(
            size = 32.dp,
            shape = RoundedCornerShape(12.dp),
            containerColor = badgeContainer,
            contentColor = tint
        ) {
            when (event.kind) {
                ActivityKind.Connected, ActivityKind.Paired -> Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                ActivityKind.Location -> Icon(
                    Icons.Filled.LocationOn,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                ActivityKind.Clock -> ClockGlyph(modifier = Modifier.size(16.dp))
                ActivityKind.Error -> Icon(
                    Icons.Filled.Warning,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                ActivityKind.Disconnected, ActivityKind.Info -> Icon(
                    Icons.Filled.Info,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Text(
            text = event.text,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = formatTime(event.time),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun BackgroundBanner(onAllowBackground: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlyphBadge(
                    size = 36.dp,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.12f),
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                ) {
                    Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.banner_background_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        text = stringResource(R.string.banner_background_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
            Button(
                onClick = onAllowBackground,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(stringResource(R.string.banner_background_action))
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
    is ConnectionState.Busy -> stringResource(R.string.status_busy)
    is ConnectionState.Error -> stringResource(R.string.home_error_title)
}

fun formatTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("HH:mm"))
