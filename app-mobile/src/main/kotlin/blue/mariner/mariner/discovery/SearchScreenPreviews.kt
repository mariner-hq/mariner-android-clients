package blue.mariner.mariner.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination

@Composable
private fun SearchFullShellPreview(state: SearchUiState, rtl: Boolean = false) {
    MarinerTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MarinerPalette.Background)
        ) {
            val content: @Composable () -> Unit = {
                DiscoveryShell(
                    state = DiscoveryNavigationState(selected = PrimaryDestination.Search),
                    onSelectTab = {}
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
                        onOpenShow = {},
                        onOpenPerson = { _, _ -> }
                    )
                }
            }
            if (rtl) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl
                ) {
                    content()
                }
            } else {
                content()
            }
        }
    }
}

@Composable
private fun previewPeople(): List<PersonUi> = listOf(
    PersonUi("person-1", "Ada Lovelace", stringResource(R.string.search_creditCount, 4L)),
    PersonUi("person-2", "Hedy Lamarr", stringResource(R.string.search_creditCount, 6L))
)

@Composable
private fun previewItems(
    longTitle: String? = null,
    missingArt: Boolean = false
): List<DiscoveryEntryUi> {
    fun art(path: String): String? = if (missingArt) null else path
    return listOf(
        DiscoveryEntryUi(
            id = "movie-1",
            kind = DiscoveryEntryKind.Item,
            title = longTitle ?: stringResource(R.string.search_initialTitle),
            subtitle = "2016",
            hasArtwork = !missingArt,
            posterPath = art("/preview/poster-harbor.png")
        ),
        DiscoveryEntryUi(
            id = "show-1",
            kind = DiscoveryEntryKind.Show,
            title = "Night Series",
            subtitle = "2020",
            metadata = "8 episodes",
            hasArtwork = !missingArt,
            posterPath = art("/preview/poster-city.png")
        )
    )
}

@Composable
private fun previewPopulatedState(
    query: String = "arrival",
    longTitle: String? = null,
    missingArt: Boolean = false,
    suggestion: String? = "arrivals"
): SearchUiState = SearchUiState(
    query = query,
    result = SearchResultState.Success(
        query = query,
        items = previewItems(longTitle = longTitle, missingArt = missingArt),
        people = previewPeople(),
        suggestion = suggestion,
        total = 4,
        nextOffset = 20,
        hasMore = true,
        resultId = 1L
    )
)

@Preview(name = "Search phone populated", widthDp = 411, heightDp = 891)
@Composable
private fun SearchPhonePopulatedPreview() {
    SearchFullShellPreview(previewPopulatedState())
}

@Preview(name = "Search phone empty", widthDp = 411, heightDp = 891)
@Composable
private fun SearchPhoneEmptyPreview() {
    SearchFullShellPreview(
        SearchUiState(
            query = "zzz",
            result = SearchResultState.Success(
                query = "zzz",
                suggestion = "zulu",
                total = 0
            )
        )
    )
}

@Preview(name = "Search phone long names", widthDp = 411, heightDp = 891)
@Composable
private fun SearchPhoneLongNamesPreview() {
    SearchFullShellPreview(
        previewPopulatedState(
            longTitle = "The Extraordinary Chronicle of the Northern Lighthouse Keepers " +
                "and Their Families"
        )
    )
}

@Preview(name = "Search phone missing art", widthDp = 411, heightDp = 891)
@Composable
private fun SearchPhoneMissingArtPreview() {
    SearchFullShellPreview(previewPopulatedState(missingArt = true))
}

@Preview(name = "Search phone error", widthDp = 411, heightDp = 891)
@Composable
private fun SearchPhoneErrorPreview() {
    SearchFullShellPreview(
        SearchUiState(
            query = "arrival",
            result = SearchResultState.Error(
                query = "arrival",
                message = stringResource(R.string.errors_offline)
            )
        )
    )
}

@Preview(name = "Search compact landscape", widthDp = 640, heightDp = 360)
@Composable
private fun SearchCompactLandscapePreview() {
    SearchFullShellPreview(previewPopulatedState())
}

@Preview(name = "Search compact landscape with suggestion", widthDp = 640, heightDp = 360)
@Composable
private fun SearchCompactLandscapeWithSuggestionPreview() {
    SearchFullShellPreview(previewPopulatedState(suggestion = "arrivals"))
}

@Preview(name = "Search tablet portrait", widthDp = 600, heightDp = 960)
@Composable
private fun SearchTabletPortraitPreview() {
    SearchFullShellPreview(previewPopulatedState())
}

@Preview(name = "Search tablet landscape", widthDp = 960, heightDp = 600)
@Composable
private fun SearchTabletLandscapePreview() {
    SearchFullShellPreview(previewPopulatedState())
}

@Preview(
    name = "Search Arabic RTL 200 percent",
    widthDp = 411,
    heightDp = 891,
    fontScale = 2f,
    locale = "ar"
)
@Composable
private fun SearchArabicLargeTypePreview() {
    SearchFullShellPreview(previewPopulatedState(query = "أفلام"), rtl = true)
}
