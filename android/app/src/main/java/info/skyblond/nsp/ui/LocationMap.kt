package info.skyblond.nsp.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import info.skyblond.nsp.R
import info.skyblond.nsp.map.MapConnectivityStatus
import info.skyblond.nsp.map.MapDisplayCoordinates
import info.skyblond.nsp.map.MapFix
import info.skyblond.nsp.map.MapLoadingState
import info.skyblond.nsp.map.MapRevealPolicy
import info.skyblond.nsp.map.MapSource
import info.skyblond.nsp.service.GpsState
import info.skyblond.nsp.ui.theme.Motion

/** How the map canvas is rendered. Auto uses MapLibre in the app and the placeholder in previews. */
enum class MapRendering { Auto, MapLibre, Placeholder }

/**
 * Previews and instrumented UI tests render the deterministic placeholder; the real app embeds
 * MapLibre through [MapLibreMapCanvas]. Tests and previews can opt in explicitly.
 */
val LocalMapRendering = staticCompositionLocalOf { MapRendering.Auto }

/** Deterministic connectivity status for previews and tests; null uses the real monitor. */
val LocalMapConnectivityOverride = staticCompositionLocalOf<MapConnectivityStatus?> { null }

/**
 * Forces the placeholder map reveal state in previews/tests (null lets the placeholder render
 * ready immediately, since there is no style load). MapLibre mode reports its own readiness.
 */
val LocalMapRevealOverride = staticCompositionLocalOf<Boolean?> { null }

object LocationMapTestTags {
    const val MAP = "location_map"
    const val MARKER = "location_marker"
    const val CONNECTIVITY_BADGE = "map_connectivity_badge"
    const val NO_LOCATION = "map_no_location"
    const val PLACEHOLDER = "map_placeholder"
    const val CONTENT = "map_content"
}

/** A live location fix from [GpsState], or null when no valid WGS-84 coordinate exists yet. */
fun gpsMapFix(gpsState: GpsState): MapFix? = MapFix.of(gpsState.latitude, gpsState.longitude)

/**
 * Map surface shared by the Home preview card and the full-screen map page. It converts the fix to
 * the source's display coordinate system once, draws the marker/badge/empty-state overlays, and
 * delegates the heavy rendering to MapLibre (or a deterministic placeholder in previews/tests).
 */
