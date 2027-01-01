package info.skyblond.nsp.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import info.skyblond.nsp.data.DiscoveredCamera
import info.skyblond.nsp.data.LocationAccuracy
import info.skyblond.nsp.data.LocationRefreshMode
import info.skyblond.nsp.data.PairedCamera
import info.skyblond.nsp.data.PairingDataSelection
import info.skyblond.nsp.map.MapSource
import info.skyblond.nsp.update.UpdateSnapshot
import info.skyblond.nsp.ui.theme.Motion

/** All user intents the UI can raise; MainActivity wires these to the view model. */
class AppActions(
    val onPair: () -> Unit = {},
    val onPairAgain: () -> Unit = {},
    val onPairCancelled: () -> Unit = {},
    val onSelectDiscovered: (DiscoveredCamera) -> Unit = {},
    val onConnect: (PairedCamera) -> Unit = {},
    val onDisconnect: () -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onSendLocation: () -> Unit = {},
    val onAutoExtract: (PairedCamera) -> Unit = {},
    val onSetDefault: (PairedCamera) -> Unit = {},
    val onDelete: (PairedCamera) -> Unit = {},
    val onCameraAliasChange: (PairedCamera, String) -> Unit = { _, _ -> },
    val onResetPairing: () -> Unit = {},
    val onRemovePairingData: (PairingDataSelection) -> Unit = {},
    val onConnectWithFixedId: () -> Unit = {},
    val onAutoConnectChange: (Boolean) -> Unit = {},
    val onSyncClockChange: (Boolean) -> Unit = {},
    val onGpsEnabledChange: (Boolean) -> Unit = {},
    val onLocationRefreshChange: (LocationRefreshMode) -> Unit = {},
    val onLocationAccuracyChange: (LocationAccuracy) -> Unit = {},
    val onMapPreviewChange: (Boolean) -> Unit = {},
    val onMapSourceChange: (MapSource) -> Unit = {},
    val onMapPrivacyMaskChange: (Boolean) -> Unit = {},
    val onSpoofNameChange: (String) -> Unit = {},
    val onFixedDeviceIdChange: (String) -> Unit = {},
    val onAllowBackground: () -> Unit = {},
    val onCheckUpdate: () -> Unit = {},
    val onDownloadUpdate: () -> Unit = {},
    val onCancelUpdateDownload: () -> Unit = {},
    val onInstallUpdate: () -> Unit = {}
)

private enum class AppScreen { Home, Pair, Settings, About, Map }

/**
 * The whole app UI as a pure function of [uiState] and [actions]. Kept free of Android
 * services so it can be previewed in the IDE and driven end-to-end in instrumented tests.
 *
 * Screen changes are driven by [PredictiveBackHandler] so the in-app back gesture tracks
 * the system back swipe and can be cancelled before committing.
 */
