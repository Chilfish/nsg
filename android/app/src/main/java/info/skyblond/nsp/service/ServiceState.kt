package info.skyblond.nsp.service

import android.content.Context
import info.skyblond.nsp.R

sealed class ConnectionState {
    data object Idle : ConnectionState()
    /** Calm standby: the camera is off and we are watching for it to power on. */
    data object Waiting : ConnectionState()
    /** The camera is powered on but asleep (screen off, Bluetooth still advertising). */
    data object Standby : ConnectionState()
    data object Scanning : ConnectionState()
    data object Connecting : ConnectionState()
    /** Automatic reconnect to a saved camera (not a first-time pairing). */
    data object Reconnecting : ConnectionState()
    data object Discovering : ConnectionState()
    data object Pairing : ConnectionState()
    data object Bonding : ConnectionState()
    data object Ready : ConnectionState()
    data object Busy : ConnectionState()
    data class Error(
        val reason: String,
        val suggestBluetoothSettings: Boolean = false
    ) : ConnectionState()

    /** Human-friendly status line, used by the notification and as a fallback label. */
    fun label(context: Context): String = when (this) {
        is Idle -> context.getString(R.string.status_idle)
        is Waiting -> context.getString(R.string.status_waiting)
        is Standby -> context.getString(R.string.status_standby)
        is Scanning -> context.getString(R.string.status_scanning)
        is Connecting -> context.getString(R.string.status_connecting)
        is Reconnecting -> context.getString(R.string.status_reconnecting)
        is Discovering -> context.getString(R.string.status_discovering)
        is Pairing -> context.getString(R.string.status_pairing)
        is Bonding -> context.getString(R.string.status_bonding_confirm)
        is Ready -> context.getString(R.string.status_ready)
        is Busy -> context.getString(R.string.status_busy)
        is Error -> reason
    }

    val isConnected: Boolean
        get() = this is Ready || this is Busy

    val isInProgress: Boolean
        get() = this is Scanning || this is Connecting || this is Reconnecting ||
            this is Discovering || this is Pairing || this is Bonding

    /**
     * A camera session is active for location acquisition when the camera is connected
     * (Ready/Busy) or a connection attempt to a known camera is underway
     * (Connecting/Reconnecting/Bonding). Scanning, discovering and first-time pairing are
     * not active sessions; neither are idle/waiting/standby/error states.
     */
    val isCameraSessionActive: Boolean
        get() = this is Ready || this is Busy || this is Connecting ||
            this is Reconnecting || this is Bonding
}

/**
 * Lifecycle of the in-flight GEO write. "Sent" means the camera acknowledged the write,
 * not that the payload has been applied to a photo.
 */
sealed class LocationTransferState {
    data object Idle : LocationTransferState()
    data object Sending : LocationTransferState()
    data object Sent : LocationTransferState()
    data class Failed(val reason: String) : LocationTransferState()
}

/** Result of a GEO characteristic write reported by the BLE layer. */
sealed class GeoWriteResult {
    /** ATT acknowledgement: the camera accepted the payload. */
    data object Acknowledged : GeoWriteResult()

    /** The camera explicitly rejected the payload (ATT 0x80). */
    data class Rejected(val status: Int) : GeoWriteResult()

    /** The write failed without an explicit camera rejection. */
    data class Failed(val status: Int) : GeoWriteResult()
}

enum class ActivityKind { Connected, Disconnected, Location, Clock, Paired, Error, Info }

/** A friendly, user-facing key moment shown in the lightweight activity card on Home. */
data class ActivityEvent(
    val kind: ActivityKind,
    val text: String,
    val time: Long = System.currentTimeMillis()
)

data class GpsState(
    /** Current location acquisition and authorization status for the UI. */
    val status: LocationStatus = LocationStatus.Off,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    /** Altitude above sea level in meters; null when the fix has no valid vertical solution. */
    val altitudeMeters: Double? = null,
    val lastFixTime: Long? = null,
    /** Time of the last GEO write the camera acknowledged, used for throttling and "Last sent". */
    val lastSentTime: Long? = null,
    /** Progress of the latest GEO write for UI feedback. */
    val transferState: LocationTransferState = LocationTransferState.Idle,
    /** Number of GEO payloads accepted by the camera in this service lifetime. */
    val sentCount: Int = 0
)
