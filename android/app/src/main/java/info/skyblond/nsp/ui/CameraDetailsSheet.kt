package info.skyblond.nsp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import info.skyblond.nsp.R
import info.skyblond.nsp.data.PairedCamera
import info.skyblond.nsp.service.LocationQuality
import info.skyblond.nsp.service.LocationStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraDetailsSheet(
    camera: PairedCamera,
    uiState: MainViewModel.UiState,
    onDismiss: () -> Unit,
    onResetPairing: () -> Unit,
    onSendLocation: () -> Unit,
    onAliasChange: (String) -> Unit = {}
) {
    // Hidden + Expanded only: matches the old skipPartiallyExpanded behaviour.
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var confirmReset by remember { mutableStateOf(false) }
    var editAlias by remember { mutableStateOf(false) }
    val isActive = uiState.activeCameraName == camera.name
    val connected = isActive && uiState.connectionState.isConnected
    val unknown = stringResource(R.string.details_unknown)
    val info = uiState.cameraInfo

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Identity: camera glyph, name, and live status pills.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlyphBadge(
                    size = 48.dp,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    CameraGlyph(modifier = Modifier.size(24.dp))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = camera.displayName,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 2
                    )
                    if (connected || isActive) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (connected) {
                                StatusPill(
                                    text = stringResource(R.string.home_camera_connected),
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            } else if (uiState.defaultCameraName == camera.name) {
                                StatusPill(text = stringResource(R.string.cameras_default_badge))
                            }
                        }
                    }
                }
                IconButton(onClick = { editAlias = true }) {
                    Icon(
                        Icons.Filled.Edit,
                        contentDescription = stringResource(R.string.cd_edit_alias)
                    )
                }
            }

            // Live facts the camera reports over GATT.
            DetailsCard(title = stringResource(R.string.details_section_device)) {
                DetailRow(
                    label = stringResource(R.string.details_model),
                    value = (if (isActive) info.model else null) ?: unknown
                )
                DetailRow(
                    label = stringResource(R.string.details_serial),
                    value = camera.serial ?: (if (isActive) info.serial else null) ?: unknown,
                    monospace = true
                )
                DetailRow(
                    label = stringResource(R.string.details_battery),
                    value = (if (isActive) info.batteryPercent else null)?.let { "$it%" } ?: unknown
                )
            }

            // Pairing identity saved on this phone.
            DetailsCard(title = stringResource(R.string.details_section_pairing)) {
                DetailRow(
                    label = stringResource(R.string.details_device_name),
                    value = camera.name
                )
                DetailRow(
                    label = stringResource(R.string.details_controller_id),
                    value = "0x%08X".format(camera.device),
                    monospace = true
                )
                DetailRow(
                    label = stringResource(R.string.details_controller_name),
                    value = camera.controllerName.ifBlank { unknown },
                    monospace = true
                )
                DetailRow(
                    label = stringResource(R.string.details_bluetooth_address),
                    value = camera.address.ifBlank { unknown },
                    monospace = true
                )
            }

            // Full location facts live here; Send now stays with its facts in every connection state.
            LocationFacts(
                uiState = uiState,
                connected = connected,
                onSendLocation = onSendLocation
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
            ) {
                TextButton(
                    onClick = { confirmReset = true },
                    modifier = Modifier.heightIn(min = 52.dp)
                ) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.cameras_reset_pairing),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }

    if (editAlias) {
        CameraAliasDialog(
            camera = camera,
            onDismiss = { editAlias = false },
            onConfirm = { alias ->
                editAlias = false
                onAliasChange(alias)
            }
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.cameras_reset_pairing_title)) },
            text = { Text(stringResource(R.string.cameras_reset_pairing_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    onResetPairing()
                    onDismiss()
                }) {
                    Text(
                        text = stringResource(R.string.cameras_reset_pairing_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun DetailsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun LocationFacts(
    uiState: MainViewModel.UiState,
    connected: Boolean,
    onSendLocation: () -> Unit
) {
    val gps = uiState.gpsState
    val unavailable = stringResource(R.string.details_unavailable)
    val accuracy = gps.accuracyMeters
        ?.takeIf { isValidAccuracy(it) }
        ?.let { stringResource(R.string.details_accuracy, it) }
        ?: unavailable
    val altitude = gps.altitudeMeters
        ?.takeIf { isValidAltitude(it) }
        ?.let { stringResource(R.string.details_altitude_value, it) }
        ?: unavailable
    val blockReason = sendLocationBlockReason(
        connected = connected,
        gpsEnabled = uiState.gpsEnabled,
        gps = gps
    )
    DetailsCard(title = stringResource(R.string.details_section_location)) {
        DetailRow(
            label = stringResource(R.string.details_latitude),
            value = latitudeText(gps.latitude),
            monospace = true
        )
        DetailRow(
            label = stringResource(R.string.details_longitude),
            value = longitudeText(gps.longitude),
            monospace = true
        )
        DetailRow(
            label = stringResource(R.string.details_accuracy_label),
            value = accuracy
        )
        DetailRow(
            label = stringResource(R.string.details_altitude_label),
            value = altitude
        )
        DetailRow(
            label = stringResource(R.string.details_last_sent),
            value = gps.lastSentTime?.let { formatTime(it) } ?: stringResource(R.string.details_never)
        )
        DetailRow(
            label = stringResource(R.string.details_sent_count),
            value = gps.sentCount.toString()
        )
        SendNowAction(blockReason = blockReason, onSendLocation = onSendLocation)
    }
}

@Composable
private fun latitudeText(latitude: Double?): String {
    val value = latitude?.takeIf { isValidLatitude(it) }
        ?: return stringResource(R.string.details_unavailable)
    return stringResource(
        if (value >= 0) R.string.details_latitude_north else R.string.details_latitude_south,
        formatCoordinateDegrees(value)
    )
}

@Composable
private fun longitudeText(longitude: Double?): String {
    val value = longitude?.takeIf { isValidLongitude(it) }
        ?: return stringResource(R.string.details_unavailable)
    return stringResource(
        if (value >= 0) R.string.details_longitude_east else R.string.details_longitude_west,
        formatCoordinateDegrees(value)
    )
}

@Composable
private fun SendNowAction(
    blockReason: SendLocationBlockReason?,
    onSendLocation: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilledTonalButton(
            onClick = onSendLocation,
            enabled = blockReason == null,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Icon(
                Icons.AutoMirrored.Filled.Send,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.details_send_now),
                modifier = Modifier.padding(start = 8.dp),
                textAlign = TextAlign.Center
            )
        }
        blockReason?.let { reason ->
            Text(
                text = sendLocationBlockReasonText(reason),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun sendLocationBlockReasonText(reason: SendLocationBlockReason): String = when (reason) {
    SendLocationBlockReason.NotConnected ->
        stringResource(R.string.send_now_unavailable_not_connected)
    SendLocationBlockReason.GpsOff ->
        stringResource(R.string.send_now_unavailable_gps_off)
    SendLocationBlockReason.Sending ->
        stringResource(R.string.send_now_unavailable_sending)
    SendLocationBlockReason.PausedAfterFailure ->
        stringResource(R.string.send_now_unavailable_failed)
    is SendLocationBlockReason.LocationNotReady -> when (val status = reason.status) {
        null, LocationStatus.Waiting -> stringResource(R.string.send_now_unavailable_no_fix)
        LocationStatus.Off -> stringResource(R.string.send_now_unavailable_location_off)
        LocationStatus.Paused -> stringResource(R.string.send_now_unavailable_paused)
        LocationStatus.ServicesDisabled ->
            stringResource(R.string.send_now_unavailable_services_disabled)
        LocationStatus.AuthorizationDenied ->
            stringResource(R.string.send_now_unavailable_access_denied)
        LocationStatus.RequestingAuthorization ->
            stringResource(R.string.send_now_unavailable_access_needed)
        LocationStatus.AccuracyLimited ->
            stringResource(R.string.send_now_unavailable_precise_needed)
        is LocationStatus.Rejected -> when (val rejection = status.reason) {
            LocationQuality.Rejection.NoFix, LocationQuality.Rejection.InvalidCoordinates ->
                stringResource(R.string.send_now_unavailable_no_fix)
            LocationQuality.Rejection.Stale ->
                stringResource(R.string.send_now_unavailable_stale)
            is LocationQuality.Rejection.AccuracyTooLow ->
                stringResource(R.string.send_now_unavailable_accuracy, rejection.maximumMeters)
            LocationQuality.Rejection.Altitude ->
                stringResource(R.string.send_now_unavailable_altitude)
        }
        is LocationStatus.Failed -> stringResource(R.string.send_now_unavailable_location_failed)
        LocationStatus.Ready -> stringResource(R.string.send_now_unavailable_no_fix)
    }
}

@Composable
private fun DetailRow(label: String, value: String, monospace: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .semantics(mergeDescendants = true) {}
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.9f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                fontWeight = FontWeight.Medium
            ),
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.1f)
        )
    }
}
