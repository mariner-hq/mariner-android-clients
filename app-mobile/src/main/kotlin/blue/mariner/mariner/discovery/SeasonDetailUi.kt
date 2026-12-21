package blue.mariner.mariner.discovery

/** One episode row in a season episode list. */
data class EpisodeUi(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val episodeNumber: Long? = null
)

/** Immutable season detail content mapped from the server contract. */
data class SeasonDetailUi(
    val id: String,
    val title: String,
    val overview: String? = null,
    val metadata: List<DetailMetadataUi> = emptyList(),
    val genres: List<String> = emptyList(),
    val cast: List<CreditUi> = emptyList(),
    val crew: List<CreditUi> = emptyList(),
    val trailers: List<TrailerUi> = emptyList()
)

/** Loading, loaded with paging or error state for season detail. */
sealed interface SeasonDetailState {
    data object Loading : SeasonDetailState

    data class Loaded(
        val detail: SeasonDetailUi,
        val episodes: List<EpisodeUi>,
        val total: Long,
        val nextOffset: Int,
        val hasMore: Boolean,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null
    ) : SeasonDetailState

    data class Error(val message: String) : SeasonDetailState
}

/** Immutable state for the season detail screen. */
data class SeasonDetailUiState(val state: SeasonDetailState = SeasonDetailState.Loading)
