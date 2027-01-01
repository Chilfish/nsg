package info.skyblond.nsp.service

/**
 * Platform-independent helpers for showing location fix fields. Kept free of Android
 * dependencies so the validity rules are unit-testable.
 */
object LocationFix {

    /**
     * Altitude shown to the user, or null when the fix has no valid vertical solution.
     * Mirrors iOS: the altitude must be finite and come with a finite, non-negative vertical
     * accuracy; Android reports missing vertical accuracy for fixes without one.
     */
    fun altitudeMeters(
        hasAltitude: Boolean,
        altitude: Double,
        hasVerticalAccuracy: Boolean,
        verticalAccuracyMeters: Float
    ): Double? {
        if (!hasAltitude || !altitude.isFinite()) return null
        if (!hasVerticalAccuracy || !verticalAccuracyMeters.isFinite() || verticalAccuracyMeters < 0f) {
            return null
        }
        return altitude
    }
}
