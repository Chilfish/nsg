package info.skyblond.nsp.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLoadingPolicyTest {

    @Test
    fun coldStartWithoutSnapshotShowsSkeleton() {
        assertEquals(HomeContentPhase.Skeleton, HomeLoadingPolicy.phase(initialLoadComplete = false))
        assertEquals(HomeContentPhase.Skeleton, HomeLoadingPolicy.phase(MainViewModel.UiState().initialLoadComplete))
    }

    @Test
    fun snapshotAppliedShowsContent() {
        assertEquals(HomeContentPhase.Content, HomeLoadingPolicy.phase(initialLoadComplete = true))
        assertEquals(
            HomeContentPhase.Content,
            HomeLoadingPolicy.phase(MainViewModel.UiState(initialLoadComplete = true).initialLoadComplete)
        )
    }

    @Test
    fun loadedStateStaysContentWhenServiceUnbindsAndRebinds() {
        val loaded = MainViewModel.UiState(serviceBound = true, initialLoadComplete = true)
        val unbound = loaded.copy(serviceBound = false)
        val rebound = unbound.copy(serviceBound = true)

        assertEquals(HomeContentPhase.Content, HomeLoadingPolicy.phase(unbound.initialLoadComplete))
        assertEquals(HomeContentPhase.Content, HomeLoadingPolicy.phase(rebound.initialLoadComplete))
    }
}
