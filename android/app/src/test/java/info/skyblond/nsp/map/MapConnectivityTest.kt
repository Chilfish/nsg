package info.skyblond.nsp.map

import org.junit.Assert.assertEquals
import org.junit.Test

class MapConnectivityTest {

    @Test
    fun offlineTakesPrecedenceOverLoadingResult() {
        MapLoadingState.entries.forEach { loading ->
            assertEquals(
                MapConnectivityStatus.Offline,
                MapConnectivityStatus.resolve(networkAvailable = false, loadingState = loading)
            )
        }
    }

    @Test
    fun tileLoadFailureIsUnavailableEvenWhenNetworkPathLooksUsable() {
        assertEquals(
            MapConnectivityStatus.Unavailable,
            MapConnectivityStatus.resolve(networkAvailable = true, loadingState = MapLoadingState.Failed)
        )
        assertEquals(
            MapConnectivityStatus.Unavailable,
            MapConnectivityStatus.resolve(networkAvailable = null, loadingState = MapLoadingState.Failed)
        )
    }

    @Test
    fun unknownNetworkStateShowsChecking() {
        assertEquals(
            MapConnectivityStatus.Checking,
            MapConnectivityStatus.resolve(networkAvailable = null, loadingState = MapLoadingState.Loading)
        )
        assertEquals(
            MapConnectivityStatus.Checking,
            MapConnectivityStatus.resolve(networkAvailable = null, loadingState = MapLoadingState.Loaded)
        )
    }

    @Test
    fun loadingAndAvailableDistinguishTileProgress() {
        assertEquals(
            MapConnectivityStatus.Loading,
            MapConnectivityStatus.resolve(networkAvailable = true, loadingState = MapLoadingState.Loading)
        )
        assertEquals(
            MapConnectivityStatus.Available,
            MapConnectivityStatus.resolve(networkAvailable = true, loadingState = MapLoadingState.Loaded)
        )
    }

    @Test
    fun onlyOfflineAndUnavailableShowTheConnectivityBadge() {
        assertEquals(
            setOf(MapConnectivityStatus.Offline, MapConnectivityStatus.Unavailable),
            MapConnectivityStatus.entries.filter { it.showsBadge }.toSet()
        )
        assertEquals(false, MapConnectivityStatus.Checking.showsBadge)
        assertEquals(false, MapConnectivityStatus.Loading.showsBadge)
        assertEquals(false, MapConnectivityStatus.Available.showsBadge)
        assertEquals(true, MapConnectivityStatus.Offline.showsBadge)
        assertEquals(true, MapConnectivityStatus.Unavailable.showsBadge)
    }
}
