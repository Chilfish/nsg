package info.skyblond.nsp.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import info.skyblond.nsp.R
import info.skyblond.nsp.data.PairedCamera

@Composable
internal fun CameraAliasDialog(
    camera: PairedCamera,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember(camera.name) { mutableStateOf(camera.alias.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.camera_alias_title)) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it.take(PairedCamera.MAX_ALIAS_LENGTH) },
                label = { Text(stringResource(R.string.camera_alias_label)) },
                placeholder = { Text(camera.name) },
                supportingText = { Text(stringResource(R.string.camera_alias_support, camera.name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
