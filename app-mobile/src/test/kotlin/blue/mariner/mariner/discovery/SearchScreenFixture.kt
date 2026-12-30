package blue.mariner.mariner.discovery

import androidx.compose.runtime.Composable
import blue.mariner.mariner.navigation.PrimaryDestination
import blue.mariner.mariner.visual.SearchLibraryShellFixture

internal fun SearchResultState.Success.asSearchState(
    scope: SearchScope = SearchScope.All
): SearchUiState = SearchUiState(query = query, result = this, scope = scope)

internal fun SearchLibraryShellFixture.renderSearchTab(
    state: SearchUiState,
    rtl: Boolean = false,
    fontScale: Float = 1f,
    imeDp: Int = 0,
    onOpenItem: (String) -> Unit = {},
    onOpenPerson: ((String, String) -> Unit)? = null,
    onOpenGenres: (() -> Unit)? = null,
    onOpenPeople: (() -> Unit)? = null,
    onOpenCollections: (() -> Unit)? = null,
    onScopeChange: (SearchScope) -> Unit = {}
) {
    setTab(PrimaryDestination.Search, rtl, fontScale, imeDp) {
        TestSearch(
            state = state,
            onBack = null,
            onOpenItem = onOpenItem,
            onOpenPerson = onOpenPerson,
            onOpenGenres = onOpenGenres,
            onOpenPeople = onOpenPeople,
            onOpenCollections = onOpenCollections,
            onScopeChange = onScopeChange
        )
    }
}

@Composable
internal fun TestSearch(
    state: SearchUiState,
    onQueryChange: (String) -> Unit = {},
    onSubmit: () -> Unit = {},
    onRetry: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    onSuggestionClick: (String) -> Unit = {},
    onBack: (() -> Unit)? = {},
    onOpenItem: (String) -> Unit = {},
    onOpenShow: (String) -> Unit = {},
    onOpenPerson: ((String, String) -> Unit)? = null,
    onOpenGenres: (() -> Unit)? = null,
    onOpenPeople: (() -> Unit)? = null,
    onOpenCollections: (() -> Unit)? = null,
    onScopeChange: (SearchScope) -> Unit = {},
    onClearQuery: () -> Unit = {}
) {
    SearchScreen(
        state = state,
        onQueryChange = onQueryChange,
        onSubmit = onSubmit,
        onRetry = onRetry,
        onLoadMore = onLoadMore,
        onSuggestionClick = onSuggestionClick,
        onBack = onBack,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow,
        onOpenPerson = onOpenPerson,
        onOpenGenres = onOpenGenres,
        onOpenPeople = onOpenPeople,
        onOpenCollections = onOpenCollections,
        onScopeChange = onScopeChange,
        onClearQuery = onClearQuery
    )
}
