package info.skyblond.nsp.service

import info.skyblond.nsp.data.LocationAccuracy

/**
 * Quality policy for location fixes written to the camera. Continuous automatic sends
 * require a fresh, accurate fix; the first send of a new connection and explicit user
 * actions push the last known location. Fixes without a vertical solution use sea level.
 */
object LocationQuality {

    /** Fixes older than this are considered stale when sending. */
    const val MAX_FIX_AGE_MS: Long = 30_000L

    /** Allow a small clock skew for fixes timestamped slightly in the future. */
    const val MAX_FUTURE_SKEW_MS: Long = 5_000L

    /** Geographic range the GEO payload can encode, in meters above mean sea level. */
    const val MIN_ALTITUDE_METERS: Double = -65_535.0
    const val MAX_ALTITUDE_METERS: Double = 65_535.0

    sealed class Rejection {
        data object NoFix : Rejection()
        data object InvalidCoordinates : Rejection()
        data object Stale : Rejection()
        data class AccuracyTooLow(val maximumMeters: Int) : Rejection()
        data object Altitude : Rejection()
    }

    /**
     * Platform-independent view of a location fix so the policy is unit-testable. Altitude and
     * vertical accuracy are nullable because Android leaves them unset on fixes without a
     * vertical solution; such fixes are sent with sea-level altitude.
     */
    data class Fix(
        val latitude: Double,
        val longitude: Double,
        val altitudeMeters: Double?,
        val horizontalAccuracyMeters: Float,
        val verticalAccuracyMeters: Float?,
        val timestampMs: Long
    )

    /**
     * Returns why [fix] cannot be sent, or null when it is usable. [requireFresh] and
     * [checkAccuracy] are relaxed for the first send of a new connection and explicit user
     * actions: the last known location is pushed even when old or coarser than the configured
     * accuracy. Continuous automatic sends keep both checks. A missing altitude is accepted;
     * callers encode it as sea level.
     */
    fun rejection(
        fix: Fix?,
        nowMs: Long,
        maximumAccuracyMeters: Int = LocationAccuracy.DEFAULT.meters,
        requireFresh: Boolean = true,
        checkAccuracy: Boolean = true
    ): Rejection? {
        if (fix == null) return Rejection.NoFix
        if (!fix.latitude.isFinite() || !fix.longitude.isFinite() ||
            fix.latitude !in -90.0..90.0 || fix.longitude !in -180.0..180.0
        ) {
            return Rejection.InvalidCoordinates
        }
        val ageMs = nowMs - fix.timestampMs
        if (ageMs < -MAX_FUTURE_SKEW_MS) return Rejection.Stale
        if (requireFresh && ageMs > MAX_FIX_AGE_MS) return Rejection.Stale
        if (!fix.horizontalAccuracyMeters.isFinite() || fix.horizontalAccuracyMeters < 0f) {
            return Rejection.AccuracyTooLow(maximumAccuracyMeters)
        }
        if (checkAccuracy && fix.horizontalAccuracyMeters > maximumAccuracyMeters) {
            return Rejection.AccuracyTooLow(maximumAccuracyMeters)
        }
        val altitude = fix.altitudeMeters
        if (altitude != null) {
            val verticalAccuracy = fix.verticalAccuracyMeters
            if (!altitude.isFinite() || altitude < MIN_ALTITUDE_METERS || altitude > MAX_ALTITUDE_METERS ||
                verticalAccuracy == null || !verticalAccuracy.isFinite() || verticalAccuracy < 0f
            ) {
                return Rejection.Altitude
            }
        }
        return null
    }

    fun isUsable(
        fix: Fix?,
        nowMs: Long,
        maximumAccuracyMeters: Int = LocationAccuracy.DEFAULT.meters,
        requireFresh: Boolean = true,
        checkAccuracy: Boolean = true
    ): Boolean = rejection(fix, nowMs, maximumAccuracyMeters, requireFresh, checkAccuracy) == null

    /**
     * Picks the most accurate fix that passes the quality policy, matching the cached-fix
     * selection used when location tracking starts. Cached fixes are selected with
     * [requireFresh] and [checkAccuracy] false so a stationary phone keeps its last known
     * location for the next connection instead of waiting for a live update.
     */
    fun <T> selectBestUsable(
        candidates: List<T>,
        nowMs: Long,
        maximumAccuracyMeters: Int = LocationAccuracy.DEFAULT.meters,
        requireFresh: Boolean = true,
        checkAccuracy: Boolean = true,
        fixOf: (T) -> Fix
    ): T? = candidates
        .map { it to fixOf(it) }
        .filter { (_, fix) ->
            rejection(fix, nowMs, maximumAccuracyMeters, requireFresh, checkAccuracy) == null
        }
        .minByOrNull { (_, fix) -> fix.horizontalAccuracyMeters }
        ?.first
}
