package blue.mariner.mariner.discovery

/** One episode row in a season episode list. */
data class EpisodeUi(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val episodeNumber: Long? = null,
    val metadata: List<String> = emptyList(),
    val hasArtwork: Boolean = false,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val watchProgress: Float? = null,
    internal val pageOffset: Int = 0
) {
    val artworkPath: String?
        get() = backdropPath?.trim()?.takeIf(String::isNotEmpty)
            ?: posterPath?.trim()?.takeIf(String::isNotEmpty)
}

/** Immutable season detail content mapped from the server contract. */
data class SeasonDetailUi(
    val id: String,
    val title: String,
    val overview: String? = null,
    val hasArtwork: Boolean = false,
    val metadata: List<DetailMetadataUi> = emptyList(),
    val genres: List<String> = emptyList(),
    val cast: List<CreditUi> = emptyList(),
    val crew: List<CreditUi> = emptyList(),
    val trailers: List<TrailerUi> = emptyList(),
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val showTitle: String? = null,
    val seasonNumber: Long? = null,
    val year: Long? = null
)

/** Loading, loaded with paging or error state for season detail. */
sealed interface SeasonDetailState {
    data object Loading : SeasonDetailState

    data class Loaded(
        val detail: SeasonDetailUi,
        val episodes: List<EpisodeUi> = emptyList(),
        val total: Long = 0,
        val nextOffset: Int = 0,
        val hasMore: Boolean = false,
        val isLoadingEpisodes: Boolean = false,
        val episodesError: String? = null,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null
    ) : SeasonDetailState

    data class Error(val message: String) : SeasonDetailState
}

/** Immutable state for the season detail screen. */
data class SeasonDetailUiState(val state: SeasonDetailState = SeasonDetailState.Loading)
