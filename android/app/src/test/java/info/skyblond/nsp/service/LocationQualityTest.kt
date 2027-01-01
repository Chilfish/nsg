package info.skyblond.nsp.service

import info.skyblond.nsp.data.LocationAccuracy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocationQualityTest {

    private val now = 1_800_000_000_000L

    private fun fix(
        latitude: Double = 31.2304,
        longitude: Double = 121.4737,
        altitudeMeters: Double? = 12.0,
        horizontalAccuracyMeters: Float = 8f,
        verticalAccuracyMeters: Float? = 4f,
        timestampMs: Long = now
    ) = LocationQuality.Fix(
        latitude = latitude,
        longitude = longitude,
        altitudeMeters = altitudeMeters,
        horizontalAccuracyMeters = horizontalAccuracyMeters,
        verticalAccuracyMeters = verticalAccuracyMeters,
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
            fix(latitude = -90.1),
            fix(longitude = -180.1),
            fix(longitude = 180.1)
        )
        invalids.forEach { candidate ->
            assertEquals(
                LocationQuality.Rejection.InvalidCoordinates,
                LocationQuality.rejection(candidate, now)
            )
        }
    }

    @Test
    fun coordinateBoundariesAreAccepted() {
        listOf(
            fix(latitude = 90.0, longitude = 180.0),
            fix(latitude = -90.0, longitude = -180.0)
        ).forEach { candidate ->
            assertNull(LocationQuality.rejection(candidate, now))
        }
    }

    @Test
    fun fixAgeAcceptsFiveSecondsAheadThroughThirtySecondsOld() {
        assertNull(
            LocationQuality.rejection(
                fix(timestampMs = now + LocationQuality.MAX_FUTURE_SKEW_MS),
                now
            )
        )
        assertNull(
            LocationQuality.rejection(
                fix(timestampMs = now - LocationQuality.MAX_FIX_AGE_MS),
                now
            )
        )
        assertEquals(
            LocationQuality.Rejection.Stale,
            LocationQuality.rejection(
                fix(timestampMs = now + LocationQuality.MAX_FUTURE_SKEW_MS + 1),
                now
            )
        )
        assertEquals(
            LocationQuality.Rejection.Stale,
            LocationQuality.rejection(
                fix(timestampMs = now - LocationQuality.MAX_FIX_AGE_MS - 1),
                now
            )
        )
    }

    @Test
    fun staleFixIsAcceptedWhenFreshnessIsNotRequired() {
        val stale = fix(timestampMs = now - LocationQuality.MAX_FIX_AGE_MS - 1)
        assertEquals(LocationQuality.Rejection.Stale, LocationQuality.rejection(stale, now))
        assertNull(LocationQuality.rejection(stale, now, requireFresh = false))

        assertEquals(
            LocationQuality.Rejection.InvalidCoordinates,
            LocationQuality.rejection(fix(latitude = 90.1, timestampMs = 0L), now, requireFresh = false)
        )
        assertEquals(
            LocationQuality.Rejection.AccuracyTooLow(20),
            LocationQuality.rejection(
                fix(horizontalAccuracyMeters = 30f, timestampMs = 0L),
                now,
                requireFresh = false
            )
        )
        assertEquals(
            LocationQuality.Rejection.Altitude,
            LocationQuality.rejection(
                fix(altitudeMeters = 100_000.0, timestampMs = 0L),
                now,
                requireFresh = false
            )
        )
        assertNull(
            LocationQuality.rejection(
                fix(horizontalAccuracyMeters = 30f, timestampMs = 0L),
                now,
                requireFresh = false,
                checkAccuracy = false
            )
        )
        assertEquals(
            LocationQuality.Rejection.AccuracyTooLow(20),
            LocationQuality.rejection(
                fix(horizontalAccuracyMeters = Float.NaN, timestampMs = 0L),
                now,
                requireFresh = false,
                checkAccuracy = false
            )
        )
    }

    @Test
    fun horizontalAccuracyRespectsDefaultThreshold() {
        assertNull(LocationQuality.rejection(fix(horizontalAccuracyMeters = 0f), now))
        assertNull(
            LocationQuality.rejection(fix(horizontalAccuracyMeters = 20f), now)
        )
        assertEquals(
            LocationQuality.Rejection.AccuracyTooLow(20),
            LocationQuality.rejection(fix(horizontalAccuracyMeters = 20.1f), now)
        )
    }

    @Test
    fun nonFiniteOrNegativeAccuracyIsRejected() {
        val invalids = listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f)
        invalids.forEach { accuracy ->
            assertEquals(
                LocationQuality.Rejection.AccuracyTooLow(20),
                LocationQuality.rejection(fix(horizontalAccuracyMeters = accuracy), now)
            )
        }
    }

    @Test
    fun configuredThresholdAcceptsAtMostConfiguredMeters() {
        LocationAccuracy.entries.forEach { option ->
            assertNull(
                LocationQuality.rejection(
                    fix(horizontalAccuracyMeters = option.meters.toFloat()),
                    now,
                    option.meters
                )
            )
            assertEquals(
                LocationQuality.Rejection.AccuracyTooLow(option.meters),
                LocationQuality.rejection(
                    fix(horizontalAccuracyMeters = option.meters + 0.1f),
                    now,
                    option.meters
                )
            )
        }
    }

    @Test
    fun altitudeRequiresValidVerticalAccuracyAndEncodableRange() {
        listOf(
            fix(verticalAccuracyMeters = -1f),
            fix(verticalAccuracyMeters = Float.NaN),
            fix(verticalAccuracyMeters = Float.POSITIVE_INFINITY),
            fix(verticalAccuracyMeters = null),
            fix(altitudeMeters = 65536.0),
            fix(altitudeMeters = -65536.0),
            fix(altitudeMeters = Double.NaN),
            fix(altitudeMeters = Double.NEGATIVE_INFINITY)
        ).forEach { candidate ->
            assertEquals(
                LocationQuality.Rejection.Altitude,
                LocationQuality.rejection(candidate, now)
            )
        }
        assertNull(LocationQuality.rejection(fix(altitudeMeters = -65535.0), now))
        assertNull(LocationQuality.rejection(fix(altitudeMeters = 65535.0), now))
    }

    @Test
    fun missingAltitudeIsAcceptedAndEncodedAsSeaLevel() {
        assertNull(LocationQuality.rejection(fix(altitudeMeters = null), now))
        assertNull(LocationQuality.rejection(fix(altitudeMeters = null, verticalAccuracyMeters = null), now))
    }

    @Test
    fun selectionPicksMostAccurateUsableFix() {
        val staleAndPrecise = fix(
            horizontalAccuracyMeters = 1f,
            timestampMs = now - LocationQuality.MAX_FIX_AGE_MS - 1
        )
        val usablePrecise = fix(horizontalAccuracyMeters = 5f)
        val usableCoarse = fix(horizontalAccuracyMeters = 15f)
        val tooCoarse = fix(horizontalAccuracyMeters = 25f)

        assertEquals(
            usablePrecise,
            LocationQuality.selectBestUsable(
                listOf(usableCoarse, staleAndPrecise, tooCoarse, usablePrecise),
                now,
                20
            ) { it }
        )
        assertEquals(
            usableCoarse,
            LocationQuality.selectBestUsable(
                listOf(usableCoarse, tooCoarse, staleAndPrecise),
                now,
                20
            ) { it }
        )
        assertNull(
            LocationQuality.selectBestUsable(
                listOf(tooCoarse, staleAndPrecise),
                now,
                20
            ) { it }
        )
        assertEquals(
            staleAndPrecise,
            LocationQuality.selectBestUsable(
                listOf(usableCoarse, staleAndPrecise, tooCoarse),
                now,
                20,
                requireFresh = false
            ) { it }
        )
        assertEquals(
            usableCoarse,
            LocationQuality.selectBestUsable(
                listOf(tooCoarse, usableCoarse),
                now,
                20,
                requireFresh = false,
                checkAccuracy = false
            ) { it }
        )
    }
}
