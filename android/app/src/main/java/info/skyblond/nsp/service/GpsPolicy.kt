package info.skyblond.nsp.service

/** How the foreground notification presents the service. */
enum class ServiceNotificationMode {
    /** The notification describes the camera connection. */
    Camera,

    /** The notification describes GPS-only operation without a connected camera. */
    GpsOnly
}

/**
 * Pure rules for the independent GPS switch and location acquisition policy. Location
 * acquisition is opt-in twice: the user's GPS switch must be on, and either the app is in the
 * foreground or a camera session is active (connected or actively connecting). Background with
 * no active camera session pauses acquisition to save battery. Kept free of Android
 * dependencies for unit testing.
 */
object GpsPolicy {

    /**
     * Location updates run only while GPS is on and either the app is in the foreground (live
     * map/status) or a camera session is active or actively connecting.
     */
    fun shouldAcquireLocation(
        gpsEnabled: Boolean,
        appInForeground: Boolean,
        state: ConnectionState
    ): Boolean = gpsEnabled && (appInForeground || state.isCameraSessionActive)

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

    /**
     * The GPS-only copy is used only while location is actually acquiring without a camera
     * session to describe. In the background with no camera, acquisition is paused and the
     * camera/watcher notification is shown instead.
     */
    fun notificationMode(
        gpsEnabled: Boolean,
        appInForeground: Boolean,
        state: ConnectionState
    ): ServiceNotificationMode = when {
        !shouldAcquireLocation(gpsEnabled, appInForeground, state) -> ServiceNotificationMode.Camera
        state is ConnectionState.Idle ||
            state is ConnectionState.Waiting ||
            state is ConnectionState.Standby -> ServiceNotificationMode.GpsOnly
        else -> ServiceNotificationMode.Camera
    }
}
