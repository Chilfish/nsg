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

    /**
     * Only problem states surface a chip; checking, loading and a working map are silent so the
     * normal map stays free of redundant chrome.
     */
    val showsBadge: Boolean
        get() = this == Offline || this == Unavailable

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
