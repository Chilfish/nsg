package info.skyblond.nsp.map

import info.skyblond.nsp.ble.GeoPayloadGenerator
import info.skyblond.nsp.location.GCJ02CoordinateConverter
import info.skyblond.nsp.ui.formatCoordinateDegrees
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapDisplayTest {

    private val shanghaiWgs84 = MapFix(latitude = 31.230416, longitude = 121.473701)

    @Test
    fun amapConvertsDisplayCoordinatesToGcj02UsingSharedConverter() {
        val converted = GCJ02CoordinateConverter.fromWgs84(
            shanghaiWgs84.latitude,
            shanghaiWgs84.longitude
        )
        assertNotNull(converted)

        val display = MapDisplayCoordinates.displayFix(shanghaiWgs84, MapSources.AMap)
        assertEquals(converted!!.latitude, display!!.latitude, 1e-12)
        assertEquals(converted.longitude, display.longitude, 1e-12)
        assertNotEquals(shanghaiWgs84.latitude, display.latitude)
        assertNotEquals(shanghaiWgs84.longitude, display.longitude)
    }

    @Test
    fun wgs84SourcesNeverAlterCoordinatesForDisplay() {
        val displayOpenFreeMap = MapDisplayCoordinates.displayFix(shanghaiWgs84, MapSources.OpenFreeMap)
        val displayGoogle = MapDisplayCoordinates.displayFix(shanghaiWgs84, MapSources.Google)
        assertEquals(shanghaiWgs84, displayOpenFreeMap)
        assertEquals(shanghaiWgs84, displayGoogle)

        // Only AMap is GCJ-02; all other built-in sources are WGS-84.
        MapSources.all.forEach { source ->
            val expected = if (source.coordinateSystem == MapCoordinateSystem.Gcj02) {
                GCJ02CoordinateConverter.fromWgs84(shanghaiWgs84.latitude, shanghaiWgs84.longitude)
                    ?.let { MapFix(it.latitude, it.longitude) }
            } else {
                shanghaiWgs84
            }
            assertEquals("source ${source.id}", expected, MapDisplayCoordinates.displayFix(shanghaiWgs84, source))
        }
    }

    @Test
    fun amapLeavesCoordinatesOutsideChinaUnchanged() {
        val london = MapFix(latitude = 51.5074, longitude = -0.1278)
        assertEquals(london, MapDisplayCoordinates.displayFix(london, MapSources.AMap))
        val newYork = MapFix(latitude = 40.7128, longitude = -74.0060)
        assertEquals(newYork, MapDisplayCoordinates.displayFix(newYork, MapSources.AMap))
    }

    @Test
    fun invalidOrMissingFixProducesNoDisplayCoordinate() {
        assertNull(MapDisplayCoordinates.displayFix(null, MapSources.AMap))
        assertNull(MapDisplayCoordinates.displayFix(MapFix(Double.NaN, 121.0), MapSources.OpenFreeMap))
        assertNull(MapDisplayCoordinates.displayFix(MapFix(91.0, 121.0), MapSources.Google))
        assertNull(MapFix.of(null, 121.0))
        assertNull(MapFix.of(Double.POSITIVE_INFINITY, 121.0))
    }

    @Test
    fun gcjDisplayCoordinateNeverLeaksIntoNumericUiOrGeoPayload() {
        val display = MapDisplayCoordinates.displayFix(shanghaiWgs84, MapSources.AMap)!!
        assertNotEquals(shanghaiWgs84.latitude, display.latitude)

        // Numeric UI reads the original WGS-84 fix, not the converted display coordinate.
        assertEquals("31.230416", formatCoordinateDegrees(shanghaiWgs84.latitude))
        assertEquals("121.473701", formatCoordinateDegrees(shanghaiWgs84.longitude))

        val timestamp = ZonedDateTime.of(2026, 7, 15, 12, 0, 0, 0, ZoneOffset.UTC)
        val payload = GeoPayloadGenerator.build(
            latitude = shanghaiWgs84.latitude,
            longitude = shanghaiWgs84.longitude,
            altitude = 10.0,
            timestamp = timestamp
        )
        val buffer = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(31, buffer.get(3).toInt()) // latitude degrees from WGS-84
        assertEquals(121, buffer.get(8).toInt()) // longitude degrees from WGS-84
        assertEquals("WGS-84", String(payload, 25, 6, Charsets.US_ASCII))

        // Sanity check: an accidental GCJ-02 payload would encode different sub-minute bytes.
        val wrongPayload = GeoPayloadGenerator.build(
            latitude = display.latitude,
            longitude = display.longitude,
            altitude = 10.0,
            timestamp = timestamp
        )
        assertTrue("a GCJ-02 coordinate would encode differently", !payload.copyOfRange(3, 10).contentEquals(wrongPayload.copyOfRange(3, 10)))
    }

    @Test
    fun zoomForSpanFitsRoughly800MetersAtCityScale() {
        val zoom = MapDisplayCoordinates.zoomForSpan(
            spanMeters = MapDisplayCoordinates.DEFAULT_SPAN_METERS,
            latitude = shanghaiWgs84.latitude,
            viewportWidthDp = 360.0
        )
        // At lat 31°, 360dp covers ~800m around zoom 15.
        assertTrue("unexpected zoom $zoom", zoom in 14.8..15.6)
        val wider = MapDisplayCoordinates.zoomForSpan(800.0, 31.23, 412.0)
        assertTrue("wider viewport zooms in", wider > zoom)
        val pole = MapDisplayCoordinates.zoomForSpan(800.0, 80.0, 360.0)
        assertTrue("higher latitude covers the same span at lower zoom", pole < zoom)
    }

    @Test
    fun zoomForSpanClampsToSourceRangeAndHandlesInvalidInputs() {
        assertEquals(1.5, MapDisplayCoordinates.zoomForSpan(0.0, 31.0, 360.0, minZoom = 1.5, maxZoom = 19.0), 0.0)
        assertEquals(2.0, MapDisplayCoordinates.zoomForSpan(1e9, 31.0, 360.0, minZoom = 2.0, maxZoom = 18.0), 0.0)
        assertEquals(18.0, MapDisplayCoordinates.zoomForSpan(0.001, 31.0, 360.0, minZoom = 2.0, maxZoom = 18.0), 0.0)
        // Missing/zero viewport width falls back to 360dp instead of producing NaN/infinity.
        val fallback = MapDisplayCoordinates.zoomForSpan(800.0, 31.0, 0.0)
        assertTrue(fallback.isFinite())
        assertEquals(
            MapDisplayCoordinates.zoomForSpan(800.0, 31.0, 360.0),
            fallback,
            1e-12
        )
    }

    @Test
    fun fallbackCenterAndZoomDependOnSourceRegion() {
        val amapCenter = MapDisplayCoordinates.fallbackCenter(MapSources.AMap)
        assertEquals(35.0, amapCenter.latitude, 0.0)
        assertEquals(105.0, amapCenter.longitude, 0.0)
        val worldCenter = MapDisplayCoordinates.fallbackCenter(MapSources.OpenFreeMap)
        assertEquals(worldCenter, MapDisplayCoordinates.fallbackCenter(MapSources.Google))
        assertTrue(MapDisplayCoordinates.fallbackZoom(MapSources.AMap) > MapDisplayCoordinates.fallbackZoom(MapSources.Google))
    }

    @Test
    fun cameraPolicyFollowsPreviewAndNeverFightsExpandedMap() {
        // First fix always centers, even on the expanded map.
        assertTrue(MapCameraPolicy.shouldCenter(hasCentered = false, coordinateChanged = true, followFix = false, recenterRequested = false))

        // Preview follows every new fix.
        assertTrue(MapCameraPolicy.shouldCenter(hasCentered = true, coordinateChanged = true, followFix = true, recenterRequested = false))
        // Preview does not move for an unchanged fix.
        assertEquals(false, MapCameraPolicy.shouldCenter(hasCentered = true, coordinateChanged = false, followFix = true, recenterRequested = false))

        // Expanded map keeps the user's pan/zoom when a new fix arrives...
        assertEquals(false, MapCameraPolicy.shouldCenter(hasCentered = true, coordinateChanged = true, followFix = false, recenterRequested = false))
        // ...unless the user explicitly requests a recenter.
        assertTrue(MapCameraPolicy.shouldCenter(hasCentered = true, coordinateChanged = false, followFix = false, recenterRequested = true))
    }
}
