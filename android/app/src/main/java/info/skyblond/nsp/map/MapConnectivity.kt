package info.skyblond.nsp.map

/** Tile loading state reported by the map engine. */
enum class MapLoadingState { Loading, Loaded, Failed }

/**
 * Map connectivity badge state, mirroring iOS `MapConnectivityStatus`. A usable network path alone
 * does not prove map tiles can load, so the loading result is tracked separately.
 */
enum class MapConnectivityStatus {
    Checking,
    Loading,
    Available,
    Offline,
    Unavailable;

    companion object {
        fun resolve(networkAvailable: Boolean?, loadingState: MapLoadingState): MapConnectivityStatus = when {
            networkAvailable == false -> Offline
            loadingState == MapLoadingState.Failed -> Unavailable
            networkAvailable == null -> Checking
            loadingState == MapLoadingState.Loaded -> Available
            else -> Loading
        }
    }
}
