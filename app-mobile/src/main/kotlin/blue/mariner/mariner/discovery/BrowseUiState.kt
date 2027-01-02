package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.playback.MusicTrack

/** Loading, paged loaded or error state for libraries, favorites and person credits. */
sealed interface BrowseState {
    data object Loading : BrowseState

    data class Loaded(
        val entries: List<DiscoveryEntryUi>,
        val total: Long = entries.size.toLong(),
        val nextOffset: Long = entries.size.toLong(),
        val hasMore: Boolean = false,
        val offset: Long = 0,
        val nextCursor: String? = null,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null,
        val musicTracks: List<MusicTrack> = emptyList()
    ) : BrowseState

    data class Error(val message: String) : BrowseState
}

/** Immutable state for the browse screen, including filter, sort and layout. */
data class BrowseUiState(
    val libraryTitle: String = "",
    val typeLabel: String = "",
    val libraryType: String = "",
    val state: BrowseState = BrowseState.Loading,
    val query: DiscoveryQueryUi = DiscoveryQueryUi()
) {
    val hasActiveFilters: Boolean
        get() = query.hasActiveFilters
}
