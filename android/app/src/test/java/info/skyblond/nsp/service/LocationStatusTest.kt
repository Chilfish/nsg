package info.skyblond.nsp.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationStatusTest {

    private fun started(
        permission: LocationPermission = LocationPermission.Precise,
        servicesEnabled: Boolean = true
    ) = LocationStatusMachine().apply { start(permission, servicesEnabled) }

    @Test
    fun machineStartsOffAndReturnsToOffWhenTrackingStops() {
        val machine = LocationStatusMachine()
        assertEquals(LocationStatus.Off, machine.status)

        machine.start(LocationPermission.Precise, servicesEnabled = true)
        assertEquals(LocationStatus.Waiting, machine.status)

        machine.stop()
        assertEquals(LocationStatus.Off, machine.status)
    }

    @Test
    fun preciseTrackingWaitsThenBecomesReadyWithUsableFix() {
        val machine = started()

        assertEquals(LocationStatus.Waiting, machine.status)

        machine.onFixEvaluated(null)
        assertEquals(LocationStatus.Ready, machine.status)
    }

    @Test
    fun rejectedFixCarriesItsReasonAndRecoversWhenFixIsUsable() {
        val machine = started()

        machine.onFixEvaluated(LocationQuality.Rejection.InvalidCoordinates)
        assertEquals(LocationStatus.Rejected(LocationQuality.Rejection.InvalidCoordinates), machine.status)

        machine.onFixEvaluated(LocationQuality.Rejection.Stale)
        assertEquals(LocationStatus.Rejected(LocationQuality.Rejection.Stale), machine.status)

        machine.onFixEvaluated(LocationQuality.Rejection.AccuracyTooLow(20))
        assertEquals(
            LocationStatus.Rejected(LocationQuality.Rejection.AccuracyTooLow(20)),
            machine.status
        )

        machine.onFixEvaluated(LocationQuality.Rejection.AccuracyTooLow(50))
        assertEquals(
            LocationStatus.Rejected(LocationQuality.Rejection.AccuracyTooLow(50)),
            machine.status
        )

        machine.onFixEvaluated(LocationQuality.Rejection.Altitude)
        assertEquals(LocationStatus.Rejected(LocationQuality.Rejection.Altitude), machine.status)

        machine.onFixEvaluated(null)
        assertEquals(LocationStatus.Ready, machine.status)
    }

    @Test
    fun missingFixIsWaitingRatherThanRejected() {
        val machine = started()

        machine.onFixEvaluated(null)
        assertEquals(LocationStatus.Ready, machine.status)

        machine.onFixEvaluated(LocationQuality.Rejection.NoFix)
        assertEquals(LocationStatus.Waiting, machine.status)
    }

    @Test
    fun coarsePermissionReportsAccuracyLimitedEvenWithUsableFix() {
        val machine = started(permission = LocationPermission.CoarseOnly)

        assertEquals(LocationStatus.AccuracyLimited, machine.status)

        machine.onFixEvaluated(null)
        assertEquals(LocationStatus.AccuracyLimited, machine.status)

        machine.updateEnvironment(LocationPermission.Precise, servicesEnabled = true)
        assertEquals(LocationStatus.Ready, machine.status)
    }

    @Test
    fun deniedPermissionRequestsAuthorizationAndResolvesWhenGranted() {
        val machine = started(permission = LocationPermission.Denied)

        assertEquals(LocationStatus.AuthorizationDenied, machine.status)

        machine.requestAuthorization()
        assertEquals(LocationStatus.RequestingAuthorization, machine.status)

        machine.updateEnvironment(LocationPermission.Precise, servicesEnabled = true)
        assertEquals(LocationStatus.Waiting, machine.status)
    }

    @Test
    fun authorizationRequestIsIgnoredWhenPermissionIsAlreadyGranted() {
        val machine = started(permission = LocationPermission.Precise)

        machine.requestAuthorization()
        assertEquals(LocationStatus.Waiting, machine.status)
    }

    @Test
    fun disabledLocationServicesReportServicesDisabled() {
        val machine = started(servicesEnabled = false)

        assertEquals(LocationStatus.ServicesDisabled, machine.status)

        machine.onFixEvaluated(null)
        assertEquals(LocationStatus.ServicesDisabled, machine.status)

        machine.updateEnvironment(LocationPermission.Precise, servicesEnabled = true)
        assertEquals(LocationStatus.Ready, machine.status)

        machine.onFixEvaluated(LocationQuality.Rejection.NoFix)
        assertEquals(LocationStatus.Waiting, machine.status)
    }

    @Test
    fun permissionProblemsTakePrecedenceOverFixAndServiceState() {
        val denied = started(permission = LocationPermission.Denied, servicesEnabled = false)
        denied.onFixEvaluated(LocationQuality.Rejection.Stale)
        assertEquals(LocationStatus.AuthorizationDenied, denied.status)

        val coarse = started(permission = LocationPermission.CoarseOnly, servicesEnabled = false)
        assertEquals(LocationStatus.ServicesDisabled, coarse.status)
    }

    @Test
    fun failureReportsMessageUntilAUsableFixArrives() {
        val machine = started()

        machine.fail("No location source available")
        assertEquals(LocationStatus.Failed("No location source available"), machine.status)

        machine.onFixEvaluated(null)
        assertEquals(LocationStatus.Ready, machine.status)
    }

    @Test
    fun startClearsPreviousFailureAndRejection() {
        val machine = started()
        machine.fail("Location failed")
        machine.onFixEvaluated(LocationQuality.Rejection.Stale)

        machine.start(LocationPermission.Precise, servicesEnabled = true)
        assertEquals(LocationStatus.Waiting, machine.status)
    }

    @Test
    fun pauseDefersAcquisitionWithoutLookingLikeOffAndResumesOnStart() {
        val machine = started()
        machine.onFixEvaluated(null)
        assertEquals(LocationStatus.Ready, machine.status)

        machine.pause()
        assertEquals(LocationStatus.Paused, machine.status)

        machine.start(LocationPermission.Precise, servicesEnabled = true)
        assertEquals(LocationStatus.Waiting, machine.status)

        machine.onFixEvaluated(null)
        assertEquals(LocationStatus.Ready, machine.status)
    }

    @Test
    fun pauseCanApplyBeforeTrackingEverStarted() {
        val machine = LocationStatusMachine()
        assertEquals(LocationStatus.Off, machine.status)

        machine.pause()
        assertEquals(LocationStatus.Paused, machine.status)

        machine.stop()
        assertEquals(LocationStatus.Off, machine.status)
    }

    @Test
    fun pauseTakesPrecedenceOverEnvironmentAndFailureUntilRestarted() {
        val machine = started(permission = LocationPermission.Denied, servicesEnabled = false)
        machine.fail("Location failed")
        machine.pause()

        assertEquals(LocationStatus.Paused, machine.status)

        machine.updateEnvironment(LocationPermission.Precise, servicesEnabled = true)
        assertEquals(LocationStatus.Paused, machine.status)

        machine.start(LocationPermission.Precise, servicesEnabled = true)
        assertEquals(LocationStatus.Waiting, machine.status)
    }

    @Test
    fun stopClearsPausedBackToOff() {
        val machine = started()
        machine.pause()
        assertEquals(LocationStatus.Paused, machine.status)

        machine.stop()
        assertEquals(LocationStatus.Off, machine.status)
    }

    @Test
    fun permissionPrecisionComesFromFineAndCoarseGrants() {
        assertEquals(
            LocationPermission.Precise,
            LocationPermission.fromGrants(fineGranted = true, coarseGranted = true)
        )
        assertEquals(
            LocationPermission.Precise,
            LocationPermission.fromGrants(fineGranted = true, coarseGranted = false)
        )
        assertEquals(
            LocationPermission.CoarseOnly,
            LocationPermission.fromGrants(fineGranted = false, coarseGranted = true)
        )
        assertEquals(
            LocationPermission.Denied,
            LocationPermission.fromGrants(fineGranted = false, coarseGranted = false)
        )
    }

    @Test
    fun coarseOnlyPermissionSkipsGpsProviderAndRequestsNetwork() {
        val both = selectLocationProviders(
            permission = LocationPermission.CoarseOnly,
            hasGpsProvider = true,
            hasNetworkProvider = true
        )
        assertFalse(both.requestGps)
        assertTrue(both.requestNetwork)
        assertFalse(both.isEmpty)

        val networkOnly = selectLocationProviders(
            permission = LocationPermission.CoarseOnly,
            hasGpsProvider = false,
            hasNetworkProvider = true
        )
        assertFalse(networkOnly.requestGps)
        assertTrue(networkOnly.requestNetwork)
    }

    @Test
    fun coarseOnlyPermissionWithoutNetworkHasNoRequestableProvider() {
        val gpsOnly = selectLocationProviders(
            permission = LocationPermission.CoarseOnly,
            hasGpsProvider = true,
            hasNetworkProvider = false
        )
        assertFalse(gpsOnly.requestGps)
        assertFalse(gpsOnly.requestNetwork)
        assertTrue(gpsOnly.isEmpty)
    }

    @Test
    fun providerSelectionFollowsPermissionPrecision() {
        val precise = selectLocationProviders(
            permission = LocationPermission.Precise,
            hasGpsProvider = true,
            hasNetworkProvider = true
        )
        assertTrue(precise.requestGps)
        assertTrue(precise.requestNetwork)

        val preciseGpsOnly = selectLocationProviders(
            permission = LocationPermission.Precise,
            hasGpsProvider = true,
            hasNetworkProvider = false
        )
        assertTrue(preciseGpsOnly.requestGps)
        assertFalse(preciseGpsOnly.requestNetwork)

        val denied = selectLocationProviders(
            permission = LocationPermission.Denied,
            hasGpsProvider = true,
            hasNetworkProvider = true
        )
        assertFalse(denied.requestGps)
        assertFalse(denied.requestNetwork)
        assertTrue(denied.isEmpty)
    }
}
