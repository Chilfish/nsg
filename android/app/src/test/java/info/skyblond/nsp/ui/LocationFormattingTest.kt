package info.skyblond.nsp.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationFormattingTest {

    @Test
    fun coordinateDegreesUseSixDecimalsAndLocaleIndependentPoint() {
        assertEquals("31.230416", formatCoordinateDegrees(31.230416))
        assertEquals("121.473701", formatCoordinateDegrees(-121.473701))
        assertEquals("0.000000", formatCoordinateDegrees(0.0))
    }

    @Test
    fun coordinateRangesRejectMissingAndOutOfRangeValues() {
        assertTrue(isValidLatitude(31.230416))
        assertTrue(isValidLatitude(-90.0))
        assertTrue(isValidLatitude(90.0))
        assertFalse(isValidLatitude(null))
        assertFalse(isValidLatitude(Double.NaN))
        assertFalse(isValidLatitude(90.1))

        assertTrue(isValidLongitude(121.473701))
        assertTrue(isValidLongitude(-180.0))
        assertTrue(isValidLongitude(180.0))
        assertFalse(isValidLongitude(null))
        assertFalse(isValidLongitude(Double.POSITIVE_INFINITY))
        assertFalse(isValidLongitude(-180.1))
    }

    @Test
    fun accuracyAndAltitudeRequireFiniteUsableValues() {
        assertTrue(isValidAccuracy(8f))
        assertTrue(isValidAccuracy(0f))
        assertFalse(isValidAccuracy(null))
        assertFalse(isValidAccuracy(-1f))
        assertFalse(isValidAccuracy(Float.NaN))
        assertFalse(isValidAccuracy(Float.POSITIVE_INFINITY))

        assertTrue(isValidAltitude(12.0))
        assertTrue(isValidAltitude(-3.5))
        assertFalse(isValidAltitude(null))
        assertFalse(isValidAltitude(Double.NaN))
        assertFalse(isValidAltitude(Double.POSITIVE_INFINITY))
    }
}
