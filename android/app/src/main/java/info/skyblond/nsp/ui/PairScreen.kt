package info.skyblond.nsp.ui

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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import info.skyblond.nsp.R
import info.skyblond.nsp.data.DiscoveredCamera
import info.skyblond.nsp.service.ConnectionState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairScreen(
    uiState: MainViewModel.UiState,
    onSelect: (DiscoveredCamera) -> Unit,
    onSearchAgain: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit
) {
    var selected by rememberSaveable { mutableStateOf(false) }
    var sawScanning by rememberSaveable { mutableStateOf(false) }
    val state = uiState.connectionState
    val currentOnCancel by rememberUpdatedState(onCancel)

    LaunchedEffect(state) {
        if (state is ConnectionState.Scanning) sawScanning = true
    }
    DisposableEffect(Unit) {
        onDispose { currentOnCancel() }
    }

    val connected = state.isConnected
    val success = selected && connected
    val error = if (selected) state as? ConnectionState.Error else null

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pair_title)) },
                navigationIcon = {
                    IconButton(onClick = {
                        if (success) onDone() else onCancel()
                    }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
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
                when {
                    success -> PairSuccess(uiState = uiState, onDone = onDone)
                    error != null -> PairError(
                        reason = error.reason,
                        onRetry = {
                            selected = false
                            onSearchAgain()
                        }
                    )
                    selected -> PairProgress(state = state)
                    else -> PairSearch(
                        uiState = uiState,
                        sawScanning = sawScanning,
                        onSelect = { camera ->
                            selected = true
                            onSelect(camera)
                        },
                        onSearchAgain = onSearchAgain
                    )
                }
            }
        }
    }
}

@Composable
private fun PairSearch(
    uiState: MainViewModel.UiState,
    sawScanning: Boolean,
    onSelect: (DiscoveredCamera) -> Unit,
    onSearchAgain: () -> Unit
) {
    val state = uiState.connectionState
    val cameras = uiState.discoveredCameras
    val savedNames = uiState.savedCameras.map { it.name }.toSet()

    SectionCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
        Text(
            text = stringResource(R.string.pair_instructions_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )
        Text(
            text = stringResource(R.string.pair_instructions_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(top = 4.dp)
        )
    }

    if (cameras.isNotEmpty()) {
        SectionCard {
            Text(
                text = stringResource(R.string.pair_found_title),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = stringResource(R.string.pair_found_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column(
                modifier = Modifier.padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                cameras.forEach { camera ->
                    CameraRow(
                        camera = camera,
                        alreadySetUp = camera.name in savedNames,
                        onClick = { onSelect(camera) }
                    )
                }
            }
        }
    } else if (state is ConnectionState.Scanning || !sawScanning) {
        SectionCard {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppLoadingIndicator(size = 48.dp)
                CenteredMessage(
                    title = stringResource(R.string.pair_searching),
                    body = stringResource(R.string.pair_searching_hint)
                )
            }
        }
    } else {
        SectionCard {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CenteredMessage(
                    title = stringResource(R.string.pair_not_found),
                    body = stringResource(R.string.pair_not_found_hint)
                )
                FilledTonalButton(onClick = onSearchAgain) {
                    Text(stringResource(R.string.pair_search_again))
                }
            }
        }
    }
}

@Composable
private fun CameraRow(
    camera: DiscoveredCamera,
    alreadySetUp: Boolean,
    onClick: () -> Unit
) {
    SectionCard(
        modifier = Modifier.clickable(onClick = onClick),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = camera.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = camera.address,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (alreadySetUp) {
                StatusPill(text = stringResource(R.string.pair_already_paired_hint))
            }
        }
    }
}

@Composable
private fun PairProgress(state: ConnectionState) {
    val (title, body) = when (state) {
        is ConnectionState.Bonding -> stringResource(R.string.pair_progress_bonding) to
            stringResource(R.string.pair_progress_bonding_hint)
        is ConnectionState.Pairing -> stringResource(R.string.pair_progress_pairing) to null
        is ConnectionState.Discovering -> stringResource(R.string.status_discovering) to null
        else -> stringResource(R.string.pair_progress_title) to stringResource(R.string.status_connecting)
    }
    SectionCard(modifier = Modifier.padding(top = 24.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            AppLoadingIndicator(size = 56.dp)
            CenteredMessage(title = title, body = body)
        }
    }
}

@Composable
private fun PairSuccess(uiState: MainViewModel.UiState, onDone: () -> Unit) {
    val name = uiState.activeCameraName
        ?: uiState.savedCameras.firstOrNull()?.name
        ?: stringResource(R.string.home_title)
    SectionCard(modifier = Modifier.padding(top = 24.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            IconBadge(
                icon = Icons.Filled.CheckCircle,
                size = 72.dp,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
            CenteredMessage(
                title = stringResource(R.string.pair_success_title),
                body = stringResource(R.string.pair_success_body, name)
            )
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.pair_success_done))
            }
        }
    }
}

@Composable
private fun PairError(reason: String, onRetry: () -> Unit) {
    SectionCard(modifier = Modifier.padding(top = 24.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconBadge(
                icon = Icons.Filled.Warning,
                size = 72.dp,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
            CenteredMessage(
                title = stringResource(R.string.pair_error_title),
                body = stringResource(R.string.pair_error_body)
            )
            if (reason.isNotBlank()) {
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.pair_search_again))
            }
        }
    }
}
