package info.skyblond.nsp.service

/** How the foreground notification presents the service. */
enum class ServiceNotificationMode {
    /** The notification describes the camera connection. */
    Camera,

    /** The notification describes GPS-only operation without a connected camera. */
    GpsOnly
}

/**
 * Pure rules for the independent GPS switch. Location acquisition follows the switch
 * regardless of the camera session; camera disconnects keep the service alive only while
 * GPS is on. Kept free of Android dependencies for unit testing.
 */
object GpsPolicy {

    /** Location updates run whenever the user's GPS switch is on. */
    fun shouldAcquireLocation(gpsEnabled: Boolean): Boolean = gpsEnabled

    /** GEO payloads are only written while the camera is connected and GPS is on. */
    fun canSendGeo(gpsEnabled: Boolean, state: ConnectionState): Boolean =
        gpsEnabled && state.isConnected

    /** After an explicit camera disconnect, the service stays alive for GPS or stops. */
    fun shouldStopServiceOnDisconnect(gpsEnabled: Boolean): Boolean = !gpsEnabled

    /**
     * Turning GPS off stops the service only when the user already disconnected the camera;
     * an active camera session or pairing flow keeps its own foreground service alive.
     */
    fun shouldStopServiceAfterGpsDisabled(
        gpsEnabled: Boolean,
        cameraActive: Boolean,
        userStopped: Boolean
    ): Boolean = !gpsEnabled && !cameraActive && userStopped

    /** GPS-only copy is used while GPS runs and no camera session is active or in progress. */
    fun notificationMode(gpsEnabled: Boolean, state: ConnectionState): ServiceNotificationMode = when {
        !gpsEnabled -> ServiceNotificationMode.Camera
        state is ConnectionState.Idle ||
            state is ConnectionState.Waiting ||
            state is ConnectionState.Standby -> ServiceNotificationMode.GpsOnly
        else -> ServiceNotificationMode.Camera
    }
}
