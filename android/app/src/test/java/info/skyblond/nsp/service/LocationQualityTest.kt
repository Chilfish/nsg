package info.skyblond.nsp.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocationQualityTest {

    private val now = 1_800_000_000_000L

    private fun fix(
        latitude: Double = 31.2304,
        longitude: Double = 121.4737,
        altitude: Double = 12.0,
        accuracyMeters: Float = 8f,
        timestampMs: Long = now
    ) = LocationQuality.Fix(
        latitude = latitude,
        longitude = longitude,
        altitude = altitude,
        accuracyMeters = accuracyMeters,
        timestampMs = timestampMs
    )

    @Test
    fun missingFixIsRejectedAsNoFix() {
        assertEquals(LocationQuality.Rejection.NoFix, LocationQuality.rejection(null, now))
    }

    @Test
    fun freshAccurateFixIsUsable() {
        assertNull(LocationQuality.rejection(fix(), now))
    }

    @Test
    fun invalidCoordinatesAreRejected() {
        val invalids = listOf(
            fix(latitude = Double.NaN),
            fix(longitude = Double.POSITIVE_INFINITY),
            fix(latitude = 90.1),
            fix(longitude = -180.1)
        )
        invalids.forEach { candidate ->
            assertEquals(
                LocationQuality.Rejection.InvalidCoordinates,
                LocationQuality.rejection(candidate, now)
            )
        }
    }

    @Test
    fun staleFixIsRejected() {
        assertEquals(
            LocationQuality.Rejection.Stale,
            LocationQuality.rejection(fix(timestampMs = now - LocationQuality.MAX_FIX_AGE_MS - 1), now)
        )
        assertNull(
            LocationQuality.rejection(fix(timestampMs = now - LocationQuality.MAX_FIX_AGE_MS), now)
        )
    }

    @Test
    fun slightFutureClockSkewIsAllowedButLargeFutureJumpIsStale() {
        assertNull(
            LocationQuality.rejection(fix(timestampMs = now + LocationQuality.MAX_FUTURE_SKEW_MS), now)
        )
        assertEquals(
            LocationQuality.Rejection.Stale,
            LocationQuality.rejection(fix(timestampMs = now + LocationQuality.MAX_FUTURE_SKEW_MS + 1), now)
        )
    }

    @Test
    fun lowAccuracyIsRejected() {
        assertNull(
            LocationQuality.rejection(fix(accuracyMeters = LocationQuality.MAX_ACCURACY_METERS), now)
        )
        assertEquals(
            LocationQuality.Rejection.AccuracyTooLow,
            LocationQuality.rejection(fix(accuracyMeters = LocationQuality.MAX_ACCURACY_METERS + 0.1f), now)
        )
    }

    @Test
    fun nonFiniteOrNegativeAccuracyIsRejected() {
        val invalids = listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f)
        invalids.forEach { accuracy ->
            assertEquals(
                LocationQuality.Rejection.AccuracyTooLow,
                LocationQuality.rejection(fix(accuracyMeters = accuracy), now)
            )
        }
    }
}
