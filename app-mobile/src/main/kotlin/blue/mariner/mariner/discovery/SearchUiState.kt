package blue.mariner.mariner.discovery

/** Read-only person search result. */
data class PersonUi(
    val id: String,
    val name: String,
    val subtitle: String? = null,
    val headshotPath: String? = null
)

/** Result phase of a search submission, carrying the submitted query. */
sealed interface SearchResultState {
    data object Idle : SearchResultState

    data class Loading(val query: String) : SearchResultState

    data class Success(
        val query: String = "",
        val items: List<DiscoveryEntryUi> = emptyList(),
        val people: List<PersonUi> = emptyList(),
        val suggestion: String? = null,
        val total: Long = 0,
        val nextOffset: Int = 0,
        val hasMore: Boolean = false,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null
    ) : SearchResultState

    data class Error(val query: String = "", val message: String) : SearchResultState
}

/** Immutable search screen state. */
data class SearchUiState(
    val query: String = "",
    val result: SearchResultState = SearchResultState.Idle
)
