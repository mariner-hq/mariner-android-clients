package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme

@Composable
private fun SearchScreenPreviewContent(state: SearchUiState, rtl: Boolean = false) {
    MarinerTheme {
        CompositionLocalProvider(
            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MarinerPalette.Background
            ) {
                SearchScreen(
                    state = state,
                    onQueryChange = {},
                    onSubmit = {},
                    onRetry = {},
                    onLoadMore = {},
                    onSuggestionClick = {},
                    onBack = null,
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
    }
}

@Composable
private fun previewResultsState(query: String): SearchUiState = SearchUiState(
    query = query,
    result = SearchResultState.Success(
        query = query,
        items = listOf(
            DiscoveryEntryUi(
                id = "preview-1",
                kind = DiscoveryEntryKind.Item,
                title = stringResource(R.string.search_initialTitle),
                subtitle = stringResource(R.string.home_featured)
            )
        ),
        total = 1
    )
)

@Preview(name = "Search portrait", widthDp = 360, heightDp = 640)
@Composable
private fun SearchPortraitPreview() {
    SearchScreenPreviewContent(previewResultsState("the"))
}

@Preview(name = "Search compact landscape", widthDp = 640, heightDp = 100)
@Composable
private fun SearchCompactLandscapePreview() {
    SearchScreenPreviewContent(previewResultsState("the"))
}

@Preview(
    name = "Search compact landscape 200 percent",
    widthDp = 640,
    heightDp = 121,
    fontScale = 2f
)
@Composable
private fun SearchCompactLandscapeLargeTypePreview() {
    SearchScreenPreviewContent(previewResultsState("the"))
}

@Preview(
    name = "Search compact landscape Arabic RTL",
    widthDp = 640,
    heightDp = 100,
    locale = "ar"
)
@Composable
private fun SearchCompactLandscapeArabicPreview() {
    SearchScreenPreviewContent(previewResultsState("the"), rtl = true)
}

@Preview(name = "Search portrait 200 percent", widthDp = 360, heightDp = 640, fontScale = 2f)
@Composable
private fun SearchPortraitLargeTypePreview() {
    SearchScreenPreviewContent(SearchUiState())
}
