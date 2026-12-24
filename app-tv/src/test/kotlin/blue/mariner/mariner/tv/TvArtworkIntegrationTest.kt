package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.CastMember
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.Season
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerImageResult
import blue.mariner.mariner.core.design.MarinerImageUnavailableReason
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.tv.account.TvAccountScreen
import blue.mariner.mariner.tv.browse.TvBrowseScreen
import blue.mariner.mariner.tv.browse.TvBrowseUiState
import blue.mariner.mariner.tv.browse.TvEntriesState
import blue.mariner.mariner.tv.browse.TvLibraryUi
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvEntryUi
import blue.mariner.mariner.tv.discovery.TvItemDetailScreen
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.discovery.TvPersonUi
import blue.mariner.mariner.tv.discovery.TvSearchResultState
import blue.mariner.mariner.tv.discovery.TvSearchScreen
import blue.mariner.mariner.tv.discovery.TvSearchUiState
import blue.mariner.mariner.tv.discovery.TvSeasonDetailScreen
import blue.mariner.mariner.tv.discovery.TvSeasonDetailState
import blue.mariner.mariner.tv.discovery.TvShowDetailScreen
import blue.mariner.mariner.tv.discovery.TvShowDetailState
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeMapper
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h1000dp")
class TvArtworkIntegrationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val shared = MarinerImageLoader.Shared

    @After
    fun reset() {
        shared.setFetcher(null)
        shared.setNamespace(null)
        shared.clear()
        MarinerThemeRuntime.reset()
    }

    private fun configureShared(
        requests: MutableList<String>,
        handler: (String) -> ArtworkFetchResult = {
            ArtworkFetchResult.Success(testTvPngBytes(), "image/png")
        }
    ) {
        shared.setFetcher(null)
        shared.setNamespace(null)
        shared.clear()
        shared.configure("https://media.example.com|user-1") { path, _ ->
            requests += path
            handler(path)
        }
    }

    @Test
    fun `home cards load artwork and keep placeholder fallback for missing and broken art`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests) { path ->
            when (path) {
                "/missing.webp" -> ArtworkFetchResult.Missing
                "/broken.webp" -> ArtworkFetchResult.Failed(
                    MarinerError.Network(IOException("offline"))
                )
                else -> ArtworkFetchResult.Success(testTvPngBytes(), "image/png")
            }
        }
        val row = TvHomeRowUi(
            key = "featured",
            title = "Featured",
            cards = listOf(
                TvHomeCardUi(
                    id = "m1",
                    title = "With Art",
                    kind = TvEntryKind.Item,
                    hasArtwork = true,
                    posterPath = "/home-card.webp"
                ),
                TvHomeCardUi(
                    id = "m2",
                    title = "Missing Art",
                    kind = TvEntryKind.Item,
                    hasArtwork = false,
                    posterPath = "/missing.webp"
                ),
                TvHomeCardUi(
                    id = "m3",
                    title = "Broken Art",
                    kind = TvEntryKind.Item,
                    hasArtwork = false,
                    posterPath = "/broken.webp"
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = TvHomeUiState(
                        displayName = "Alex",
                        state = TvHomeState.Loaded(
                            TvHomeContentUi(rows = listOf(row), hasLibraries = true)
                        )
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/home-card.webp") != null &&
                requests.contains("/missing.webp") &&
                requests.contains("/broken.webp")
        }
        assertTrue(requests.contains("/home-card.webp"))
        composeRule.onNodeWithText("With Art").assertIsDisplayed()
        composeRule.onNodeWithText("Missing Art").assertIsDisplayed()
        composeRule.onNodeWithText("Broken Art").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.tvCommon_noArtwork)
        ).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
    }

    @Test
    fun `home hero loads backdrop artwork once without requesting promoted poster`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        val mapper = TvHomeMapper(context, TvDiscoveryMapper(context))
        val content = mapper.map(
            HomeResponse(
                continueWatching = listOf(
                    MediaItem(
                        id = "hero-1",
                        title = "The Long Crossing",
                        positionSeconds = 30.0,
                        durationSeconds = 100.0,
                        posterUrl = "/hero-poster.webp",
                        backdropUrl = "/hero-backdrop.webp"
                    )
                ),
                favorites = listOf(
                    MediaItem(
                        id = "favorite-1",
                        title = "Amber Coast",
                        posterUrl = "/favorite-poster.webp"
                    )
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = TvHomeUiState(
                        displayName = "Alex",
                        state = TvHomeState.Loaded(content)
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/hero-backdrop.webp", MarinerImageRendition.Backdrop) != null
        }
        assertTrue(requests.contains("/hero-backdrop.webp"))
        assertTrue(!requests.contains("/hero-poster.webp"))
        composeRule.onNodeWithText("The Long Crossing").assertIsDisplayed()
    }

    @Test
    fun `browse cards load poster artwork`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        composeRule.setContent {
            MarinerTheme {
                TvBrowseScreen(
                    state = TvBrowseUiState(
                        selectedLibrary = TvLibraryUi(
                            "lib",
                            "Movies",
                            "movie",
                            "Movies",
                            "Items: 1"
                        ),
                        entries = TvEntriesState.Loaded(
                            entries = listOf(
                                TvEntryUi(
                                    id = "m1",
                                    kind = TvEntryKind.Item,
                                    title = "Arrival",
                                    hasArtwork = true,
                                    posterPath = "/browse-card.webp"
                                )
                            ),
                            total = 1,
                            nextOffset = 1,
                            hasMore = false
                        )
                    ),
                    onBack = {},
                    onRetryLibraries = {},
                    onRefreshLibraries = {},
                    onOpenLibrary = {},
                    onRetryEntries = {},
                    onRefreshEntries = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitUntil(5_000) { shared.cachedImage("/browse-card.webp") != null }
        assertTrue(requests.contains("/browse-card.webp"))
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
    }

    @Test
    fun `item show and season detail heroes prefer backdrop rendition and fall back to poster`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        val mapper = TvDiscoveryMapper(context)
        val item = mapper.itemDetail(
            sampleTvItemDetail().copy(
                posterUrl = "/item-poster.webp",
                backdropUrl = "/item-backdrop.webp"
            )
        )
        composeRule.setContent {
            MarinerTheme {
                TvItemDetailScreen(
                    state = TvItemDetailState.Loaded(item),
                    onBack = {},
                    onRetry = {},
                    onPlay = { _, _ -> }
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/item-backdrop.webp", MarinerImageRendition.Backdrop) != null &&
                shared.cachedImage("/item-poster.webp", MarinerImageRendition.Card) != null
        }
        assertEquals(1, requests.count { it == "/item-backdrop.webp" })
        assertEquals(1, requests.count { it == "/item-poster.webp" })
    }

    @Test
    fun `show detail hero uses backdrop path and season hero uses poster fallback`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        val mapper = TvDiscoveryMapper(context)
        val show = mapper.showDetail(
            sampleTvShowDetail().copy(
                show = sampleTvShowDetail().show.copy(
                    posterUrl = "/show-poster.webp",
                    backdropUrl = "/show-backdrop.webp"
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                TvShowDetailScreen(
                    state = TvShowDetailState.Loaded(show),
                    onBack = {},
                    onRetry = {},
                    onOpenSeason = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/show-backdrop.webp", MarinerImageRendition.Backdrop) != null &&
                shared.cachedImage("/show-poster.webp", MarinerImageRendition.Card) != null
        }
        assertEquals(1, requests.count { it == "/show-backdrop.webp" })
        assertEquals(1, requests.count { it == "/show-poster.webp" })
    }

    @Test
    @Config(qualifiers = "w960dp-h1400dp")
    fun `show detail season rows and credits render remote artwork`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        val mapper = TvDiscoveryMapper(context)
        val base = sampleTvShowDetail()
        val show = mapper.showDetail(
            base.copy(
                seasons = listOf(
                    Season(
                        id = "season-1",
                        showId = "show-1",
                        seasonNumber = 1,
                        name = "Season One",
                        posterUrl = "/season-row-poster.webp",
                        backdropUrl = "/season-row-backdrop.webp"
                    )
                ),
                cast = listOf(
                    CastMember(
                        id = "c1",
                        personId = "p1",
                        name = "Lead Actor",
                        characterName = "Role",
                        headshotUrl = "/people/p1/images/headshot"
                    )
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                TvShowDetailScreen(
                    state = TvShowDetailState.Loaded(show),
                    onBack = {},
                    onRetry = {},
                    onOpenSeason = {}
                )
            }
        }
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Lead Actor"))
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/season-row-poster.webp") != null &&
                shared.cachedImage(
                    "/people/p1/images/headshot",
                    MarinerImageRendition.Avatar
                ) != null
        }
        assertTrue(requests.contains("/season-row-poster.webp"))
        assertTrue(requests.contains("/people/p1/images/headshot"))
        composeRule.onNodeWithText("Season One").assertIsDisplayed()
    }

    @Test
    fun `season detail hero uses poster fallback when backdrop is missing`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        val mapper = TvDiscoveryMapper(context)
        val season = mapper.seasonDetail(
            sampleTvSeasonDetail().copy(
                season = sampleTvSeasonDetail().season.copy(
                    posterUrl = "/season-poster.webp",
                    backdropUrl = null
                )
            )
        )
        composeRule.setContent {
            MarinerTheme {
                TvSeasonDetailScreen(
                    state = TvSeasonDetailState.Loaded(detail = season),
                    onBack = {},
                    onRetry = {},
                    onRetryEpisodes = {},
                    onLoadMore = {},
                    onOpenEpisode = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/season-poster.webp", MarinerImageRendition.Backdrop) != null
        }
        assertTrue(requests.contains("/season-poster.webp"))
    }

    @Test
    fun `detail hero requests a shared poster backdrop path only once`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        val mapper = TvDiscoveryMapper(context)
        val item = mapper.itemDetail(
            sampleTvItemDetail().copy(
                posterUrl = "/shared-art.webp",
                backdropUrl = "/shared-art.webp"
            )
        )
        composeRule.setContent {
            MarinerTheme {
                TvItemDetailScreen(
                    state = TvItemDetailState.Loaded(item),
                    onBack = {},
                    onRetry = {},
                    onPlay = { _, _ -> }
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/shared-art.webp", MarinerImageRendition.Backdrop) != null
        }
        composeRule.waitForIdle()
        assertEquals(1, requests.count { it == "/shared-art.webp" })
        assertTrue(
            "unexpected detail image requests: ${compactList(requests)}",
            compactList(requests).size <= 2
        )
    }

    @Test
    fun `show detail lazily bounds season artwork requests while browsing`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        val mapper = TvDiscoveryMapper(context)
        val base = sampleTvShowDetail()
        val seasons = (1..12).map { index ->
            Season(
                id = "season-$index",
                showId = "show-1",
                seasonNumber = index.toLong(),
                name = "Season $index",
                overview = "Season $index overview.",
                year = 2010L + index,
                posterUrl = "/season-$index.webp"
            )
        }
        val show = mapper.showDetail(base.copy(seasons = seasons))
        composeRule.setContent {
            MarinerTheme {
                TvShowDetailScreen(
                    state = TvShowDetailState.Loaded(show),
                    onBack = {},
                    onRetry = {},
                    onOpenSeason = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/season-1.webp") != null
        }
        composeRule.waitForIdle()
        assertTrue("first season artwork missing", requests.contains("/season-1.webp"))
        assertTrue(
            "offscreen season artwork should not be requested initially: $requests",
            requests.none { it == "/season-10.webp" || it == "/season-12.webp" }
        )
        assertTrue("initial season requests must stay bounded: $requests", requests.size <= 4)

        repeat(9) {
            composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("Season 10").assertIsFocused().assertIsDisplayed()
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/season-10.webp") != null
        }
        composeRule.waitForIdle()
        assertTrue("scrolled season artwork missing", requests.contains("/season-10.webp"))
        assertTrue(
            "unseen season artwork should stay unrequested: $requests",
            requests.none { it == "/season-12.webp" }
        )
        assertTrue(
            "browsed season requests must stay bounded to visited rows: $requests",
            requests.size <= 13
        )
    }

    @Test
    fun `season detail lazily bounds episode artwork requests while paging`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        val mapper = TvDiscoveryMapper(context)
        val detail = mapper.seasonDetail(sampleTvSeasonDetail())
        val episodes = (1..12).map { index ->
            mapper.episode(
                sampleTvEpisode(
                    id = "episode-$index",
                    title = "Episode $index",
                    episodeNumber = index
                ).copy(backdropUrl = "/episode-$index.webp")
            )
        }
        val state = TvSeasonDetailState.Loaded(
            detail = detail,
            episodes = episodes,
            total = 24,
            nextOffset = 12,
            hasMore = true
        )
        composeRule.setContent {
            MarinerTheme {
                TvSeasonDetailScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onRetryEpisodes = {},
                    onLoadMore = {},
                    onOpenEpisode = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/episode-1.webp", MarinerImageRendition.Backdrop) != null
        }
        composeRule.waitForIdle()
        assertTrue("first episode artwork missing", requests.contains("/episode-1.webp"))
        assertTrue(
            "offscreen episode artwork should not be requested initially: $requests",
            requests.none { it == "/episode-10.webp" || it == "/episode-12.webp" }
        )
        assertTrue("initial episode requests must stay bounded: $requests", requests.size <= 5)

        repeat(8) {
            composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("Episode 9").assertIsFocused().assertIsDisplayed()
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/episode-9.webp", MarinerImageRendition.Backdrop) != null
        }
        composeRule.waitForIdle()
        assertTrue("scrolled episode artwork missing", requests.contains("/episode-9.webp"))
        assertTrue(
            "unseen episode artwork should stay unrequested: $requests",
            requests.none { it == "/episode-12.webp" }
        )
        assertTrue("browsed episode requests must stay bounded: $requests", requests.size <= 12)
    }

    private fun compactList(values: List<String>): List<String> = values.distinct()

    @Test
    fun `search item results and person headshots use remote artwork`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        val success = TvSearchResultState.Success(
            query = "jane",
            items = listOf(
                TvEntryUi(
                    id = "m1",
                    kind = TvEntryKind.Item,
                    title = "Arrival",
                    hasArtwork = true,
                    posterPath = "/search-item.webp"
                )
            ),
            people = listOf(
                TvPersonUi(
                    id = "p1",
                    name = "Jane Doe",
                    headshotPath = "/search-person.webp"
                )
            ),
            total = 2,
            nextOffset = 2,
            hasMore = false
        )
        composeRule.setContent {
            MarinerTheme {
                TvSearchScreen(
                    state = TvSearchUiState(query = "jane", result = success),
                    onQueryChange = {},
                    onSubmit = {},
                    onRetry = {},
                    onLoadMore = {},
                    onSuggestionClick = {},
                    onBack = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/search-item.webp") != null &&
                shared.cachedImage(
                    "/search-person.webp",
                    MarinerImageRendition.Avatar
                ) != null
        }
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText("Jane Doe").assertIsDisplayed()
    }

    @Test
    fun `account profile loads avatar path through shared loader`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        composeRule.setContent {
            MarinerTheme {
                TvAccountScreen(
                    profile = TvSignedInProfile(
                        displayName = "Alex Rivera",
                        username = "alex",
                        serverUrl = "https://media.example.com",
                        isAdmin = false,
                        personaKind = "standard",
                        maxContentRating = null,
                        avatarKey = "12-1"
                    ),
                    onSignOut = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/avatars/12-1.webp", MarinerImageRendition.Avatar) != null
        }
        assertTrue(requests.contains("/avatars/12-1.webp"))
    }

    @Test
    fun `unconfigured loader renders placeholder and never caches or fetches`() {
        shared.setFetcher(null)
        shared.setNamespace(null)
        shared.clear()
        composeRule.setContent {
            MarinerTheme {
                TvHomeScreen(
                    state = TvHomeUiState(
                        displayName = "Alex",
                        state = TvHomeState.Loaded(
                            TvHomeContentUi(
                                rows = listOf(
                                    TvHomeRowUi(
                                        key = "featured",
                                        title = "Featured",
                                        cards = listOf(
                                            TvHomeCardUi(
                                                id = "m1",
                                                title = "No Art",
                                                kind = TvEntryKind.Item,
                                                hasArtwork = false,
                                                posterPath = "/never.webp"
                                            )
                                        )
                                    )
                                )
                            )
                        )
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.tvCommon_noArtwork)
        ).assertCountEquals(1)
        val result = kotlinx.coroutines.runBlocking { shared.load("/never.webp") }
        assertTrue(result is MarinerImageResult.Unavailable)
        assertTrue(
            (result as MarinerImageResult.Unavailable).reason ==
                MarinerImageUnavailableReason.NoFetcher
        )
    }
}
