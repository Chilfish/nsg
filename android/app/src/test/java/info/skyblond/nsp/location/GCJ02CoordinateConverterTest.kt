package info.skyblond.nsp.location

import info.skyblond.nsp.location.GCJ02CoordinateConverter.Coordinate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GCJ02CoordinateConverterTest {

    @Test
    fun conversionMatchesBeijingAndShanghaiReferences() {
        val samples = listOf(
            Triple(39.915, 116.404, Coordinate(39.91640428150164, 116.41024449916938)),
            Triple(31.230416, 121.473701, Coordinate(31.22847374224698, 121.47822405739267))
        )

        for ((latitude, longitude, expected) in samples) {
            val result = requireNotNull(GCJ02CoordinateConverter.fromWgs84(latitude, longitude))
            assertEquals(expected.latitude, result.latitude, 1e-9)
            assertEquals(expected.longitude, result.longitude, 1e-9)
        }
    }

    @Test
    fun conversionPreservesCoordinatesOutsideApplicableBounds() {
        val samples = listOf(
            Coordinate(latitude = 37.3349, longitude = -122.0090),
            Coordinate(latitude = 35.6586, longitude = 139.7454)
        )

        for (source in samples) {
            val result = requireNotNull(
                GCJ02CoordinateConverter.fromWgs84(source.latitude, source.longitude)
            )
            assertEquals(source.latitude, result.latitude, 0.0)
            assertEquals(source.longitude, result.longitude, 0.0)
        }
    }

    @Test
    fun conversionRejectsInvalidCoordinates() {
        val samples = listOf(
            Double.NaN to 121.0,
            31.0 to Double.POSITIVE_INFINITY,
            91.0 to 121.0,
            31.0 to 181.0
        )

        for ((latitude, longitude) in samples) {
            assertNull(GCJ02CoordinateConverter.fromWgs84(latitude, longitude))
        }
    }
}
