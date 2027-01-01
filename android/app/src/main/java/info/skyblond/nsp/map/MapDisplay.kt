package info.skyblond.nsp.map

import info.skyblond.nsp.location.GCJ02CoordinateConverter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln

/** A valid WGS-84 phone fix. */
data class MapFix(val latitude: Double, val longitude: Double) {
    val isValid: Boolean
        get() = latitude.isFinite() && longitude.isFinite() &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0

    companion object {
        fun of(latitude: Double?, longitude: Double?): MapFix? {
            if (latitude == null || longitude == null) return null
            return MapFix(latitude, longitude).takeIf { it.isValid }
        }
    }
}

/**
 * Map-only coordinate rules. The display coordinate is converted to GCJ-02 only when the selected
 * source uses it (AMap); marker and camera use this value, while the numeric UI and Nikon GEO
 * payload keep reading the original WGS-84 fix from the location state.
 */
object MapDisplayCoordinates {
    /** Initial camera span on the fix, matching the iOS map preview. */
    const val DEFAULT_SPAN_METERS = 800.0

    // World width in CSS/device-independent pixels at zoom 0 for MapLibre's 512 px tile scale.
    private const val WORLD_TILE_SIZE = 512.0
    private const val EARTH_CIRCUMFERENCE_METERS = 40_075_016.686
    private const val MAX_MERCATOR_LATITUDE = 85.05112878

    fun displayFix(fix: MapFix?, source: MapSource): MapFix? {
        if (fix == null || !fix.isValid) return null
        return when (source.coordinateSystem) {
            MapCoordinateSystem.Wgs84 -> fix
            MapCoordinateSystem.Gcj02 -> GCJ02CoordinateConverter.fromWgs84(fix.latitude, fix.longitude)
                ?.let { MapFix(it.latitude, it.longitude) }
                ?.takeIf { it.isValid }
        }
    }

    /**
     * Zoom level that fits [spanMeters] across [viewportWidthDp] at [latitude]. MapLibre uses 512 px
     * tiles, so the world is `512 * 2^zoom` dp wide.
     */
    fun zoomForSpan(
        spanMeters: Double,
        latitude: Double,
        viewportWidthDp: Double,
        minZoom: Double = 0.0,
        maxZoom: Double = 22.0
    ): Double {
        if (!spanMeters.isFinite() || spanMeters <= 0.0) return minZoom
        if (minZoom > maxZoom) return minZoom
        val width = viewportWidthDp.takeIf { it.isFinite() && it > 0.0 } ?: 360.0
        val clampedLatitude = latitude.takeIf { it.isFinite() }
            ?.coerceIn(-MAX_MERCATOR_LATITUDE, MAX_MERCATOR_LATITUDE)
            ?: 0.0
        val metersPerWorld = EARTH_CIRCUMFERENCE_METERS * cos(clampedLatitude * PI / 180.0)
        val zoom = ln(metersPerWorld * width / (WORLD_TILE_SIZE * spanMeters)) / ln(2.0)
        return zoom.coerceIn(minZoom, maxZoom)
    }

    /**
     * Neutral center used before the first fix, so the map never starts on a random or stale place.
     * AMap is China-centric; global sources start at a world view.
     */
    fun fallbackCenter(source: MapSource): MapFix = when (source.id) {
        MapSources.AMAP_ID -> MapFix(latitude = 35.0, longitude = 105.0)
        else -> MapFix(latitude = 20.0, longitude = 0.0)
    }

    fun fallbackZoom(source: MapSource): Double = when (source.id) {
        MapSources.AMAP_ID -> 3.0
        else -> 1.5
    }
}

/**
 * Reveal rules for the map surface. The map stays behind a neutral placeholder until its style is
 * ready and the first camera position has been applied, or until loading failed (so the error
 * chip can surface instead of an endless skeleton).
 */
object MapRevealPolicy {
    fun shouldReveal(
        styleReady: Boolean,
        initialCameraApplied: Boolean,
        loadFailed: Boolean = false
    ): Boolean = loadFailed || (styleReady && initialCameraApplied)

    /** Placeholder rendering has no asynchronous style load; tests may override the reveal state. */
    fun placeholderRevealed(override: Boolean?): Boolean = override ?: true
}

/**
 * Camera follow rules shared by preview and expanded map:
 * - the first fix always centers the camera;
 * - the preview (`followFix = true`) recenters on every new fix;
 * - the expanded map (`followFix = false`) keeps the user's pan/zoom and only recenters when the
 *   caller explicitly bumps the recenter key.
 */
object MapCameraPolicy {
    fun shouldCenter(
        hasCentered: Boolean,
        coordinateChanged: Boolean,
        followFix: Boolean,
        recenterRequested: Boolean
    ): Boolean = recenterRequested || !hasCentered || (followFix && coordinateChanged)
}
