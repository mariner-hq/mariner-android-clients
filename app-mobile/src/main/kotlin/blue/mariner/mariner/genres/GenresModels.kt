package blue.mariner.mariner.genres

import blue.mariner.mariner.discovery.DiscoveryEntryUi

/** One localized genre row. */
data class GenreUi(
    val id: String,
    val label: String,
    val itemCount: Long,
    val itemCountLabel: String,
    val hasArtwork: Boolean = false,
    val imagePath: String? = null
)

/** Genres listing state. */
sealed interface GenresState {
    data object Loading : GenresState

    data class Error(val message: String) : GenresState

    data class Loaded(
        val genres: List<GenreUi> = emptyList(),
        val isRefreshing: Boolean = false,
        val refreshError: String? = null
    ) : GenresState
}

/** Immutable genres screen state. */
data class GenresUiState(val state: GenresState = GenresState.Loading)

/** Genre detail paging state. */
sealed interface GenreDetailState {
    data object Loading : GenreDetailState

    data class Error(val message: String) : GenreDetailState

    data class Loaded(
        val genre: GenreUi? = null,
        val entries: List<DiscoveryEntryUi> = emptyList(),
        val total: Long = 0,
        val nextOffset: Int = 0,
        val hasMore: Boolean = false,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null
    ) : GenreDetailState
}

/** Immutable genre detail screen state with route title fallback. */
data class GenreDetailUiState(
    val genreId: String = "",
    val title: String = "",
    val state: GenreDetailState = GenreDetailState.Loading
)
