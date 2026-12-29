package blue.mariner.mariner.discovery

/** One season row in a show detail response. */
data class SeasonUi(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val overview: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null
) {
    val artworkPath: String?
        get() = posterPath?.trim()?.takeIf(String::isNotEmpty)
            ?: backdropPath?.trim()?.takeIf(String::isNotEmpty)
}

/** Immutable show detail content mapped from the server contract. */
data class ShowDetailUi(
    val id: String,
    val title: String,
    val overview: String? = null,
    val hasArtwork: Boolean = false,
    val metadata: List<DetailMetadataUi> = emptyList(),
    val genres: List<String> = emptyList(),
    val cast: List<CreditUi> = emptyList(),
    val crew: List<CreditUi> = emptyList(),
    val companies: List<String> = emptyList(),
    val trailers: List<TrailerUi> = emptyList(),
    val seasons: List<SeasonUi> = emptyList(),
    val posterPath: String? = null,
    val backdropPath: String? = null
)

/** Loading, loaded or error state for show detail. */
sealed interface ShowDetailState {
    data object Loading : ShowDetailState

    data class Loaded(val detail: ShowDetailUi) : ShowDetailState

    data class Error(val message: String) : ShowDetailState
}

/** Immutable state for the show detail screen. */
data class ShowDetailUiState(val state: ShowDetailState = ShowDetailState.Loading)
