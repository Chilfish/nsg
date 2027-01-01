package info.skyblond.nsp.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsPolicyTest {

    private val activeSessionStates = listOf(
        ConnectionState.Connecting,
        ConnectionState.Reconnecting,
        ConnectionState.Bonding,
        ConnectionState.Ready,
        ConnectionState.Busy
    )

    private val inactiveStates = listOf(
        ConnectionState.Idle,
        ConnectionState.Waiting,
        ConnectionState.Standby,
        ConnectionState.Scanning,
        ConnectionState.Discovering,
        ConnectionState.Pairing,
        ConnectionState.Error("disconnected")
    )

    private val allStates = activeSessionStates + inactiveStates

    @Test
    fun cameraSessionIsActiveOnlyWhenConnectedOrActivelyConnecting() {
        activeSessionStates.forEach { state ->
            assertTrue("$state should be an active camera session", state.isCameraSessionActive)
        }
        inactiveStates.forEach { state ->
            assertFalse("$state should not be an active camera session", state.isCameraSessionActive)
        }
    }

    @Test
    fun gpsOffNeverAcquiresLocationAnywhere() {
        for (foreground in listOf(false, true)) {
            for (state in allStates) {
                assertFalse(
                    "foreground=$foreground state=$state",
                    GpsPolicy.shouldAcquireLocation(
                        gpsEnabled = false,
                        appInForeground = foreground,
                        state = state
                    )
                )
            }
        }
    }

    @Test
    fun backgroundAcquiresOnlyDuringActiveSessionOrAttempt() {
        for (state in allStates) {
            assertEquals(
                "state=$state",
                state in activeSessionStates,
                GpsPolicy.shouldAcquireLocation(
                    gpsEnabled = true,
                    appInForeground = false,
                    state = state
                )
            )
        }
    }

    @Test
    fun backgroundDoesNotAcquireForInactiveStatesEvenWithGpsOn() {
        for (state in inactiveStates) {
            assertFalse(
                "state=$state",
                GpsPolicy.shouldAcquireLocation(
                    gpsEnabled = true,
                    appInForeground = false,
                    state = state
                )
            )
        }
    }

    @Test
    fun foregroundAcquiresForEveryConnectionStateWhileGpsOn() {
        for (state in allStates) {
            assertTrue(
                "state=$state",
                GpsPolicy.shouldAcquireLocation(
                    gpsEnabled = true,
                    appInForeground = true,
                    state = state
                )
            )
        }
    }

    @Test
    fun backgroundCameraWakeSequenceStartsAcquisitionDuringAttempt() {
        // Watcher idle/asleep in the background keeps GPS paused.
        assertFalse(GpsPolicy.shouldAcquireLocation(true, false, ConnectionState.Idle))
        assertFalse(GpsPolicy.shouldAcquireLocation(true, false, ConnectionState.Waiting))
        assertFalse(GpsPolicy.shouldAcquireLocation(true, false, ConnectionState.Standby))
        // The camera powers on: the connection attempt resumes acquisition before the link is up.
        assertTrue(GpsPolicy.shouldAcquireLocation(true, false, ConnectionState.Connecting))
        assertTrue(GpsPolicy.shouldAcquireLocation(true, false, ConnectionState.Reconnecting))
        assertTrue(GpsPolicy.shouldAcquireLocation(true, false, ConnectionState.Bonding))
        // Connected keeps acquisition and keep-alive running.
        assertTrue(GpsPolicy.shouldAcquireLocation(true, false, ConnectionState.Ready))
        assertTrue(GpsPolicy.shouldAcquireLocation(true, false, ConnectionState.Busy))
        // Camera sleeps or the link drops: paused again in the background.
        assertFalse(GpsPolicy.shouldAcquireLocation(true, false, ConnectionState.Waiting))
        assertFalse(GpsPolicy.shouldAcquireLocation(true, false, ConnectionState.Standby))
        assertFalse(GpsPolicy.shouldAcquireLocation(true, false, ConnectionState.Error("lost")))
        // App moved to the foreground restarts acquisition while GPS is on.
        assertTrue(GpsPolicy.shouldAcquireLocation(true, true, ConnectionState.Waiting))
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
    fun notificationShowsGpsOnlyOnlyWhileAcquiringWithoutCamera() {
        // Foreground + no camera session: location is actually running, so GPS-only copy.
        for (state in listOf(
            ConnectionState.Idle,
            ConnectionState.Waiting,
            ConnectionState.Standby
        )) {
            assertEquals(
                ServiceNotificationMode.GpsOnly,
                GpsPolicy.notificationMode(
                    gpsEnabled = true,
                    appInForeground = true,
                    state = state
                )
            )
        }
        // Foreground but a camera session is active, in progress, or failed: camera copy.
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
                GpsPolicy.notificationMode(
                    gpsEnabled = true,
                    appInForeground = true,
                    state = state
                )
            )
        }
    }

    @Test
    fun backgroundNotificationUsesCameraWatcherCopyEvenWithGpsOn() {
        for (state in allStates) {
            assertEquals(
                "state=$state",
                ServiceNotificationMode.Camera,
                GpsPolicy.notificationMode(
                    gpsEnabled = true,
                    appInForeground = false,
                    state = state
                )
            )
        }
    }

    @Test
    fun notificationUsesCameraCopyWhenGpsIsOff() {
        for (foreground in listOf(false, true)) {
            for (state in allStates) {
                assertEquals(
                    "foreground=$foreground state=$state",
                    ServiceNotificationMode.Camera,
                    GpsPolicy.notificationMode(
                        gpsEnabled = false,
                        appInForeground = foreground,
                        state = state
                    )
                )
            }
        }
    }
}