@Composable
fun NikonApp(
    uiState: MainViewModel.UiState,
    actions: AppActions,
    batteryExempt: Boolean = true,
    updateState: UpdateSnapshot = UpdateSnapshot()
) {
    var screen by rememberSaveable { mutableStateOf(AppScreen.Home) }
    var settingsPage by rememberSaveable { mutableStateOf(SettingsPage.Root) }
    var pairReturnTo by rememberSaveable { mutableStateOf(AppScreen.Home) }
    var detailsCameraName by rememberSaveable { mutableStateOf<String?>(null) }
    var forward by remember { mutableStateOf(true) }
    var backProgress by remember { mutableFloatStateOf(0f) }
    val context = LocalContext.current
    val openUrl: (String) -> Unit = { url ->
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // No browser installed; nothing sensible to do.
        }
    }

    PredictiveBackHandler(enabled = screen != AppScreen.Home) { events ->
        try {
            events.collect { event -> backProgress = event.progress }
            forward = false
            when (screen) {
                // Settings subpages pop back to the Settings hub before leaving for Home.
                AppScreen.Settings -> if (settingsPage != SettingsPage.Root) {
                    settingsPage = SettingsPage.Root
                } else {
                    screen = AppScreen.Home
                }
                AppScreen.Pair -> screen = pairReturnTo
                AppScreen.About -> {
                    settingsPage = SettingsPage.Root
                    screen = AppScreen.Settings
                }
                AppScreen.Map -> screen = AppScreen.Home
                else -> screen = AppScreen.Home
            }
        } finally {
            backProgress = 0f
        }
    }

    AnimatedContent(
        targetState = screen,
        transitionSpec = {
            val spec = tween<Float>(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)
            if (forward) {
                (slideInHorizontally(tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)) { it / 4 } +
                    fadeIn(spec)) togetherWith
                    fadeOut(tween(Motion.DurationShort, easing = Motion.EmphasizedAccelerate))
            } else {
                fadeIn(spec) togetherWith
                    (slideOutHorizontally(tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)) { it / 4 } +
                        fadeOut(tween(Motion.DurationShort, easing = Motion.EmphasizedAccelerate)))
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        label = "appScreen"
    ) { target ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val progress = backProgress
                    if (progress > 0f) {
                        translationX = size.width * 0.25f * progress
                        val scale = 1f - 0.08f * progress
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - 0.2f * progress
                    }
                }
        ) {
            when (target) {
                AppScreen.Home -> HomeScreen(
                    uiState = uiState,
                    batteryExempt = batteryExempt,
                    onOpenSettings = {
                        forward = true
                        settingsPage = SettingsPage.Root
                        screen = AppScreen.Settings
                    },
                    onOpenPair = {
                        forward = true
                        pairReturnTo = AppScreen.Home
                        screen = AppScreen.Pair
                        actions.onPair()
                    },
                    onConnect = actions.onConnect,
                    onDisconnect = actions.onDisconnect,
                    onSyncNow = actions.onSyncNow,
                    onOpenDetails = { detailsCameraName = it.name },
                    onOpenMap = {
                        forward = true
                        screen = AppScreen.Map
                    },
                    onToggleMapPrivacyMask = {
                        actions.onMapPrivacyMaskChange(!uiState.mapPrivacyMask)
                    },
                    onAllowBackground = actions.onAllowBackground
                )

                AppScreen.Pair -> PairScreen(
                    uiState = uiState,
                    onSelect = actions.onSelectDiscovered,
                    onSearchAgain = actions.onPairAgain,
                    onCancel = {
                        forward = false
                        screen = pairReturnTo
                        actions.onPairCancelled()
                    },
                    onDone = {
                        forward = false
                        settingsPage = SettingsPage.Root
                        screen = AppScreen.Home
                        actions.onPairCancelled()
                    }
                )

                AppScreen.Settings -> SettingsScreen(
                    uiState = uiState,
                    batteryExempt = batteryExempt,
                    onBack = {
                        forward = false
                        settingsPage = SettingsPage.Root
                        screen = AppScreen.Home
                    },
                    onAddCamera = {
                        forward = true
                        pairReturnTo = AppScreen.Settings
                        screen = AppScreen.Pair
                        actions.onPair()
                    },
                    onConnectCamera = actions.onConnect,
                    onDisconnect = actions.onDisconnect,
                    onSetDefault = actions.onSetDefault,
                    onDeleteCamera = actions.onDelete,
                    onRemovePairingData = actions.onRemovePairingData,
                    onAutoExtract = actions.onAutoExtract,
                    onConnectWithFixedId = actions.onConnectWithFixedId,
                    onAutoConnectChange = actions.onAutoConnectChange,
                    onSyncClockChange = actions.onSyncClockChange,
                    onGpsEnabledChange = actions.onGpsEnabledChange,
                    onLocationRefreshChange = actions.onLocationRefreshChange,
                    onLocationAccuracyChange = actions.onLocationAccuracyChange,
                    onMapPreviewChange = actions.onMapPreviewChange,
                    onMapSourceChange = actions.onMapSourceChange,
                    onMapPrivacyMaskChange = actions.onMapPrivacyMaskChange,
                    onSpoofNameChange = actions.onSpoofNameChange,
                    onFixedDeviceIdChange = actions.onFixedDeviceIdChange,
                    onAllowBackground = actions.onAllowBackground,
                    onOpenDetails = { detailsCameraName = it.name },
                    onCameraAliasChange = actions.onCameraAliasChange,
                    onOpenAbout = {
                        forward = true
                        screen = AppScreen.About
                    },
                    page = settingsPage,
                    onPageChange = { next ->
                        forward = next != SettingsPage.Root
                        settingsPage = next
                    }
                )

                AppScreen.About -> AboutScreen(
                    onBack = {
                        forward = false
                        settingsPage = SettingsPage.Root
                        screen = AppScreen.Settings
                    },
                    onOpenUrl = { url -> openUrl(url) },
                    dependencies = remember { readDependencies(context.resources) },
                    updateState = updateState,
                    onCheckUpdate = actions.onCheckUpdate,
                    onDownloadUpdate = actions.onDownloadUpdate,
                    onCancelUpdateDownload = actions.onCancelUpdateDownload,
                    onInstallUpdate = actions.onInstallUpdate
                )

                AppScreen.Map -> MapScreen(
                    uiState = uiState,
                    onBack = {
                        forward = false
                        screen = AppScreen.Home
                    },
                    onTogglePrivacyMask = {
                        actions.onMapPrivacyMaskChange(!uiState.mapPrivacyMask)
                    }
                )
            }
        }
    }

    val detailsCamera = detailsCameraName?.let { name ->
        uiState.savedCameras.firstOrNull { it.name == name }
    }
    detailsCamera?.let { camera ->
        CameraDetailsSheet(
            camera = camera,
            uiState = uiState,
            onDismiss = { detailsCameraName = null },
            onResetPairing = actions.onResetPairing,
            onSendLocation = actions.onSendLocation,
            onAliasChange = { actions.onCameraAliasChange(camera, it) }
        )
    }
}
