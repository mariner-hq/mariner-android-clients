package blue.mariner.mariner.tv

import androidx.compose.runtime.Composable
import blue.mariner.mariner.tv.discovery.TvSearchScreen
import blue.mariner.mariner.tv.discovery.TvSearchUiState

@Composable
internal fun SearchScreenFixture(
    state: TvSearchUiState,
    onQueryChange: (String) -> Unit = {},
    onSubmit: () -> Unit = {},
    onRetry: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    onSuggestionClick: (String) -> Unit = {},
    onBack: () -> Unit = {},
    onOpenItem: (String) -> Unit = {},
    onOpenShow: (String) -> Unit = {}
) {
    TvSearchScreen(
        state = state,
        onQueryChange = onQueryChange,
        onSubmit = onSubmit,
        onRetry = onRetry,
        onLoadMore = onLoadMore,
        onSuggestionClick = onSuggestionClick,
        onBack = onBack,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow
    )
}
