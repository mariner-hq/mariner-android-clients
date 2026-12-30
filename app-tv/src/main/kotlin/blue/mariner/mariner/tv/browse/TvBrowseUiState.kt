package blue.mariner.mariner.tv.browse

import blue.mariner.mariner.tv.discovery.TvEntryUi

/** One library available from the server home feed. */
data class TvLibraryUi(
    val id: String,
    val name: String,
    val type: String,
    val typeLabel: String,
    val countLabel: String,
    val coverCandidates: List<String> = emptyList()
)

/** Loading, loaded or error state for the library list. */
sealed interface TvLibrariesState {
    data object Loading : TvLibrariesState

    data class Loaded(
        val libraries: List<TvLibraryUi>,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null
    ) : TvLibrariesState

    data class Error(val message: String) : TvLibrariesState
}

/** Loading, paged loaded or error state for one browsed library. */
sealed interface TvEntriesState {
    data object None : TvEntriesState

    data object Loading : TvEntriesState

    data class Loaded(
        val entries: List<TvEntryUi>,
        val total: Long,
        val nextOffset: Long,
        val hasMore: Boolean,
        val nextCursor: String? = null,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null
    ) : TvEntriesState

    data class Error(val message: String) : TvEntriesState
}

/** Immutable TV browse screen state covering both libraries and entries. */
data class TvBrowseUiState(
    val libraries: TvLibrariesState = TvLibrariesState.Loading,
    val selectedLibrary: TvLibraryUi? = null,
    val entries: TvEntriesState = TvEntriesState.None
)
