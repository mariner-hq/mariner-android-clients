package blue.mariner.mariner.favorites

import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryQueryUi
import blue.mariner.mariner.discovery.DiscoverySortDraft

/** Immutable favorites screen state with filter, sort, layout and item feedback. */
data class FavoritesUiState(
    val state: BrowseState = BrowseState.Loading,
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

internal fun BrowseState.Loaded.withoutFavorite(id: String): BrowseState.Loaded {
    val remaining = entries.filterNot { it.id == id }
    if (remaining.size == entries.size) return this
    val newTotal = (total - 1).coerceAtLeast(0)
    val next = (nextOffset - 1).coerceAtLeast(0)
    return copy(
        entries = remaining,
        total = newTotal,
        nextOffset = next,
        hasMore = nextCursor != null || next < newTotal,
        isRefreshing = false,
        isLoadingMore = false,
        loadMoreError = null
    )
}
