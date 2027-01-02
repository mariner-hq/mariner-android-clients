package blue.mariner.mariner.discovery

/** Server-supported search scope. Music is not a search surface. */
enum class SearchScope(val serverType: String?) {
    All(null),
    Movies("movie"),
    Tv("tv"),
    People(null)
}

/** Read-only person search result. */
data class PersonUi(
    val id: String,
    val name: String,
    val subtitle: String? = null,
    val headshotPath: String? = null
)

/** Result phase of a search request, carrying the submitted query. */
sealed interface SearchResultState {
    data object Idle : SearchResultState

    data class Loading(val query: String, val fromDebounce: Boolean = false) : SearchResultState

    data class Success(
        val query: String = "",
        val items: List<DiscoveryEntryUi> = emptyList(),
        val people: List<PersonUi> = emptyList(),
        val suggestion: String? = null,
        val total: Long = 0,
        val nextOffset: Int = 0,
        val hasMore: Boolean = false,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null,
        /** Opaque non-sensitive identity for scroll reset and state restoration. */
        val resultId: Long = 0L,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null
    ) : SearchResultState

    data class Error(val query: String = "", val message: String) : SearchResultState
}

/** Immutable search screen state. */
data class SearchUiState(
    val query: String = "",
    val result: SearchResultState = SearchResultState.Idle,
    val scope: SearchScope = SearchScope.All
)

/** Settled search presentation derived from state, independent of views. */
sealed interface SearchPresentation {
    data object Discovery : SearchPresentation

    data object Loading : SearchPresentation

    data class Failed(val query: String, val message: String) : SearchPresentation

    data class Empty(val result: SearchResultState.Success) : SearchPresentation

    data class TabEmpty(
        val scope: SearchScope,
        val result: SearchResultState.Success,
        val mediaExists: Boolean
    ) : SearchPresentation

    data class FilteredEmptyYet(val scope: SearchScope, val result: SearchResultState.Success) :
        SearchPresentation

    data class Results(
        val scope: SearchScope,
        val items: List<DiscoveryEntryUi>,
        val people: List<PersonUi>,
        val count: Long,
        val result: SearchResultState.Success
    ) : SearchPresentation
}

internal fun SearchUiState.presentation(): SearchPresentation = when (val result = result) {
    SearchResultState.Idle -> if (query.trim().isEmpty()) {
        SearchPresentation.Discovery
    } else {
        SearchPresentation.Loading
    }
    is SearchResultState.Loading -> SearchPresentation.Loading
    is SearchResultState.Error -> SearchPresentation.Failed(result.query, result.message)
    is SearchResultState.Success -> successPresentation(result)
}

private fun SearchUiState.successPresentation(
    result: SearchResultState.Success
): SearchPresentation {
    val visibleItems = if (scope == SearchScope.People) emptyList() else result.items
    val visiblePeople = if (scope == SearchScope.All || scope == SearchScope.People) {
        result.people
    } else {
        emptyList()
    }
    val count = (visibleItems.size + visiblePeople.size).toLong()
    return when (scope) {
        SearchScope.People -> when {
            visiblePeople.isNotEmpty() -> SearchPresentation.Results(
                scope = scope,
                items = emptyList(),
                people = visiblePeople,
                count = count,
                result = result
            )
            result.items.isNotEmpty() -> SearchPresentation.TabEmpty(
                scope = scope,
                result = result,
                mediaExists = true
            )
            else -> SearchPresentation.Empty(result)
        }
        SearchScope.Movies, SearchScope.Tv -> when {
            visibleItems.isNotEmpty() -> SearchPresentation.Results(
                scope = scope,
                items = visibleItems,
                people = emptyList(),
                count = count,
                result = result
            )
            result.hasMore -> SearchPresentation.FilteredEmptyYet(scope, result)
            else -> SearchPresentation.TabEmpty(scope, result, mediaExists = false)
        }
        SearchScope.All -> when {
            visibleItems.isNotEmpty() || visiblePeople.isNotEmpty() -> SearchPresentation.Results(
                scope = scope,
                items = visibleItems,
                people = visiblePeople,
                count = count,
                result = result
            )
            result.hasMore -> SearchPresentation.FilteredEmptyYet(scope, result)
            else -> SearchPresentation.Empty(result)
        }
    }
}
