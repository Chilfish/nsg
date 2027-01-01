package info.skyblond.nsp.data

/**
 * Maximum horizontal error accepted for a location fix sent to the camera. Mirrors the iOS
 * LocationAccuracy choices and is exposed in Settings.
 */
enum class LocationAccuracy(val meters: Int) {
    TEN(10),
    TWENTY(20),
    FIFTY(50),
    HUNDRED(100);

    companion object {
        val DEFAULT: LocationAccuracy = TWENTY

        fun fromMeters(value: Int?): LocationAccuracy =
            entries.firstOrNull { it.meters == value } ?: DEFAULT
    }
}
