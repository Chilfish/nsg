package info.skyblond.nsp.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import info.skyblond.nsp.R
import info.skyblond.nsp.service.LocationPermission

object RequiredPermissions {

    val runtime: Array<String>
        get() = runtimeForSdk(Build.VERSION.SDK_INT)

    fun runtimeForSdk(sdkInt: Int): Array<String> {
        val permissions = mutableListOf<String>()
        if (sdkInt >= Build.VERSION_CODES.S) {
            permissions += Manifest.permission.BLUETOOTH_SCAN
            permissions += Manifest.permission.BLUETOOTH_CONNECT
        } else {
            permissions += Manifest.permission.BLUETOOTH
            permissions += Manifest.permission.BLUETOOTH_ADMIN
        }
        permissions += Manifest.permission.ACCESS_FINE_LOCATION
        permissions += Manifest.permission.ACCESS_COARSE_LOCATION
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            permissions += Manifest.permission.POST_NOTIFICATIONS
        }
        // Android 17 (API 37+) blocks local network access (including Bluetooth GATT and
        // discovery) unless ACCESS_LOCAL_NETWORK is held.
        if (sdkInt >= ANDROID_17_SDK) {
            permissions += LOCAL_NETWORK_PERMISSION
        }
        return permissions.toTypedArray()
    }

    const val ANDROID_17_SDK = 37
    const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

    fun allGranted(context: Context): Boolean {
        return runtime.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun locationPermission(context: Context): LocationPermission {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        return LocationPermission.fromGrants(
            fineGranted = fine == PackageManager.PERMISSION_GRANTED,
            coarseGranted = coarse == PackageManager.PERMISSION_GRANTED
        )
    }

    fun locationGranted(context: Context): Boolean =
        locationPermission(context) != LocationPermission.Denied

    fun notificationsGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
}

/** Opens this app's system settings page so the user can re-enable denied permissions. */
fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    )
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}

/** Opens the system Location Services page so the user can turn location on. */
fun openLocationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}

@Composable
fun PermissionHandler(
    modifier: Modifier = Modifier,
    onPermissionsGranted: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(RequiredPermissions.allGranted(context)) }
    var askedOnce by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        askedOnce = true
        granted = RequiredPermissions.allGranted(context)
        if (granted) {
            onPermissionsGranted?.invoke()
        }
    }

    LaunchedEffect(Unit) {
        if (!granted) {
            launcher.launch(RequiredPermissions.runtime)
        }
    }

    if (granted) {
        content()
    } else {
        PermissionRationale(
            modifier = modifier,
            showSettings = askedOnce,
            onRequest = { launcher.launch(RequiredPermissions.runtime) },
            onOpenSettings = { openAppSettings(context) }
        )
    }
}

@Composable
fun BluetoothEnableGate(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val adapter = remember {
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var enabled by remember { mutableStateOf(adapter?.isEnabled == true) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { enabled = adapter?.isEnabled == true }

    DisposableEffect(lifecycleOwner, adapter) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                enabled = adapter?.isEnabled == true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (enabled) {
        content()
    } else {
        FullScreenGate(
            modifier = modifier,
            icon = Icons.Filled.Lock,
            title = stringResource(R.string.bt_title),
            body = stringResource(R.string.bt_required_message),
            primaryLabel = stringResource(R.string.bt_enable),
            onPrimary = { launcher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
            secondaryLabel = stringResource(R.string.bt_open_settings),
            onSecondary = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        )
    }
}

@Composable
private fun PermissionRationale(
    modifier: Modifier = Modifier,
    showSettings: Boolean,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit
) {
    FullScreenGate(
        modifier = modifier,
        icon = Icons.Filled.Lock,
        title = stringResource(R.string.permission_title),
        body = stringResource(R.string.permission_rationale),
        primaryLabel = stringResource(R.string.permission_grant),
        onPrimary = onRequest,
        secondaryLabel = if (showSettings) stringResource(R.string.permission_open_settings) else null,
        onSecondary = onOpenSettings
    )
}

@Composable
private fun FullScreenGate(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IconBadge(icon = icon, size = 64.dp)
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp)
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onPrimary, modifier = Modifier.widthIn(min = 220.dp)) {
                Text(primaryLabel)
            }
            if (secondaryLabel != null && onSecondary != null) {
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onSecondary) {
                    Text(secondaryLabel)
                }
            }
        }
    }
}
