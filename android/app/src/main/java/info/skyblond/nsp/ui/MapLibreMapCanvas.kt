package info.skyblond.nsp.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import info.skyblond.nsp.map.MapCameraPolicy
import info.skyblond.nsp.map.MapDisplayCoordinates
import info.skyblond.nsp.map.MapFix
import info.skyblond.nsp.map.MapLoadingState
import info.skyblond.nsp.map.MapRevealPolicy
import info.skyblond.nsp.map.MapSource
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.RasterSource
import org.maplibre.android.style.sources.TileSet
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val MAP_RASTER_SOURCE_ID = "nsg-map-source"
private const val MAP_RASTER_LAYER_ID = "nsg-map-layer"
private const val MARKER_IMAGE_ID = "nsg-location-marker"
private const val MARKER_SOURCE_ID = "nsg-location-source"
private const val MARKER_LAYER_ID = "nsg-location-layer"

/**
 * Embeds MapLibre Native through [AndroidView]. Only composed by [LocationMap] in real mode;
 * previews/tests use the deterministic placeholder instead. Lifecycle callbacks follow the host
 * lifecycle and the map view is destroyed when the composable leaves composition.
 */
@Composable
fun MapLibreMapCanvas(
    displayFix: MapFix?,
    source: MapSource,
    interactive: Boolean,
    followFix: Boolean,
    recenterKey: Int,
    viewportWidthDp: Double,
    modifier: Modifier = Modifier,
    onLoadingStateChange: (MapLoadingState) -> Unit = {},
    onReadyChange: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val markerColor = MaterialTheme.colorScheme.primary
    val markerRing = MaterialTheme.colorScheme.surface
    val latestOnLoadingStateChange by rememberUpdatedState(onLoadingStateChange)
    val latestOnReadyChange by rememberUpdatedState(onReadyChange)

    val markerBitmap = remember(markerColor, markerRing, density) {
        createMarkerBitmap(markerColor.toArgb(), markerRing.toArgb(), with(density) { 22.dp.toPx() })
    }
    val mapView = remember(context) {
        MapLibre.getInstance(context)
        val options = MapLibreMapOptions.createFromAttributes(context)
            .logoEnabled(false)
            .attributionEnabled(false)
            .compassEnabled(false)
            .rotateGesturesEnabled(false)
            .tiltGesturesEnabled(false)
        MapView(context, options).apply { onCreate(null) }
    }
    val controller = remember(mapView, markerBitmap) {
        MapLibreController(mapView, markerBitmap)
    }

    SideEffect {
        controller.onLoadingStateChange = { latestOnLoadingStateChange(it) }
        controller.onReadyChange = { latestOnReadyChange(it) }
        controller.update(
            fix = displayFix,
            source = source,
            interactive = interactive,
            followFix = followFix,
            recenterKey = recenterKey,
            viewportWidthDp = viewportWidthDp
        )
    }

    DisposableEffect(lifecycleOwner, mapView, controller) {
        val lifecycle = lifecycleOwner.lifecycle
        var started = false
        var resumed = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    mapView.onStart()
                    started = true
                }
                Lifecycle.Event.ON_RESUME -> {
                    mapView.onResume()
                    resumed = true
                }
                Lifecycle.Event.ON_PAUSE -> {
                    mapView.onPause()
                    resumed = false
                }
                Lifecycle.Event.ON_STOP -> {
                    mapView.onStop()
                    started = false
                }
                else -> Unit
            }
        }
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            mapView.onStart()
            started = true
        }
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            mapView.onResume()
            resumed = true
        }
        lifecycle.addObserver(observer)
        controller.start()
        onDispose {
            lifecycle.removeObserver(observer)
            controller.release()
            if (resumed) mapView.onPause()
            if (started) mapView.onStop()
            mapView.onDestroy()
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier
    )
}

private fun createMarkerBitmap(innerColor: Int, ringColor: Int, sizePx: Float): Bitmap {
    val size = sizePx.toInt().coerceAtLeast(8)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val center = size / 2f
    paint.color = ringColor
    canvas.drawCircle(center, center, size * 0.48f, paint)
    paint.color = innerColor
    canvas.drawCircle(center, center, size * 0.32f, paint)
    return bitmap
}

