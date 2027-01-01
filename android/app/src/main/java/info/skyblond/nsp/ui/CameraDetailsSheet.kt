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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import info.skyblond.nsp.R
import info.skyblond.nsp.data.PairedCamera

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraDetailsSheet(
    camera: PairedCamera,
    uiState: MainViewModel.UiState,
    onDismiss: () -> Unit,
    onResetPairing: () -> Unit
) {
    // Hidden + Expanded only: matches the old skipPartiallyExpanded behaviour.
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var confirmReset by remember { mutableStateOf(false) }
    val isActive = uiState.activeCameraName == camera.name
    val connected = isActive && uiState.connectionState.isConnected
    val unknown = stringResource(R.string.details_unknown)
    val info = uiState.cameraInfo

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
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
                        text = camera.name,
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

            // Location status while connected, so details also answers "is it working?".
            if (connected) {
                LocationFacts(uiState = uiState)
            }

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
private fun LocationFacts(uiState: MainViewModel.UiState) {
    val gps = uiState.gpsState
    val coordinates = gps.latitude?.let { lat ->
        gps.longitude?.let { lon -> "%.5f, %.5f".format(lat, lon) }
    }
    val precision = gps.accuracyMeters?.let { stringResource(R.string.details_accuracy, it) }
    DetailsCard(title = stringResource(R.string.details_section_location)) {
        DetailRow(
            label = stringResource(R.string.details_coordinates),
            value = coordinates ?: stringResource(R.string.details_unknown),
            monospace = true
        )
        precision?.let { DetailRow(label = stringResource(R.string.details_accuracy_label), value = it) }
        DetailRow(
            label = stringResource(R.string.details_last_shared),
            value = gps.lastSentTime?.let { formatTime(it) } ?: stringResource(R.string.home_tile_never)
        )
        DetailRow(
            label = stringResource(R.string.details_sent_count),
            value = gps.sentCount.toString()
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String, monospace: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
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
