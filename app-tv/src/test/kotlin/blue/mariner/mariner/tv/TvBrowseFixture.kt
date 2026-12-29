package blue.mariner.mariner.tv

import androidx.compose.runtime.Composable
import blue.mariner.mariner.tv.browse.TvBrowseScreen
import blue.mariner.mariner.tv.browse.TvBrowseUiState
import blue.mariner.mariner.tv.browse.TvLibraryUi

@Composable
internal fun BrowseScreenFixture(
    state: TvBrowseUiState,
    onBack: () -> Unit = {},
    onRefreshLibraries: () -> Unit = {},
    onOpenLibrary: (TvLibraryUi) -> Unit = {},
    onRefreshEntries: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    onOpenItem: (String) -> Unit = {},
    onOpenShow: (String) -> Unit = {}
) {
    TvBrowseScreen(
        state = state,
        onBack = onBack,
        onRetryLibraries = {},
        onRefreshLibraries = onRefreshLibraries,
        onOpenLibrary = onOpenLibrary,
        onRetryEntries = {},
        onRefreshEntries = onRefreshEntries,
        onLoadMore = onLoadMore,
        onOpenItem = onOpenItem,
        onOpenShow = onOpenShow
    )
}
