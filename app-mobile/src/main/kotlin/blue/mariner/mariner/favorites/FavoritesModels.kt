package blue.mariner.mariner.favorites

import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryQueryUi
import blue.mariner.mariner.discovery.DiscoverySortDraft

/** Paged favorites list state. */
sealed interface FavoritesState {
    data object Loading : FavoritesState

    data class Error(val message: String) : FavoritesState

    data class Loaded(
        val entries: List<DiscoveryEntryUi> = emptyList(),
        val total: Long = 0,
        val nextOffset: Int = 0,
        val hasMore: Boolean = false,
        val offset: Long = 0,
        val nextCursor: String? = null,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null
    ) : FavoritesState
}

/** Immutable favorites screen state with filter, sort, layout and item feedback. */
data class FavoritesUiState(
    val state: FavoritesState = FavoritesState.Loading,
    val busyItemIds: Set<String> = emptySet(),
    val itemErrors: Map<String, String> = emptyMap(),
    val query: DiscoveryQueryUi = DiscoveryQueryUi(
        sort = DiscoverySortDraft.addedDesc(),
        layout = DiscoveryLayout.List
    )
) {
    val hasActiveFilters: Boolean
        get() = query.hasActiveFilters
}
