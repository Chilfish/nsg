package info.skyblond.nsp

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import info.skyblond.nsp.ui.AppActions
import info.skyblond.nsp.ui.BluetoothEnableGate
import info.skyblond.nsp.ui.MainViewModel
import info.skyblond.nsp.ui.NikonApp
import info.skyblond.nsp.ui.PermissionHandler
import info.skyblond.nsp.ui.RequiredPermissions
import info.skyblond.nsp.ui.theme.NikonSmartGPSTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NikonSmartGPSTheme {
                PermissionHandler(
                    onPermissionsGranted = { viewModel.startAndBindService() }
                ) {
                    BluetoothEnableGate {
                        ConnectedApp(viewModel = viewModel)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Android 14+ requires the runtime permissions to be held before the
        // foreground service can call startForeground() with the connectedDevice
        // / location types; starting it without them crashes (SecurityException).
        if (RequiredPermissions.allGranted(this)) {
            viewModel.startAndBindService()
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.unbindService()
    }
}

@Composable
private fun ConnectedApp(viewModel: MainViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val updateState by viewModel.updateState.collectAsState()
    val context = LocalContext.current
    val batteryExempt = rememberBatteryExempt(context)
    val lifecycleOwner = LocalLifecycleOwner.current
    // Returning from the system installer / permission screen: re-check what is on disk.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.onUpdateScreenResumed()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val requestBatteryExemption: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        )
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
            }
        }
    }

    val actions = remember(viewModel, requestBatteryExemption) {
        AppActions(
            onPair = { viewModel.onPairClicked() },
            onPairAgain = { viewModel.onPairAgainClicked() },
            onPairCancelled = { viewModel.onPairCancelled() },
            onSelectDiscovered = { viewModel.onDiscoveredCameraSelected(it) },
            onConnect = { viewModel.onConnectClicked(it) },
            onDisconnect = { viewModel.onDisconnectClicked() },
            onSyncNow = { viewModel.onSyncNowClicked() },
            onSendLocation = { viewModel.onSendLocationClicked() },
            onAutoExtract = { viewModel.onAutoExtractClicked(it) },
            onSetDefault = { viewModel.onSetDefaultCamera(it) },
            onDelete = { viewModel.onDeleteCamera(it) },
            onCameraAliasChange = { camera, alias -> viewModel.onCameraAliasChanged(camera, alias) },
            onResetPairing = { viewModel.onResetPairingClicked() },
            onRemovePairingData = { viewModel.onRemovePairingData(it) },
            onConnectWithFixedId = { viewModel.onConnectWithFixedIdClicked() },
            onAutoConnectChange = { viewModel.setAutoConnect(it) },
            onSyncClockChange = { viewModel.setSyncClock(it) },
            onGpsEnabledChange = { viewModel.setGpsEnabled(it) },
            onLocationRefreshChange = { viewModel.setLocationRefreshMode(it) },
            onLocationAccuracyChange = { viewModel.setLocationAccuracy(it) },
            onMapPreviewChange = { viewModel.setShowMapPreview(it) },
            onMapSourceChange = { viewModel.setMapSource(it) },
            onMapPrivacyMaskChange = { viewModel.setMapPrivacyMask(it) },
            onSpoofNameChange = { viewModel.setSpoofName(it) },
            onFixedDeviceIdChange = { viewModel.setFixedDeviceId(it) },
            onAllowBackground = requestBatteryExemption,
            onCheckUpdate = { viewModel.onCheckUpdateClicked() },
            onDownloadUpdate = { viewModel.onDownloadUpdateClicked() },
            onCancelUpdateDownload = { viewModel.onCancelUpdateDownloadClicked() },
            onInstallUpdate = { viewModel.onInstallUpdateClicked() }
        )
    }

    NikonApp(
        uiState = uiState,
        actions = actions,
        batteryExempt = batteryExempt,
        updateState = updateState
    )
}

@Composable
private fun rememberBatteryExempt(context: Context): Boolean {
    val powerManager = remember {
        context.getSystemService(Context.POWER_SERVICE) as PowerManager
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var exempt by remember {
        mutableStateOf(powerManager.isIgnoringBatteryOptimizations(context.packageName))
    }
    DisposableEffect(lifecycleOwner, powerManager) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                exempt = powerManager.isIgnoringBatteryOptimizations(context.packageName)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return exempt
}
