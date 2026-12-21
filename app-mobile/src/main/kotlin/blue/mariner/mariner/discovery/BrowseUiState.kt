package blue.mariner.mariner.discovery

/** Loading, paged loaded or error state for one library browse feed. */
sealed interface BrowseState {
    data object Loading : BrowseState

    data class Loaded(
        val entries: List<DiscoveryEntryUi>,
        val total: Long,
        val nextOffset: Long,
        val hasMore: Boolean,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null
    ) : BrowseState

    data class Error(val message: String) : BrowseState
}

/** Immutable state for the browse screen, including the library header labels. */
data class BrowseUiState(
    val libraryTitle: String = "",
    val typeLabel: String = "",
    val state: BrowseState = BrowseState.Loading
)