private class MapLibreController(
    private val mapView: MapView,
    private val markerBitmap: Bitmap
) {
    var onLoadingStateChange: (MapLoadingState) -> Unit = {}
    var onReadyChange: (Boolean) -> Unit = {}

    private var map: MapLibreMap? = null
    private var destroyed = false
    private var started = false
    private var styleReady = false
    private var initialCameraApplied = false
    private var loadFailed = false
    private var revealed = false
    private var appliedSourceId: String? = null
    private var hasCentered = false
    private var hasFallbackPositioned = false
    private var lastAppliedFix: MapFix? = null
    private var lastHandledRecenterKey = 0
    private var gesturesApplied: Boolean? = null

    private var latestFix: MapFix? = null
    private var latestSource: MapSource? = null
    private var latestInteractive = false
    private var latestFollowFix = false
    private var latestRecenterKey = 0
    private var latestViewportWidthDp = 360.0

    fun start() {
        if (started || destroyed) return
        started = true
        mapView.addOnWillStartLoadingMapListener { reportLoading(MapLoadingState.Loading) }
        mapView.addOnDidFinishLoadingMapListener { reportLoading(MapLoadingState.Loaded) }
        mapView.addOnDidFailLoadingMapListener { reportLoading(MapLoadingState.Failed) }
        mapView.addOnDidFinishRenderingMapListener { fullyRendered ->
            if (fullyRendered) reportLoading(MapLoadingState.Loaded)
        }
        mapView.getMapAsync { readyMap ->
            if (destroyed) return@getMapAsync
            map = readyMap
            applyGestures(readyMap)
            applyLatestState(readyMap)
        }
    }

    fun update(
        fix: MapFix?,
        source: MapSource,
        interactive: Boolean,
        followFix: Boolean,
        recenterKey: Int,
        viewportWidthDp: Double
    ) {
        latestFix = fix
        latestSource = source
        latestInteractive = interactive
        latestFollowFix = followFix
        latestRecenterKey = recenterKey
        latestViewportWidthDp = viewportWidthDp
        if (destroyed) return
        map?.let { applyLatestState(it) }
    }

    fun release() {
        destroyed = true
        map = null
        onLoadingStateChange = {}
        onReadyChange = {}
    }

    private fun reportLoading(state: MapLoadingState) {
        if (destroyed) return
        if (state == MapLoadingState.Failed) {
            loadFailed = true
            updateReveal()
        }
        onLoadingStateChange(state)
    }

    /** Reports whether the map surface may be revealed (style ready + first camera applied). */
    private fun updateReveal() {
        val ready = MapRevealPolicy.shouldReveal(styleReady, initialCameraApplied, loadFailed)
        if (ready == revealed) return
        revealed = ready
        if (!destroyed) onReadyChange(ready)
    }

    private fun applyLatestState(map: MapLibreMap) {
        applyGestures(map)
        val source = latestSource ?: return
        if (appliedSourceId != source.id) {
            applyStyle(map, source)
            return
        }
        if (!styleReady) return
        updateMarker(map, latestFix)
        updateCamera(map, latestFix)
    }

    private fun applyGestures(map: MapLibreMap) {
        if (gesturesApplied == latestInteractive) return
        gesturesApplied = latestInteractive
        map.uiSettings.apply {
            setScrollGesturesEnabled(latestInteractive)
            setHorizontalScrollGesturesEnabled(latestInteractive)
            setZoomGesturesEnabled(latestInteractive)
            setDoubleTapGesturesEnabled(latestInteractive)
            setQuickZoomGesturesEnabled(latestInteractive)
            setRotateGesturesEnabled(false)
            setTiltGesturesEnabled(false)
        }
    }

    private fun applyStyle(map: MapLibreMap, source: MapSource) {
        appliedSourceId = source.id
        styleReady = false
        initialCameraApplied = false
        loadFailed = false
        hasCentered = false
        hasFallbackPositioned = false
        lastAppliedFix = null
        updateReveal()
        reportLoading(MapLoadingState.Loading)
        map.setStyle(buildStyle(source)) { style ->
            if (destroyed || appliedSourceId != source.id) return@setStyle
            setupMarkerLayer(style)
            styleReady = true
            updateMarker(map, latestFix)
            // First camera position uses the fix from the initial snapshot, or one that arrived
            // while the style was loading; the fallback centre is only for a still-missing fix.
            updateCamera(map, latestFix, forceCenter = true)
            initialCameraApplied = true
            updateReveal()
        }
    }

    private fun buildStyle(source: MapSource): Style.Builder {
        val styleUrl = source.styleUrl
        if (styleUrl != null) return Style.Builder().fromUri(styleUrl)

        val tileSet = TileSet("nsg-${source.id}", *source.tileUrlTemplates.toTypedArray()).apply {
            attribution = source.attribution
        }
        return Style.Builder()
            .withSource(RasterSource(MAP_RASTER_SOURCE_ID, tileSet, source.tileSize))
            .withLayer(RasterLayer(MAP_RASTER_LAYER_ID, MAP_RASTER_SOURCE_ID))
    }

    private fun setupMarkerLayer(style: Style) {
        style.addImage(MARKER_IMAGE_ID, markerBitmap)
        style.addSource(GeoJsonSource(MARKER_SOURCE_ID, FeatureCollection.fromFeatures(emptyArray())))
        style.addLayer(
            SymbolLayer(MARKER_LAYER_ID, MARKER_SOURCE_ID).withProperties(
                PropertyFactory.iconImage(MARKER_IMAGE_ID),
                PropertyFactory.iconAnchor("center"),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true)
            )
        )
    }

    private fun updateMarker(map: MapLibreMap, fix: MapFix?) {
        if (!styleReady) return
        val style = map.style ?: return
        val source = style.getSourceAs<GeoJsonSource>(MARKER_SOURCE_ID) ?: return
        source.setGeoJson(
            if (fix != null) {
                FeatureCollection.fromFeature(
                    Feature.fromGeometry(Point.fromLngLat(fix.longitude, fix.latitude))
                )
            } else {
                FeatureCollection.fromFeatures(emptyArray())
            }
        )
    }

    private fun updateCamera(map: MapLibreMap, fix: MapFix?, forceCenter: Boolean = false) {
        val source = latestSource ?: return
        if (fix == null) {
            hasCentered = false
            lastAppliedFix = null
            lastHandledRecenterKey = latestRecenterKey
            if (!hasFallbackPositioned) {
                val fallback = MapDisplayCoordinates.fallbackCenter(source)
                map.moveCamera(
                    CameraUpdateFactory.newLatLngZoom(
                        LatLng(fallback.latitude, fallback.longitude),
                        MapDisplayCoordinates.fallbackZoom(source)
                    )
                )
                hasFallbackPositioned = true
            }
            return
        }

        val coordinateChanged = fix != lastAppliedFix
        val recenterRequested = latestRecenterKey != lastHandledRecenterKey
        val shouldCenter = forceCenter || MapCameraPolicy.shouldCenter(
            hasCentered = hasCentered,
            coordinateChanged = coordinateChanged,
            followFix = latestFollowFix,
            recenterRequested = recenterRequested
        )
        lastAppliedFix = fix
        lastHandledRecenterKey = latestRecenterKey
        if (shouldCenter) {
            val zoom = MapDisplayCoordinates.zoomForSpan(
                spanMeters = MapDisplayCoordinates.DEFAULT_SPAN_METERS,
                latitude = fix.latitude,
                viewportWidthDp = latestViewportWidthDp,
                minZoom = source.minZoom,
                maxZoom = source.maxZoom
            )
            map.moveCamera(
                CameraUpdateFactory.newLatLngZoom(LatLng(fix.latitude, fix.longitude), zoom)
            )
            hasCentered = true
        }
    }
}
