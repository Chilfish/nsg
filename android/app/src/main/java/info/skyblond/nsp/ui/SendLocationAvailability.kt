package info.skyblond.nsp.ui

import info.skyblond.nsp.service.GpsState
import info.skyblond.nsp.service.LocationStatus
import info.skyblond.nsp.service.LocationTransferState

/** Why manual "Send now" cannot run right now; a null result means it is available. */
sealed class SendLocationBlockReason {
    data object NotConnected : SendLocationBlockReason()
    data object GpsOff : SendLocationBlockReason()
    data object Sending : SendLocationBlockReason()
    data object PausedAfterFailure : SendLocationBlockReason()

    /** [status] is the current location status, or null when a Ready state lacks usable coordinates. */
    data class LocationNotReady(val status: LocationStatus?) : SendLocationBlockReason()
}

/**
 * Decides whether the manual send action is enabled. Mirrors the service preconditions in
 * [info.skyblond.nsp.service.CameraConnectionService.sendGeoNow] so the UI never offers a
 * send that the service would refuse: connected camera, GPS switch on, and a usable fix.
 * A transfer paused after an acknowledgement failure also blocks sending until reconnection.
 */
fun sendLocationBlockReason(
    connected: Boolean,
    gpsEnabled: Boolean,
    gps: GpsState
): SendLocationBlockReason? {
    if (!connected) return SendLocationBlockReason.NotConnected
    if (!gpsEnabled) return SendLocationBlockReason.GpsOff
    val fixReady = gps.status == LocationStatus.Ready &&
        isValidLatitude(gps.latitude) &&
        isValidLongitude(gps.longitude) &&
        isValidAltitude(gps.altitudeMeters)
    if (!fixReady) {
        return SendLocationBlockReason.LocationNotReady(
            gps.status.takeIf { it != LocationStatus.Ready }
        )
    }
    return when (gps.transferState) {
        LocationTransferState.Sending -> SendLocationBlockReason.Sending
        is LocationTransferState.Failed -> SendLocationBlockReason.PausedAfterFailure
        LocationTransferState.Idle, LocationTransferState.Sent -> null
    }
}
