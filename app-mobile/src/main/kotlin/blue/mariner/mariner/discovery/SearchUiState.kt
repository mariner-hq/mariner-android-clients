package blue.mariner.mariner.discovery

/** Read-only person search result. */
data class PersonUi(val id: String, val name: String, val subtitle: String? = null)

/** Result phase of a search submission. */
sealed interface SearchResultState {
    data object Idle : SearchResultState

    data object Loading : SearchResultState

    data class Success(
        val items: List<DiscoveryEntryUi>,
        val people: List<PersonUi>,
        val suggestion: String? = null,
        val total: Long = 0
    ) : SearchResultState

    data class Error(val message: String) : SearchResultState
}

/** Immutable search screen state. */
data class SearchUiState(
    val query: String = "",
    val result: SearchResultState = SearchResultState.Idle
)