@Composable
fun LocationMap(
    fix: MapFix?,
    source: MapSource,
    interactive: Boolean,
    followFix: Boolean,
    modifier: Modifier = Modifier,
    recenterKey: Int = 0,
    shape: Shape = RoundedCornerShape(20.dp)
) {
    val rendering = resolveMapRendering()
    val displayFix = remember(fix, source) { MapDisplayCoordinates.displayFix(fix, source) }
    var loadingState by remember(source.id, rendering) {
        mutableStateOf(if (rendering == MapRendering.Placeholder) MapLoadingState.Loaded else MapLoadingState.Loading)
    }
    var mapReady by remember(source.id, rendering) {
        mutableStateOf(rendering != MapRendering.MapLibre)
    }
    val networkAvailable = rememberNetworkAvailable(enabled = rendering == MapRendering.MapLibre)
    val status = LocalMapConnectivityOverride.current ?: when (rendering) {
        MapRendering.Placeholder, MapRendering.Auto -> MapConnectivityStatus.Available
        MapRendering.MapLibre -> MapConnectivityStatus.resolve(networkAvailable, loadingState)
    }
    val revealed = when (rendering) {
        MapRendering.MapLibre -> mapReady
        MapRendering.Placeholder, MapRendering.Auto ->
            MapRevealPolicy.placeholderRevealed(LocalMapRevealOverride.current)
    }

    BoxWithConstraints(
        modifier = modifier
            .clip(shape)
            .testTag(LocationMapTestTags.MAP)
    ) {
        val viewportWidthDp = if (constraints.hasBoundedWidth) maxWidth.value.toDouble() else 360.0
        Box(modifier = Modifier.matchParentSize()) {
            when (rendering) {
                MapRendering.MapLibre -> MapLibreMapCanvas(
                    displayFix = displayFix,
                    source = source,
                    interactive = interactive,
                    followFix = followFix,
                    recenterKey = recenterKey,
                    viewportWidthDp = viewportWidthDp,
                    onLoadingStateChange = { loadingState = it },
                    onReadyChange = { mapReady = it },
                    modifier = Modifier.fillMaxSize()
                )
                MapRendering.Placeholder, MapRendering.Auto -> if (revealed) {
                    PlaceholderMapCanvas(
                        fix = displayFix,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = revealed,
            enter = fadeIn(tween(Motion.DurationMedium, easing = Motion.EmphasizedDecelerate)),
            exit = fadeOut(tween(Motion.DurationShort, easing = Motion.EmphasizedAccelerate)),
            modifier = Modifier.matchParentSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(LocationMapTestTags.CONTENT)
            ) {
                if (status.showsBadge) {
                    MapConnectivityBadge(
                        status = status,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                    )
                }
                if (displayFix == null) {
                    NoLocationOverlay(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(12.dp)
                    )
                }
                AttributionLabel(
                    attribution = source.attribution,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                )
            }
        }
        AnimatedVisibility(
            visible = !revealed,
            enter = fadeIn(tween(Motion.DurationShort)),
            exit = fadeOut(tween(Motion.DurationShort, easing = Motion.EmphasizedAccelerate)),
            modifier = Modifier.matchParentSize()
        ) {
            MapSurfaceSkeleton(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(LocationMapTestTags.PLACEHOLDER)
            )
        }
    }
}

@Composable
private fun resolveMapRendering(): MapRendering = when (LocalMapRendering.current) {
    MapRendering.Auto -> if (LocalInspectionMode.current) MapRendering.Placeholder else MapRendering.MapLibre
    else -> LocalMapRendering.current
}

@Composable
private fun PlaceholderMapCanvas(fix: MapFix?, modifier: Modifier = Modifier) {
    val background = MaterialTheme.colorScheme.surfaceContainerHighest
    val grid = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.14f)
    val road = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val markerColor = MaterialTheme.colorScheme.primary
    val markerRing = MaterialTheme.colorScheme.surface
    val markerDescription = stringResource(R.string.map_marker_description)

    Box(modifier = modifier.background(background), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val step = 48.dp.toPx()
            var x = step / 2f
            while (x < size.width) {
                drawLine(grid, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                x += step
            }
            var y = step / 2f
            while (y < size.height) {
                drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                y += step
            }
            drawLine(
                color = road,
                start = Offset(0f, size.height * 0.62f),
                end = Offset(size.width, size.height * 0.38f),
                strokeWidth = 8.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = road,
                start = Offset(size.width * 0.28f, 0f),
                end = Offset(size.width * 0.52f, size.height),
                strokeWidth = 5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        if (fix != null) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .testTag(LocationMapTestTags.MARKER)
                    .semantics { contentDescription = markerDescription }
                    .background(markerColor, CircleShape)
                    .border(3.dp, markerRing, CircleShape)
            )
        }
    }
}

@Composable
private fun MapConnectivityBadge(
    status: MapConnectivityStatus,
    modifier: Modifier = Modifier
) {
    val container: Color
    val content: Color
    val labelRes: Int
    when (status) {
        MapConnectivityStatus.Offline -> {
            container = MaterialTheme.colorScheme.tertiaryContainer
            content = MaterialTheme.colorScheme.onTertiaryContainer
            labelRes = R.string.map_status_offline
        }
        MapConnectivityStatus.Unavailable -> {
            container = MaterialTheme.colorScheme.errorContainer
            content = MaterialTheme.colorScheme.onErrorContainer
            labelRes = R.string.map_status_unavailable
        }
        MapConnectivityStatus.Checking,
        MapConnectivityStatus.Loading,
        MapConnectivityStatus.Available -> return
    }
    Surface(
        modifier = modifier.testTag(LocationMapTestTags.CONNECTIVITY_BADGE),
        shape = CircleShape,
        color = container,
        contentColor = content
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when (status) {
                MapConnectivityStatus.Offline ->
                    OfflineGlyph(modifier = Modifier.size(14.dp), tint = content)
                MapConnectivityStatus.Unavailable ->
                    Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(14.dp))
            }
            Text(text = stringResource(labelRes), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun NoLocationOverlay(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.testTag(LocationMapTestTags.NO_LOCATION),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Filled.LocationOn,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Text(text = stringResource(R.string.map_no_location), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun AttributionLabel(attribution: String, modifier: Modifier = Modifier) {
    Text(
        text = attribution,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .background(
                MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

/** 200dp Home preview card; follows the live fix and opens the full-screen map page. */
@Composable
fun MapPreviewCard(
    gpsState: GpsState,
    source: MapSource,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fix = remember(gpsState.latitude, gpsState.longitude) { gpsMapFix(gpsState) }
    val shape = RoundedCornerShape(20.dp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(shape)
        ) {
            LocationMap(
                fix = fix,
                source = source,
                interactive = false,
                followFix = true,
                modifier = Modifier.matchParentSize()
            )
            FilledTonalIconButton(
                onClick = onExpand,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
            ) {
                val expandDescription = stringResource(R.string.map_expand)
                ExpandGlyph(
                    modifier = Modifier
                        .size(20.dp)
                        .semantics { contentDescription = expandDescription }
                )
            }
        }
    }
}

/** Full-screen interactive map with the standard header skeleton; keeps user pan/zoom. */
@Composable
fun MapScreen(
    uiState: MainViewModel.UiState,
    onBack: () -> Unit
) {
    val fix = remember(uiState.gpsState.latitude, uiState.gpsState.longitude) { gpsMapFix(uiState.gpsState) }
    var recenterKey by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                    Text(
                        text = stringResource(R.string.map_title),
                        style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                LocationMap(
                    fix = fix,
                    source = uiState.mapSource,
                    interactive = true,
                    followFix = false,
                    recenterKey = recenterKey,
                    shape = RectangleShape,
                    modifier = Modifier.fillMaxSize()
                )
                if (fix != null) {
                    FilledTonalIconButton(
                        onClick = { recenterKey++ },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp)
                    ) {
                        Icon(
                            Icons.Filled.LocationOn,
                            contentDescription = stringResource(R.string.map_recenter)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberNetworkAvailable(enabled: Boolean): Boolean? {
    val context = LocalContext.current
    var available by remember(enabled) {
        mutableStateOf(if (enabled) currentNetworkAvailable(context) else null)
    }
    DisposableEffect(enabled, context) {
        if (!enabled) return@DisposableEffect onDispose {}
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                available = true
            }

            override fun onLost(network: Network) {
                available = currentNetworkAvailable(context)
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                available = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
        }
        val mainHandler = Handler(Looper.getMainLooper())
        try {
            connectivityManager?.registerDefaultNetworkCallback(callback, mainHandler)
        } catch (_: Exception) {
            // Missing permission or no connectivity service: keep the last known state.
        }
        onDispose {
            try {
                connectivityManager?.unregisterNetworkCallback(callback)
            } catch (_: Exception) {
            }
        }
    }
    return available
}

private fun currentNetworkAvailable(context: Context): Boolean {
    val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return true
    val network = connectivityManager.activeNetwork ?: return false
    val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
