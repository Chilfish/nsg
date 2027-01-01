package info.skyblond.nsp.service

import info.skyblond.nsp.data.LocationAccuracy

/**
 * Quality policy for location fixes written to the camera. Mirrors the iOS
 * LocationQuality checks so automatic, cached and manual sends never push missing, stale,
 * inaccurate or unencodable fixes to the camera.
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
     * vertical solution; iOS reports the same condition as a negative vertical accuracy and
     * rejects it.
     */
    data class Fix(
        val latitude: Double,
        val longitude: Double,
        val altitudeMeters: Double?,
        val horizontalAccuracyMeters: Float,
        val verticalAccuracyMeters: Float?,
        val timestampMs: Long
    )

    /** Returns why [fix] cannot be sent, or null when it is usable. */
    fun rejection(
        fix: Fix?,
        nowMs: Long,
        maximumAccuracyMeters: Int = LocationAccuracy.DEFAULT.meters
    ): Rejection? {
        if (fix == null) return Rejection.NoFix
        if (!fix.latitude.isFinite() || !fix.longitude.isFinite() ||
            fix.latitude !in -90.0..90.0 || fix.longitude !in -180.0..180.0
        ) {
            return Rejection.InvalidCoordinates
        }
        val ageMs = nowMs - fix.timestampMs
        if (ageMs < -MAX_FUTURE_SKEW_MS || ageMs > MAX_FIX_AGE_MS) return Rejection.Stale
        if (!fix.horizontalAccuracyMeters.isFinite() || fix.horizontalAccuracyMeters < 0f ||
            fix.horizontalAccuracyMeters > maximumAccuracyMeters
        ) {
            return Rejection.AccuracyTooLow(maximumAccuracyMeters)
        }
        val altitude = fix.altitudeMeters
        val verticalAccuracy = fix.verticalAccuracyMeters
        if (verticalAccuracy == null || !verticalAccuracy.isFinite() || verticalAccuracy < 0f ||
            altitude == null || !altitude.isFinite() ||
            altitude < MIN_ALTITUDE_METERS || altitude > MAX_ALTITUDE_METERS
        ) {
            return Rejection.Altitude
        }
        return null
    }

    fun isUsable(
        fix: Fix?,
        nowMs: Long,
        maximumAccuracyMeters: Int = LocationAccuracy.DEFAULT.meters
    ): Boolean = rejection(fix, nowMs, maximumAccuracyMeters) == null

    /**
     * Picks the most accurate fix that passes the quality policy, matching the cached-fix
     * selection used when location tracking starts.
     */
    fun <T> selectBestUsable(
        candidates: List<T>,
        nowMs: Long,
        maximumAccuracyMeters: Int = LocationAccuracy.DEFAULT.meters,
        fixOf: (T) -> Fix
    ): T? = candidates
        .map { it to fixOf(it) }
        .filter { (_, fix) -> rejection(fix, nowMs, maximumAccuracyMeters) == null }
        .minByOrNull { (_, fix) -> fix.horizontalAccuracyMeters }
        ?.first
}
