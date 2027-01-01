package info.skyblond.nsp.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsPolicyTest {

    @Test
    fun enablingGpsAcquiresLocationWithoutCamera() {
        assertTrue(GpsPolicy.shouldAcquireLocation(true))
        assertFalse(GpsPolicy.canSendGeo(true, ConnectionState.Idle))
        assertFalse(GpsPolicy.canSendGeo(true, ConnectionState.Waiting))
        assertFalse(GpsPolicy.canSendGeo(true, ConnectionState.Standby))
    }

    @Test
    fun disablingGpsStopsAcquisition() {
        assertFalse(GpsPolicy.shouldAcquireLocation(false))
    }

    @Test
    fun disconnectKeepsServiceAliveWhileGpsIsOn() {
        assertFalse(GpsPolicy.shouldStopServiceOnDisconnect(true))
        assertTrue(GpsPolicy.shouldStopServiceOnDisconnect(false))
    }

    @Test
    fun disablingGpsStopsServiceOnlyWhenCameraIsDisconnectedAndStopped() {
        assertTrue(
            GpsPolicy.shouldStopServiceAfterGpsDisabled(
                gpsEnabled = false,
                cameraActive = false,
                userStopped = true
            )
        )
        assertFalse(
            GpsPolicy.shouldStopServiceAfterGpsDisabled(
                gpsEnabled = false,
                cameraActive = true,
                userStopped = true
            )
        )
        assertFalse(
            GpsPolicy.shouldStopServiceAfterGpsDisabled(
                gpsEnabled = false,
                cameraActive = false,
                userStopped = false
            )
        )
        assertFalse(
            GpsPolicy.shouldStopServiceAfterGpsDisabled(
                gpsEnabled = true,
                cameraActive = false,
                userStopped = true
            )
        )
    }

    @Test
    fun geoWritesRequireConnectedCameraAndGpsOn() {
        assertTrue(GpsPolicy.canSendGeo(true, ConnectionState.Ready))
        assertTrue(GpsPolicy.canSendGeo(true, ConnectionState.Busy))
        assertFalse(GpsPolicy.canSendGeo(false, ConnectionState.Ready))
        assertFalse(GpsPolicy.canSendGeo(false, ConnectionState.Busy))
        assertFalse(GpsPolicy.canSendGeo(true, ConnectionState.Error("disconnected")))
    }

    @Test
    fun notificationShowsGpsOnlyOperationWhenNoCameraSession() {
        for (state in listOf(
            ConnectionState.Idle,
            ConnectionState.Waiting,
            ConnectionState.Standby
        )) {
            assertEquals(
                ServiceNotificationMode.GpsOnly,
                GpsPolicy.notificationMode(gpsEnabled = true, state = state)
            )
        }
        for (state in listOf(
            ConnectionState.Ready,
            ConnectionState.Busy,
            ConnectionState.Connecting,
            ConnectionState.Reconnecting,
            ConnectionState.Scanning,
            ConnectionState.Discovering,
            ConnectionState.Pairing,
            ConnectionState.Bonding,
            ConnectionState.Error("disconnected")
        )) {
            assertEquals(
                ServiceNotificationMode.Camera,
                GpsPolicy.notificationMode(gpsEnabled = true, state = state)
            )
        }
    }

    @Test
    fun notificationUsesCameraCopyWhenGpsIsOff() {
        for (state in listOf(
            ConnectionState.Idle,
            ConnectionState.Waiting,
            ConnectionState.Standby,
            ConnectionState.Ready
        )) {
            assertEquals(
                ServiceNotificationMode.Camera,
                GpsPolicy.notificationMode(gpsEnabled = false, state = state)
            )
        }
    }
}
