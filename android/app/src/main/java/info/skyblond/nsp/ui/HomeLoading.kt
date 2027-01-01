package info.skyblond.nsp.ui

/** What Home should render while the first service snapshot is pending or after it is applied. */
enum class HomeContentPhase { Skeleton, Content }

/**
 * Cold-start gate for Home. The skeleton stays until the view model has copied the first service
 * snapshot into [MainViewModel.UiState]; once that flag is set it is never cleared, so unbinding
 * and rebinding the service on activity stop/start returns straight to content.
 */
object HomeLoadingPolicy {
    fun phase(initialLoadComplete: Boolean): HomeContentPhase =
        if (initialLoadComplete) HomeContentPhase.Content else HomeContentPhase.Skeleton
}
