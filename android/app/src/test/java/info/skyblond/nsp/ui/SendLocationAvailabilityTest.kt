package info.skyblond.nsp.ui

import info.skyblond.nsp.service.GpsState
import info.skyblond.nsp.service.LocationStatus
import info.skyblond.nsp.service.LocationTransferState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SendLocationAvailabilityTest {

    private val usableGps = GpsState(
        status = LocationStatus.Ready,
        latitude = 31.230416,
        longitude = 121.473701,
        accuracyMeters = 8f,
        altitudeMeters = 12.0,
        lastSentTime = 1_767_000_000_000L
    )

    @Test
    fun availableWhenConnectedGpsOnAndFixUsable() {
        assertNull(sendLocationBlockReason(true, gpsEnabled = true, usableGps))
    }

    @Test
    fun blockedWhenCameraNotConnected() {
        assertEquals(
            SendLocationBlockReason.NotConnected,
            sendLocationBlockReason(false, gpsEnabled = true, usableGps)
        )
    }

    @Test
    fun blockedWhenGpsSwitchIsOff() {
        assertEquals(
            SendLocationBlockReason.GpsOff,
            sendLocationBlockReason(true, gpsEnabled = false, usableGps)
        )
    }

    @Test
    fun blockedForNonReadyLocationStatus() {
        listOf(
            LocationStatus.Paused,
            LocationStatus.Waiting,
            LocationStatus.ServicesDisabled,
            LocationStatus.AuthorizationDenied,
            LocationStatus.RequestingAuthorization,
            LocationStatus.AccuracyLimited,
            LocationStatus.Rejected(info.skyblond.nsp.service.LocationQuality.Rejection.Stale),
            LocationStatus.Failed("no provider")
        ).forEach { status ->
            assertEquals(
                SendLocationBlockReason.LocationNotReady(status),
                sendLocationBlockReason(true, gpsEnabled = true, usableGps.copy(status = status))
            )
        }
    }

    @Test
    fun blockedWhenReadyStateLacksUsableCoordinates() {
        assertEquals(
            SendLocationBlockReason.LocationNotReady(null),
            sendLocationBlockReason(true, true, usableGps.copy(latitude = null))
        )
        assertEquals(
            SendLocationBlockReason.LocationNotReady(null),
            sendLocationBlockReason(true, true, usableGps.copy(longitude = 181.0))
        )
    }

    @Test
    fun availableWhenReadyStateLacksAltitude() {
        assertNull(sendLocationBlockReason(true, true, usableGps.copy(altitudeMeters = null)))
    }

    @Test
    fun blockedWhileSending() {
        assertEquals(
            SendLocationBlockReason.Sending,
            sendLocationBlockReason(
                true,
                true,
                usableGps.copy(transferState = LocationTransferState.Sending)
            )
        )
    }

    @Test
    fun blockedAfterFailedTransferUntilReconnect() {
        assertEquals(
            SendLocationBlockReason.PausedAfterFailure,
            sendLocationBlockReason(
                true,
                true,
                usableGps.copy(transferState = LocationTransferState.Failed("timed out"))
            )
        )
    }

    @Test
    fun sentAndIdleStatesDoNotBlockSending() {
        assertNull(
            sendLocationBlockReason(
                true,
                true,
                usableGps.copy(transferState = LocationTransferState.Sent)
            )
        )
        assertNull(
            sendLocationBlockReason(
                true,
                true,
                usableGps.copy(transferState = LocationTransferState.Idle)
            )
        )
    }
}
