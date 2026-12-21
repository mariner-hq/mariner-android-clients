package blue.mariner.mariner.discovery

/** One localized metadata label and value on a detail screen. */
data class DetailMetadataUi(val label: String, val value: String)

/** One localized credit row for cast or crew. */
data class CreditUi(val id: String, val name: String, val role: String?)

/** Read-only trailer metadata without playback or external navigation. */
data class TrailerUi(val name: String, val details: String?, val isOfficial: Boolean)

/** Immutable item detail content mapped from the server contract. */
data class ItemDetailUi(
    val id: String,
    val title: String,
    val overview: String? = null,
    val metadata: List<DetailMetadataUi> = emptyList(),
    val genres: List<String> = emptyList(),
    val cast: List<CreditUi> = emptyList(),
    val crew: List<CreditUi> = emptyList(),
    val companies: List<String> = emptyList(),
    val trailers: List<TrailerUi> = emptyList()
)

/** Loading, loaded or error state for item detail. */
sealed interface ItemDetailState {
    data object Loading : ItemDetailState

    data class Loaded(val detail: ItemDetailUi) : ItemDetailState

    data class Error(val message: String) : ItemDetailState
}

/** Immutable state for the item detail screen. */
data class ItemDetailUiState(val state: ItemDetailState = ItemDetailState.Loading)
