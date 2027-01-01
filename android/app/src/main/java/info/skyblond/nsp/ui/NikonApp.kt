package info.skyblond.nsp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import info.skyblond.nsp.data.DiscoveredCamera
import info.skyblond.nsp.data.LocationRefreshMode
import info.skyblond.nsp.data.PairedCamera

/** All user intents the UI can raise; MainActivity wires these to the view model. */
class AppActions(
    val onPair: () -> Unit = {},
    val onPairAgain: () -> Unit = {},
    val onPairCancelled: () -> Unit = {},
    val onSelectDiscovered: (DiscoveredCamera) -> Unit = {},
    val onConnect: (PairedCamera) -> Unit = {},
    val onDisconnect: () -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onAutoExtract: (PairedCamera) -> Unit = {},
    val onSetDefault: (PairedCamera) -> Unit = {},
    val onDelete: (PairedCamera) -> Unit = {},
    val onResetPairing: () -> Unit = {},
    val onConnectWithFixedId: () -> Unit = {},
    val onAutoConnectChange: (Boolean) -> Unit = {},
    val onSyncClockChange: (Boolean) -> Unit = {},
    val onLocationRefreshChange: (LocationRefreshMode) -> Unit = {},
    val onSpoofNameChange: (String) -> Unit = {},
    val onFixedDeviceIdChange: (String) -> Unit = {},
    val onAllowBackground: () -> Unit = {}
)

private enum class AppScreen { Home, Pair, Settings }

/**
 * The whole app UI as a pure function of [uiState] and [actions]. Kept free of Android
 * services so it can be previewed in the IDE and driven end-to-end in instrumented tests.
 */
@Composable
fun NikonApp(
    uiState: MainViewModel.UiState,
    actions: AppActions,
    batteryExempt: Boolean = true
) {
    var screen by rememberSaveable { mutableStateOf(AppScreen.Home) }
    var pairReturnTo by rememberSaveable { mutableStateOf(AppScreen.Home) }
    var detailsCamera by remember { mutableStateOf<PairedCamera?>(null) }

    BackHandler(enabled = screen != AppScreen.Home) {
        screen = if (screen == AppScreen.Pair) pairReturnTo else AppScreen.Home
    }

    when (screen) {
        AppScreen.Home -> HomeScreen(
            uiState = uiState,
            batteryExempt = batteryExempt,
            onOpenSettings = { screen = AppScreen.Settings },
            onOpenPair = {
                pairReturnTo = AppScreen.Home
                screen = AppScreen.Pair
                actions.onPair()
            },
            onConnect = actions.onConnect,
            onDisconnect = actions.onDisconnect,
            onSyncNow = actions.onSyncNow,
            onOpenDetails = { detailsCamera = it },
            onAllowBackground = actions.onAllowBackground
        )

        AppScreen.Pair -> PairScreen(
            uiState = uiState,
            onSelect = actions.onSelectDiscovered,
            onSearchAgain = actions.onPairAgain,
            onCancel = {
                screen = pairReturnTo
                actions.onPairCancelled()
            },
            onDone = {
                screen = AppScreen.Home
                actions.onPairCancelled()
            }
        )

        AppScreen.Settings -> SettingsScreen(
            uiState = uiState,
            batteryExempt = batteryExempt,
            onBack = { screen = AppScreen.Home },
            onAddCamera = {
                pairReturnTo = AppScreen.Settings
                screen = AppScreen.Pair
                actions.onPair()
            },
            onConnectCamera = actions.onConnect,
            onSetDefault = actions.onSetDefault,
            onDeleteCamera = actions.onDelete,
            onAutoExtract = actions.onAutoExtract,
            onConnectWithFixedId = actions.onConnectWithFixedId,
            onAutoConnectChange = actions.onAutoConnectChange,
            onSyncClockChange = actions.onSyncClockChange,
            onLocationRefreshChange = actions.onLocationRefreshChange,
            onSpoofNameChange = actions.onSpoofNameChange,
            onFixedDeviceIdChange = actions.onFixedDeviceIdChange,
            onAllowBackground = actions.onAllowBackground,
            onOpenDetails = { detailsCamera = it }
        )
    }

    detailsCamera?.let { camera ->
        CameraDetailsSheet(
            camera = camera,
            uiState = uiState,
            onDismiss = { detailsCamera = null },
            onResetPairing = actions.onResetPairing
        )
    }
}
