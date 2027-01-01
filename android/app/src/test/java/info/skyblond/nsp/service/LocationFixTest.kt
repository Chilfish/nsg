package info.skyblond.nsp.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocationFixTest {

    @Test
    fun validVerticalSolutionKeepsAltitude() {
        assertEquals(
            12.0,
            LocationFix.altitudeMeters(
                hasAltitude = true,
                altitude = 12.0,
                hasVerticalAccuracy = true,
                verticalAccuracyMeters = 3f
            )
        )
    }

    @Test
    fun missingAltitudeOrVerticalAccuracyIsUnavailable() {
        assertNull(
            LocationFix.altitudeMeters(
                hasAltitude = false,
                altitude = 12.0,
                hasVerticalAccuracy = true,
                verticalAccuracyMeters = 3f
            )
        )
        assertNull(
            LocationFix.altitudeMeters(
                hasAltitude = true,
                altitude = 12.0,
                hasVerticalAccuracy = false,
                verticalAccuracyMeters = 3f
            )
        )
    }

    @Test
    fun nonFiniteOrNegativeVerticalAccuracyIsUnavailable() {
        val badAccuracies = listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f)
        badAccuracies.forEach { accuracy ->
            assertNull(
                LocationFix.altitudeMeters(
                    hasAltitude = true,
                    altitude = 12.0,
                    hasVerticalAccuracy = true,
                    verticalAccuracyMeters = accuracy
                )
            )
        }
    }

    @Test
    fun nonFiniteAltitudeIsUnavailable() {
        listOf(Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY).forEach { altitude ->
            assertNull(
                LocationFix.altitudeMeters(
                    hasAltitude = true,
                    altitude = altitude,
                    hasVerticalAccuracy = true,
                    verticalAccuracyMeters = 3f
                )
            )
        }
    }
}
