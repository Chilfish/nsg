package info.skyblond.nsp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmReset by remember { mutableStateOf(false) }
    val isActive = uiState.activeCameraName == camera.name

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = stringResource(R.string.details_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            Text(
                text = camera.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            val unknown = stringResource(R.string.details_unknown)
            DetailRow(
                label = stringResource(R.string.details_model),
                value = (if (isActive) uiState.cameraInfo.model else null) ?: unknown
            )
            DetailRow(
                label = stringResource(R.string.details_serial),
                value = camera.serial ?: (if (isActive) uiState.cameraInfo.serial else null) ?: unknown
            )
            DetailRow(
                label = stringResource(R.string.details_battery),
                value = (if (isActive) uiState.cameraInfo.batteryPercent else null)
                    ?.let { "$it%" } ?: unknown
            )
            DetailRow(
                label = stringResource(R.string.details_controller_id),
                value = "0x%08X".format(camera.device)
            )
            DetailRow(
                label = stringResource(R.string.details_controller_name),
                value = camera.controllerName.ifBlank { unknown }
            )
            DetailRow(
                label = stringResource(R.string.details_bluetooth_address),
                value = camera.address.ifBlank { unknown }
            )
            TextButton(
                onClick = { confirmReset = true },
                modifier = Modifier.padding(top = 12.dp)
            ) {
                Text(
                    text = stringResource(R.string.cameras_reset_pairing),
                    color = MaterialTheme.colorScheme.error
                )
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
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.4f)
        )
    }
}
