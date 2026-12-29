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
private fun BrowseFullShellPreview(state: BrowseUiState, rtl: Boolean = false) {
    MarinerTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MarinerPalette.Background)
        ) {
            val content: @Composable () -> Unit = {
                DiscoveryShell(
                    state = DiscoveryNavigationState(selected = PrimaryDestination.Library),
                    onSelectTab = {}
                ) {
                    BrowseScreen(
                        state = state,
                        onBack = {},
                        onRetry = {},
                        onRefresh = {},
                        onLoadMore = {},
                        onOpenItem = {},
                        onOpenShow = {}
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
private fun previewEntries(
    longTitles: Boolean = false,
    missingArt: Boolean = false,
    arabic: Boolean = false
): List<DiscoveryEntryUi> {
    fun art(index: Int, scene: String): String? =
        if (missingArt) null else "/preview/poster-${index + 1}-$scene.png"
    val scenes = listOf(
        "harbor",
        "city",
        "alpine",
        "forest",
        "desert",
        "ocean",
        "aurora",
        "harbor-night",
        "city-night",
        "alpine-dusk",
        "forest-trail",
        "desert-mist"
    )
    val englishTitles = listOf(
        if (longTitles) {
            "The Extraordinary Chronicle of the Northern Lighthouse Keepers " +
                "and Their Families"
        } else {
            "Arrival"
        },
        if (longTitles) {
            "Live Performances from the Old Port Concert Hall and Guest Ensembles"
        } else {
            "Night Series"
        },
        "The Last Lighthouse",
        "Harbor Lights",
        "Desert Crossing",
        "Ocean Signal",
        "Aurora Line",
        "Harbor Film 8",
        "Harbor Film 9",
        "Harbor Film 10",
        "Harbor Film 11",
        "Harbor Film 12"
    )
    val arabicTitles = listOf(
        if (longTitles) {
            "أفلام الميناء القديمة والقصص الطويلة جداً لعائلة البحارة"
        } else {
            "أفلام الميناء"
        },
        "مسلسلات الليل",
        "المنارة الأخيرة",
        "أضواء المرفأ",
        "عبور الصحراء",
        "إشارة المحيط",
        "خط الشفق"
    ) + (8..12).map { index -> "فيلم الميناء $index" }
    return scenes.mapIndexed { index, scene ->
        DiscoveryEntryUi(
            id = "entry-${index + 1}",
            kind = if (index % 3 == 1) DiscoveryEntryKind.Show else DiscoveryEntryKind.Item,
            title = if (arabic) arabicTitles[index] else englishTitles[index],
            subtitle = if (arabic) "2023" else "2021",
            metadata = when {
                arabic -> "8 حلقات"
                index % 3 == 1 -> "8 episodes"
                else -> null
            },
            hasArtwork = !missingArt,
            posterPath = art(index, scene),
            backdropPath = art(index, scene)
        )
    }
}

@Composable
private fun previewState(
    entries: List<DiscoveryEntryUi> = previewEntries(),
    arabic: Boolean = false,
    query: DiscoveryQueryUi = DiscoveryQueryUi()
): BrowseUiState = BrowseUiState(
    libraryTitle = if (arabic) "أفلام المرفأ" else "Harbor Films",
    typeLabel = stringResource(R.string.home_libraryTypeMovie),
    libraryType = "movie",
    state = BrowseState.Loaded(
        entries = entries,
        total = 128,
        nextOffset = entries.size.toLong(),
        hasMore = true
    ),
    query = query
)

@Preview(name = "Browse phone populated", widthDp = 411, heightDp = 891)
@Composable
private fun BrowsePhonePopulatedPreview() {
    BrowseFullShellPreview(previewState())
}

@Preview(name = "Browse 360dp phone", widthDp = 360, heightDp = 800)
@Composable
private fun Browse360PhonePreview() {
    BrowseFullShellPreview(previewState())
}

@Preview(name = "Browse compact landscape", widthDp = 640, heightDp = 360)
@Composable
private fun BrowseCompactLandscapePreview() {
    BrowseFullShellPreview(previewState())
}

@Preview(name = "Browse phone list mode", widthDp = 411, heightDp = 891)
@Composable
private fun BrowsePhoneListPreview() {
    BrowseFullShellPreview(
        previewState(query = DiscoveryQueryUi(layout = DiscoveryLayout.List))
    )
}

@Preview(name = "Browse phone active filters", widthDp = 411, heightDp = 891)
@Composable
private fun BrowsePhoneActiveFiltersPreview() {
    BrowseFullShellPreview(
        previewState(
            query = DiscoveryQueryUi(
                filter = DiscoveryFilterUi(
                    chips = listOf(
                        DiscoveryFilterChip("genre-drama", "Genre: Drama"),
                        DiscoveryFilterChip("year-2020s", "Year: 2020-2024")
                    ),
                    appliedCount = 2
                ),
                sort = DiscoverySortDraft.fromTokens(
                    listOf("rating_desc"),
                    DiscoverySortDraft.TITLE_ASC
                )
            )
        )
    )
}

@Preview(name = "Browse tablet portrait", widthDp = 600, heightDp = 960)
@Composable
private fun BrowseTabletPortraitPreview() {
    BrowseFullShellPreview(previewState())
}

@Preview(name = "Browse tablet landscape", widthDp = 960, heightDp = 600)
@Composable
private fun BrowseTabletLandscapePreview() {
    BrowseFullShellPreview(previewState())
}

@Preview(name = "Browse phone long titles", widthDp = 411, heightDp = 891)
@Composable
private fun BrowsePhoneLongTitlesPreview() {
    BrowseFullShellPreview(previewState(entries = previewEntries(longTitles = true)))
}

@Preview(name = "Browse phone missing art", widthDp = 411, heightDp = 891)
@Composable
private fun BrowsePhoneMissingArtPreview() {
    BrowseFullShellPreview(previewState(entries = previewEntries(missingArt = true)))
}

@Preview(
    name = "Browse Arabic RTL 200 percent",
    widthDp = 411,
    heightDp = 891,
    fontScale = 2f,
    locale = "ar"
)
@Composable
private fun BrowseArabicLargeTypePreview() {
    BrowseFullShellPreview(
        previewState(
            entries = previewEntries(longTitles = true, arabic = true),
            arabic = true
        ),
        rtl = true
    )
}
