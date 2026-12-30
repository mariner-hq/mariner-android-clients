package blue.mariner.mariner.discovery

import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.visual.SearchLibraryShellFixture
import blue.mariner.mariner.visual.awaitVisibleArtwork
import blue.mariner.mariner.visual.captureArtwork
import blue.mariner.mariner.visual.recordArtwork
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class SearchPreviewTest : SearchLibraryShellFixture() {
    @Test
    @Config(qualifiers = "en-w360dp-h640dp")
    fun `renders short phone results with kind and title alongside artwork`() {
        val requested = configureArtwork()
        setSearchInShell(populatedState())
        waitForRequestedArtwork(requested)
        capturePreview("search_short_phone_populated.png", minDistinctColors = 12)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders populated phone portrait search full shell preview`() {
        val requested = configureArtwork()
        setSearchInShell(populatedState())
        waitForRequestedArtwork(requested)
        capturePreview("search_phone_portrait_populated.png", minDistinctColors = 12)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders people scope phone preview`() {
        val requested = configureArtwork()
        setSearchInShell(
            SearchResultState.Success(
                query = "ada",
                people = populatedPeople(),
                total = populatedPeople().size.toLong()
            ).asSearchState(SearchScope.People)
        )
        waitForRequestedArtwork(requested)
        capturePreview("search_phone_people_scope.png")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders discovery idle phone preview`() {
        renderSearchTab(
            state = SearchUiState(),
            onOpenGenres = {},
            onOpenPeople = {},
            onOpenCollections = {}
        )
        composeRule.waitForIdle()
        capturePreview("search_phone_discovery.png", minDistinctColors = 6)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp", fontScale = 2f)
    fun `renders Arabic exploration at double text`() {
        renderSearchTab(
            state = SearchUiState(),
            rtl = true,
            fontScale = 2f,
            onOpenGenres = {},
            onOpenPeople = {},
            onOpenCollections = {}
        )
        composeRule.waitForIdle()
        capturePreview("search_phone_discovery_rtl_200.png", minDistinctColors = 6)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders empty no results phone preview`() {
        setSearchInShell(
            SearchResultState.Success(
                query = "zzz",
                suggestion = "zulu",
                total = 0
            ).asSearchState()
        )
        composeRule.waitForIdle()
        capturePreview("search_phone_empty_no_results.png", minDistinctColors = 6)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders error retry phone preview`() {
        setSearchInShell(
            SearchUiState(
                query = "arrival",
                result = SearchResultState.Error(
                    query = "arrival",
                    message = context.getString(R.string.errors_offline)
                )
            )
        )
        composeRule.waitForIdle()
        capturePreview("search_phone_error_retry.png", minDistinctColors = 4)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape full shell with insets preview`() {
        val requested = configureArtwork()
        setSearchInShell(populatedState())
        waitForRequestedArtwork(requested)
        capturePreview("search_compact_landscape_insets_normal.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape full shell with suggestion preview`() {
        val requested = configureArtwork()
        setSearchInShell(populatedState())
        waitForRequestedArtwork(requested)
        capturePreview("search_compact_landscape_suggestion.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "en-w640dp-h360dp")
    fun `renders compact landscape full shell with insets and IME preview`() {
        val requested = configureArtwork()
        setSearchInShell(populatedState(), imeDp = 200)
        waitForRequestedArtwork(requested)
        capturePreview("search_compact_landscape_insets_ime.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "en-w600dp-h960dp")
    fun `renders tablet portrait search full shell preview`() {
        val requested = configureArtwork()
        setSearchInShell(populatedState())
        waitForRequestedArtwork(requested)
        capturePreview("search_tablet_portrait_populated.png", minDistinctColors = 12)
    }

    @Test
    @Config(qualifiers = "en-w960dp-h600dp")
    fun `renders tablet landscape search full shell preview`() {
        val requested = configureArtwork()
        setSearchInShell(populatedState())
        waitForRequestedArtwork(requested)
        capturePreview("search_tablet_landscape_populated.png", minDistinctColors = 12)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders long names phone preview`() {
        val requested = configureArtwork()
        setSearchInShell(
            populatedState(
                items = listOf(
                    DiscoveryEntryUi(
                        id = "movie-long-1",
                        kind = DiscoveryEntryKind.Item,
                        title = "The Extraordinary Chronicle of the Northern Lighthouse " +
                            "Keepers and Their Families",
                        subtitle = "2023",
                        hasArtwork = true,
                        posterPath = "/preview/poster-harbor.png"
                    ),
                    DiscoveryEntryUi(
                        id = "show-long-2",
                        kind = DiscoveryEntryKind.Show,
                        title = "Live Performances from the Old Port Concert Hall and " +
                            "Guest Ensembles",
                        subtitle = "2021",
                        metadata = "14 episodes",
                        hasArtwork = true,
                        posterPath = "/preview/poster-city.png"
                    )
                ),
                people = listOf(
                    PersonUi(
                        id = "person-long",
                        name = "Alexandria Bartholomew-Winchester",
                        subtitle = context.getString(R.string.search_creditCount, 32L),
                        headshotPath = "/preview/headshot-aurora.png"
                    )
                )
            )
        )
        waitForRequestedArtwork(requested)
        capturePreview("search_phone_long_names.png", minDistinctColors = 12)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp")
    fun `renders missing artwork Port Light fallback preview`() {
        setSearchInShell(
            populatedState(
                items = listOf(
                    DiscoveryEntryUi(
                        id = "movie-missing-1",
                        kind = DiscoveryEntryKind.Item,
                        title = "Arrival Without Poster",
                        subtitle = "2016"
                    ),
                    DiscoveryEntryUi(
                        id = "show-missing-2",
                        kind = DiscoveryEntryKind.Show,
                        title = "Night Series Without Poster",
                        subtitle = "2020",
                        metadata = "8 episodes"
                    )
                ),
                people = listOf(
                    PersonUi(
                        id = "person-missing",
                        name = "Ada Lovelace",
                        subtitle = context.getString(R.string.search_creditCount, 4L)
                    )
                )
            )
        )
        composeRule.waitForIdle()
        capturePreview("search_phone_missing_art.png", minDistinctColors = 8)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp", fontScale = 2f)
    fun `renders Arabic RTL phone preview at 200 percent text`() {
        val requested = configureArtwork()
        setSearchInShell(
            populatedState(
                query = "أفلام",
                items = listOf(
                    DiscoveryEntryUi(
                        id = "movie-ar-1",
                        kind = DiscoveryEntryKind.Item,
                        title = "أفلام الميناء القديمة والقصص الطويلة جداً لعائلة البحارة",
                        subtitle = "2023",
                        hasArtwork = true,
                        posterPath = "/preview/poster-harbor.png"
                    ),
                    DiscoveryEntryUi(
                        id = "show-ar-2",
                        kind = DiscoveryEntryKind.Show,
                        title = "مسلسلات الليل",
                        subtitle = "2020",
                        metadata = "8 حلقات",
                        hasArtwork = true,
                        posterPath = "/preview/poster-city.png"
                    )
                ),
                people = listOf(
                    PersonUi(
                        id = "person-ar-1",
                        name = "ليلى الحسن",
                        subtitle = "الأعمال: 4",
                        headshotPath = "/preview/headshot-forest.png"
                    )
                )
            ),
            rtl = true,
            fontScale = 2f
        )
        waitForRequestedArtwork(requested)
        capturePreview("search_phone_rtl_arabic_text_200.png", minDistinctColors = 10)
    }

    private fun populatedPeople(): List<PersonUi> = listOf(
        PersonUi(
            id = "person-1",
            name = "Ada Lovelace",
            subtitle = context.getString(R.string.search_creditCount, 4L),
            headshotPath = "/preview/headshot-aurora.png"
        ),
        PersonUi(
            id = "person-2",
            name = "Hedy Lamarr",
            subtitle = context.getString(R.string.search_creditCount, 6L),
            headshotPath = "/preview/headshot-city.png"
        ),
        PersonUi(
            id = "person-3",
            name = "Grace Hopper",
            subtitle = context.getString(R.string.search_creditCount, 3L),
            headshotPath = "/preview/headshot-harbor.png"
        )
    )

    private fun populatedState(
        query: String = "arrival",
        items: List<DiscoveryEntryUi> = populatedItems(),
        people: List<PersonUi> = populatedPeople()
    ): SearchUiState = SearchResultState.Success(
        query = query,
        items = items,
        people = people,
        suggestion = "arrivals",
        total = (items.size + people.size).toLong(),
        nextOffset = 20,
        hasMore = true
    ).asSearchState()

    private fun populatedItems(): List<DiscoveryEntryUi> = listOf(
        DiscoveryEntryUi(
            id = "movie-1",
            kind = DiscoveryEntryKind.Item,
            title = "Arrival",
            subtitle = "2016",
            hasArtwork = true,
            posterPath = "/preview/poster-harbor.png"
        ),
        DiscoveryEntryUi(
            id = "show-1",
            kind = DiscoveryEntryKind.Show,
            title = "Night Series",
            subtitle = "2020",
            metadata = "8 episodes",
            hasArtwork = true,
            posterPath = "/preview/poster-city.png"
        ),
        DiscoveryEntryUi(
            id = "movie-2",
            kind = DiscoveryEntryKind.Item,
            title = "The Last Lighthouse",
            subtitle = "2019",
            hasArtwork = true,
            posterPath = "/preview/poster-alpine.png"
        ),
        DiscoveryEntryUi(
            id = "show-2",
            kind = DiscoveryEntryKind.Show,
            title = "Harbor Lights",
            subtitle = "2021",
            metadata = "12 episodes",
            hasArtwork = true,
            posterPath = "/preview/poster-forest.png"
        ),
        DiscoveryEntryUi(
            id = "movie-3",
            kind = DiscoveryEntryKind.Item,
            title = "Desert Crossing",
            subtitle = "2018",
            hasArtwork = true,
            posterPath = "/preview/poster-desert.png"
        ),
        DiscoveryEntryUi(
            id = "movie-4",
            kind = DiscoveryEntryKind.Item,
            title = "Ocean Signal",
            subtitle = "2022",
            hasArtwork = true,
            posterPath = "/preview/poster-ocean.png"
        )
    )

    private fun configureArtwork() = MarinerImageLoader.Shared.recordArtwork("search-preview")

    private fun waitForRequestedArtwork(requested: List<String>) = composeRule.awaitVisibleArtwork(
        requested,
        MarinerImageRendition.Card,
        MarinerImageRendition.Backdrop,
        MarinerImageRendition.Avatar
    )

    private fun capturePreview(name: String, minDistinctColors: Int = 6) =
        composeRule.captureArtwork(File("build/outputs/search-previews", name), minDistinctColors)

    private fun setSearchInShell(
        state: SearchUiState,
        rtl: Boolean = false,
        fontScale: Float = 1f,
        imeDp: Int = 0
    ) = renderSearchTab(state, rtl, fontScale, imeDp, onOpenPerson = { _, _ -> })
}
