package info.skyblond.nsp.service

/**
 * Location acquisition and authorization diagnostics for the UI, separate from whether the
 * camera acknowledged a GEO write. Mirrors the iOS LocationStatus states.
 */
sealed class LocationStatus {
    data object Off : LocationStatus()
    /** GPS switch is on, but acquisition is deferred by policy (background, no camera session). */
    data object Paused : LocationStatus()
    data object Waiting : LocationStatus()
    data object ServicesDisabled : LocationStatus()
    data object AuthorizationDenied : LocationStatus()
    data object RequestingAuthorization : LocationStatus()
    /** Coarse-only permission: the system returns approximate locations. */
    data object AccuracyLimited : LocationStatus()
    data object Ready : LocationStatus()
    data class Rejected(val reason: LocationQuality.Rejection) : LocationStatus()
    data class Failed(val message: String) : LocationStatus()
}

/** Precision of the location permission held by the app. */
enum class LocationPermission {
    Denied,
    CoarseOnly,
    Precise;

    companion object {
        fun fromGrants(fineGranted: Boolean, coarseGranted: Boolean): LocationPermission = when {
            fineGranted -> Precise
            coarseGranted -> CoarseOnly
            else -> Denied
        }
    }
}

/** Location providers to register for the current permission precision and available providers. */
data class LocationProviderSelection(
    val requestGps: Boolean,
    val requestNetwork: Boolean
) {
    val isEmpty: Boolean
        get() = !requestGps && !requestNetwork
}

fun selectLocationProviders(
    permission: LocationPermission,
    hasGpsProvider: Boolean,
    hasNetworkProvider: Boolean
): LocationProviderSelection = when (permission) {
    LocationPermission.Denied -> LocationProviderSelection(requestGps = false, requestNetwork = false)
    // Android 12+ throws SecurityException when requesting GPS with coarse-only permission,
    // so approximate mode relies on the network provider.
    LocationPermission.CoarseOnly -> LocationProviderSelection(
        requestGps = false,
        requestNetwork = hasNetworkProvider
    )
    LocationPermission.Precise -> LocationProviderSelection(
        requestGps = hasGpsProvider,
        requestNetwork = hasNetworkProvider
    )
}

/**
 * Derives [LocationStatus] from tracking, permission precision, system location services and
 * fix quality. Kept free of Android dependencies so the transitions are unit-testable.
 */
class LocationStatusMachine {
    private var tracking = false
    private var paused = false
    private var permission = LocationPermission.Denied
    private var servicesEnabled = false
    private var requestingAuthorization = false
    private var rejection: LocationQuality.Rejection? = LocationQuality.Rejection.NoFix
    private var failure: String? = null

    val status: LocationStatus
        get() {
            val currentRejection = rejection
            val currentFailure = failure
            return when {
                paused -> LocationStatus.Paused
                !tracking -> LocationStatus.Off
                requestingAuthorization && permission == LocationPermission.Denied ->
                    LocationStatus.RequestingAuthorization
                permission == LocationPermission.Denied -> LocationStatus.AuthorizationDenied
                !servicesEnabled -> LocationStatus.ServicesDisabled
                permission == LocationPermission.CoarseOnly -> LocationStatus.AccuracyLimited
                currentFailure != null -> LocationStatus.Failed(currentFailure)
                currentRejection == null -> LocationStatus.Ready
                currentRejection == LocationQuality.Rejection.NoFix -> LocationStatus.Waiting
                else -> LocationStatus.Rejected(currentRejection)
            }
        }

    fun start(permission: LocationPermission, servicesEnabled: Boolean) {
        paused = false
        tracking = true
        this.permission = permission
        this.servicesEnabled = servicesEnabled
        requestingAuthorization = false
        rejection = LocationQuality.Rejection.NoFix
        failure = null
    }

    /** GPS switch is on, but acquisition is deferred by the acquisition policy. */
    fun pause() {
        paused = true
        tracking = false
        requestingAuthorization = false
    }

    fun stop() {
        paused = false
        tracking = false
        requestingAuthorization = false
        rejection = LocationQuality.Rejection.NoFix
        failure = null
    }

    fun updateEnvironment(permission: LocationPermission, servicesEnabled: Boolean) {
        this.permission = permission
        this.servicesEnabled = servicesEnabled
        if (permission != LocationPermission.Denied) requestingAuthorization = false
    }

    fun requestAuthorization() {
        if (permission == LocationPermission.Denied) requestingAuthorization = true
    }

    /** Records the quality check of the latest fix; null means the fix is usable. */
    fun onFixEvaluated(rejection: LocationQuality.Rejection?) {
        this.rejection = rejection
        if (rejection == null) failure = null
    }

    fun fail(message: String) {
        failure = message
    }
}
