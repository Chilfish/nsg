package info.skyblond.nsp.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import info.skyblond.nsp.R
import info.skyblond.nsp.data.DiscoveredCamera
import info.skyblond.nsp.service.ConnectionState
import info.skyblond.nsp.ui.theme.Motion

private enum class PairStage { Search, Progress, Success, Error }

private enum class PairSearchStage { Searching, Found, NotFound }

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
    var lastErrorReason by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(error) {
        if (error != null) lastErrorReason = error.reason
    }

    val pairingInProgress = state is ConnectionState.Pairing ||
        state is ConnectionState.Bonding || state is ConnectionState.Discovering
    val stage = when {
        success -> PairStage.Success
        error != null -> PairStage.Error
        selected || pairingInProgress -> PairStage.Progress
        else -> PairStage.Search
    }

    Scaffold { padding ->
        ScreenColumn(
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(onClick = {
                    if (success) onDone() else onCancel()
                }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.pair_title),
                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
            AnimatedContent(
                targetState = stage,
                transitionSpec = {
                    (fadeIn(tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)) +
                        scaleIn(
                            tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate),
                            initialScale = 0.97f
                        )) togetherWith
                        fadeOut(tween(Motion.DurationShort, easing = Motion.EmphasizedAccelerate))
                },
                label = "pairStage"
            ) { target ->
                when (target) {
                    PairStage.Success -> PairSuccess(uiState = uiState, onDone = onDone)
                    PairStage.Error -> PairError(
                        reason = lastErrorReason,
                        onRetry = {
                            selected = false
                            onSearchAgain()
                        }
                    )
                    PairStage.Progress -> PairProgress(state = state)
                    PairStage.Search -> PairSearch(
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

    Column {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.pair_instructions_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(R.string.pair_instructions_body),
                style = MaterialTheme.typography.bodyLarge
            )
        }

        val searchFinished = sawScanning ||
            state.isConnected || state.isInProgress || state is ConnectionState.Error
        val searchStage = when {
            cameras.isNotEmpty() -> PairSearchStage.Found
            state is ConnectionState.Scanning -> PairSearchStage.Searching
            searchFinished -> PairSearchStage.NotFound
            else -> PairSearchStage.Searching
        }

        AnimatedContent(
            targetState = searchStage,
            transitionSpec = {
                (fadeIn(tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)) +
                    scaleIn(
                        tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate),
                        initialScale = 0.97f
                    )) togetherWith
                    fadeOut(tween(Motion.DurationShort, easing = Motion.EmphasizedAccelerate))
            },
            modifier = Modifier.padding(top = 16.dp),
            label = "pairSearchStage"
        ) { target ->
            when (target) {
                PairSearchStage.Found -> {
                    Column {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.pair_found_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = stringResource(R.string.pair_found_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        SectionCard(
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .animateContentSize(
                                    animationSpec = tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)
                                ),
                            contentPadding = PaddingValues(vertical = 4.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                cameras.forEach { camera ->
                                    CameraRow(
                                        camera = camera,
                                        alreadySetUp = camera.name in savedNames,
                                        onClick = { onSelect(camera) }
                                    )
                                }
                            }
                        }
                    }
                }
                PairSearchStage.Searching -> CenteredState {
                    AppLoadingIndicator(size = 48.dp)
                    CenteredMessage(
                        title = stringResource(R.string.pair_searching),
                        body = stringResource(R.string.pair_searching_hint)
                    )
                }
                PairSearchStage.NotFound -> CenteredState {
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
}


@Composable
private fun CameraRow(
    camera: DiscoveredCamera,
    alreadySetUp: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlyphBadge(
            size = 40.dp,
            shape = RoundedCornerShape(14.dp),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            CameraGlyph(modifier = Modifier.size(20.dp))
        }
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

@Composable
private fun PairProgress(state: ConnectionState) {
    val (title, body) = when (state) {
        is ConnectionState.Bonding -> stringResource(R.string.pair_progress_bonding) to
            stringResource(R.string.pair_progress_bonding_hint)
        is ConnectionState.Pairing -> stringResource(R.string.pair_progress_pairing) to null
        is ConnectionState.Discovering -> stringResource(R.string.status_discovering) to null
        else -> stringResource(R.string.pair_progress_title) to stringResource(R.string.status_connecting)
    }
    CenteredState(topPadding = 48.dp) {
        AppLoadingIndicator(size = 56.dp)
        CenteredMessage(title = title, body = body)
    }
}

@Composable
private fun PairSuccess(uiState: MainViewModel.UiState, onDone: () -> Unit) {
    val savedCamera = uiState.activeCameraName?.let { active ->
        uiState.savedCameras.firstOrNull { it.name == active }
    } ?: uiState.savedCameras.firstOrNull()
    val name = savedCamera?.displayName
        ?: uiState.activeCameraName
        ?: stringResource(R.string.home_title)
    CenteredState(topPadding = 48.dp) {
        IconBadge(
            icon = Icons.Filled.CheckCircle,
            size = 64.dp,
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

@Composable
private fun PairError(reason: String, onRetry: () -> Unit) {
    CenteredState(topPadding = 48.dp) {
        IconBadge(
            icon = Icons.Filled.Warning,
            size = 64.dp,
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.pair_search_again))
        }
    }
}
