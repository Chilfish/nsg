package info.skyblond.nsp.service

/**
 * Quality policy for location fixes written to the camera. Mirrors the iOS
 * LocationQuality checks so a manual send never pushes a missing, stale or
 * inaccurate fix to the camera.
 */
object LocationQuality {

    /** Fixes older than this are considered stale when sending manually. */
    const val MAX_FIX_AGE_MS: Long = 30_000L

    /** Allow a small clock skew for fixes timestamped slightly in the future. */
    const val MAX_FUTURE_SKEW_MS: Long = 5_000L

    /** Maximum horizontal accuracy accepted for a manual send, in meters. */
    const val MAX_ACCURACY_METERS: Float = 20f

    enum class Rejection {
        NoFix,
        InvalidCoordinates,
        Stale,
        AccuracyTooLow
    }

    /** Platform-independent view of a location fix so the policy is unit-testable. */
    data class Fix(
        val latitude: Double,
        val longitude: Double,
        val altitude: Double,
        val accuracyMeters: Float,
        val timestampMs: Long
    )

    /** Returns why [fix] cannot be sent, or null when it is usable. */
    fun rejection(fix: Fix?, nowMs: Long): Rejection? {
        if (fix == null) return Rejection.NoFix
        if (!fix.latitude.isFinite() || !fix.longitude.isFinite() ||
            fix.latitude !in -90.0..90.0 || fix.longitude !in -180.0..180.0
        ) {
            return Rejection.InvalidCoordinates
        }
        val ageMs = nowMs - fix.timestampMs
        if (ageMs < -MAX_FUTURE_SKEW_MS || ageMs > MAX_FIX_AGE_MS) return Rejection.Stale
        if (!fix.accuracyMeters.isFinite() || fix.accuracyMeters < 0f ||
            fix.accuracyMeters > MAX_ACCURACY_METERS
        ) {
            return Rejection.AccuracyTooLow
        }
        return null
    }

    fun isUsable(fix: Fix?, nowMs: Long): Boolean = rejection(fix, nowMs) == null
}
