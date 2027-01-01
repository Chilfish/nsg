package info.skyblond.nsp.data

/**
 * How eagerly the app tracks the phone's location and pushes it to the camera while
 * connected. Exposed to the user in Settings so battery use and freshness are their call.
 */
enum class LocationRefreshMode(val storageValue: String) {
    /** Only on connect and every few minutes: minimal battery use. */
    POWER_SAVER("power_saver"),

    /** About once a minute or when you move noticeably. */
    BALANCED("balanced"),

    /** Frequent updates while shooting, when the camera is on and connected. */
    REALTIME("realtime");

    val gpsIntervalMs: Long
        get() = when (this) {
            POWER_SAVER -> 60_000L
            BALANCED -> 15_000L
            REALTIME -> 5_000L
        }

    val gpsMinDistanceM: Float
        get() = when (this) {
            POWER_SAVER -> 20f
            BALANCED -> 10f
            REALTIME -> 3f
        }

    /** Longest gap between two location pushes while connected. */
    val maxSendIntervalMs: Long
        get() = when (this) {
            POWER_SAVER -> 300_000L
            BALANCED -> 60_000L
            REALTIME -> 15_000L
        }

    /** Minimum movement before an early location push is sent. */
    val minSendDistanceM: Float
        get() = when (this) {
            POWER_SAVER -> 50f
            BALANCED -> 10f
            REALTIME -> 3f
        }

    /** How often the keep-alive loop checks whether a refresh is due. */
    val keepAliveIntervalMs: Long
        get() = when (this) {
            POWER_SAVER -> 300_000L
            BALANCED -> 60_000L
            REALTIME -> 30_000L
        }

    companion object {
        fun fromStorage(value: String?): LocationRefreshMode =
            entries.firstOrNull { it.storageValue == value } ?: BALANCED
    }
}
