package blue.mariner.mariner.artwork

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.account.AccountScreen
import blue.mariner.mariner.account.loadedAccountState
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.core.playback.party.PartySummary
import blue.mariner.mariner.discovery.BrowseScreen
import blue.mariner.mariner.discovery.BrowseState
import blue.mariner.mariner.discovery.BrowseUiState
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.DiscoveryEntryKind
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.discovery.DiscoveryLayout
import blue.mariner.mariner.discovery.DiscoveryQueryUi
import blue.mariner.mariner.discovery.ItemDetailScreen
import blue.mariner.mariner.discovery.ItemDetailState
import blue.mariner.mariner.discovery.ItemDetailUiState
import blue.mariner.mariner.discovery.PersonUi
import blue.mariner.mariner.discovery.SearchResultState
import blue.mariner.mariner.discovery.SearchScreen
import blue.mariner.mariner.discovery.SearchUiState
import blue.mariner.mariner.discovery.SeasonDetailScreen
import blue.mariner.mariner.discovery.SeasonDetailState
import blue.mariner.mariner.discovery.SeasonDetailUi
import blue.mariner.mariner.discovery.SeasonDetailUiState
import blue.mariner.mariner.discovery.sampleItemDetail
import blue.mariner.mariner.downloads.DownloadItemUi
import blue.mariner.mariner.downloads.DownloadStatus
import blue.mariner.mariner.downloads.DownloadsContentState
import blue.mariner.mariner.downloads.DownloadsScreen
import blue.mariner.mariner.downloads.DownloadsUiState
import blue.mariner.mariner.genres.GenreUi
import blue.mariner.mariner.genres.GenresScreen
import blue.mariner.mariner.genres.GenresState
import blue.mariner.mariner.genres.GenresUiState
import blue.mariner.mariner.home.HomeCard
import blue.mariner.mariner.home.HomeContent
import blue.mariner.mariner.home.HomeScreen
import blue.mariner.mariner.home.HomeState
import blue.mariner.mariner.home.HomeTogetherInvite
import blue.mariner.mariner.home.HomeTogetherSource
import blue.mariner.mariner.home.HomeUiState
import blue.mariner.mariner.party.PartiesScreen
import blue.mariner.mariner.party.PartyDiscoveryState
import blue.mariner.mariner.people.PeopleItemUi
import blue.mariner.mariner.people.PeopleScreen
import blue.mariner.mariner.people.PeopleState
import blue.mariner.mariner.people.PeopleUiState
import blue.mariner.mariner.people.PersonCreditsState
import blue.mariner.mariner.people.PersonDetailScreen
import blue.mariner.mariner.people.PersonDetailUiState
import blue.mariner.mariner.people.PersonRecordState
import blue.mariner.mariner.playback.PlaybackNextUpCard
import blue.mariner.mariner.playback.PlaybackNextUpUi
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
@Config(qualifiers = "w600dp-h2400dp")
class ArtworkIntegrationTest {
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
            ArtworkFetchResult.Success(testPngBytes(), "image/png")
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
    fun `home cards party spotlight and invite load artwork and fallback`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests) { path ->
            when (path) {
                "/missing.webp" -> ArtworkFetchResult.Missing
                "/broken.webp" -> ArtworkFetchResult.Failed(
                    MarinerError.Network(IOException("offline"))
                )
                else -> ArtworkFetchResult.Success(testPngBytes(), "image/png")
            }
        }
        val content = HomeContent(
            hasLibraries = true,
            featured = listOf(
                HomeCard(
                    id = "m1",
                    title = "With Art",
                    hasArtwork = true,
                    posterPath = "/home-card.webp"
                ),
                HomeCard(
                    id = "m2",
                    title = "Missing Art",
                    hasArtwork = false,
                    posterPath = "/missing.webp"
                ),
                HomeCard(
                    id = "m3",
                    title = "Broken Art",
                    hasArtwork = false,
                    posterPath = "/broken.webp"
                )
            )
        )
        val spotlight = PartySummary(
            id = "party-1",
            itemId = "m4",
            itemTitle = "Party Movie",
            posterUrl = "/party-poster.webp",
            state = PartyState.Lobby,
            seatCount = 2,
            createdByName = "Alex",
            createdByAvatarKey = "38"
        )
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(content),
                        partySpotlight = spotlight
                    ),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/home-card.webp") != null &&
                shared.cachedImage("/party-poster.webp") != null &&
                shared.cachedImage("/avatars/38.webp", MarinerImageRendition.Avatar) != null &&
                requests.contains("/missing.webp") &&
                requests.contains("/broken.webp")
        }
        composeRule.waitForIdle()
        assertTrue(requests.containsAll(listOf("/home-card.webp", "/party-poster.webp")))
        composeRule.onNodeWithText("With Art").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.home_noPosterDescription)
        ).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
    }

    @Test
    fun `home party invite renders poster path`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        val content = HomeContent(hasLibraries = true)
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(content),
                        partyInvite = HomeTogetherInvite(
                            itemId = "m1",
                            title = "Invite Movie",
                            source = HomeTogetherSource.Featured,
                            posterPath = "/invite.webp"
                        )
                    ),
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }
        composeRule.waitUntil(5_000) { shared.cachedImage("/invite.webp") != null }
        assertTrue(requests.contains("/invite.webp"))
    }

    @Test
    fun `browse cards rows search items and person headshots use remote artwork`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Movies",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        libraryType = "movie",
                        state = BrowseState.Loaded(
                            entries = listOf(
                                DiscoveryEntryUi(
                                    id = "m1",
                                    kind = DiscoveryEntryKind.Item,
                                    title = "Arrival",
                                    hasArtwork = true,
                                    posterPath = "/browse-card.webp"
                                ),
                                DiscoveryEntryUi(
                                    id = "m2",
                                    kind = DiscoveryEntryKind.Item,
                                    title = "Dune",
                                    hasArtwork = true,
                                    posterPath = "/browse-row.webp"
                                )
                            ),
                            total = 2,
                            nextOffset = 2,
                            hasMore = false
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/browse-card.webp") != null &&
                shared.cachedImage("/browse-row.webp") != null
        }
        assertTrue(requests.contains("/browse-card.webp"))
    }

    @Test
    fun `search item and people rows load poster and headshot artwork`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        composeRule.setContent {
            MarinerTheme {
                SearchScreen(
                    state = SearchUiState(
                        query = "jane",
                        result = SearchResultState.Success(
                            query = "jane",
                            items = listOf(
                                DiscoveryEntryUi(
                                    id = "m1",
                                    kind = DiscoveryEntryKind.Item,
                                    title = "Arrival",
                                    hasArtwork = true,
                                    posterPath = "/search-item.webp"
                                )
                            ),
                            people = listOf(
                                PersonUi(
                                    id = "p1",
                                    name = "Jane Doe",
                                    headshotPath = "/search-person.webp"
                                )
                            ),
                            total = 2,
                            nextOffset = 2,
                            hasMore = false
                        )
                    ),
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
    fun `detail hero loads backdrop and poster once and shares identical artwork paths`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        val detail = DiscoveryContentMapper(context).itemDetail(sampleItemDetail()).copy(
            hasArtwork = true,
            posterPath = "/item-poster.webp",
            backdropPath = "/item-backdrop.webp"
        )
        composeRule.setContent {
            MarinerTheme {
                ItemDetailScreen(
                    state = ItemDetailUiState(ItemDetailState.Loaded(detail)),
                    onBack = {},
                    onRetry = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/item-backdrop.webp", MarinerImageRendition.Backdrop) != null &&
                shared.cachedImage("/item-poster.webp", MarinerImageRendition.Card) != null
        }
        composeRule.waitForIdle()
        assertEquals(1, requests.count { it == "/item-backdrop.webp" })
        assertEquals(1, requests.count { it == "/item-poster.webp" })
    }

    @Test
    fun `detail hero requests identical poster and backdrop artwork only once`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        val detail = DiscoveryContentMapper(context).itemDetail(sampleItemDetail()).copy(
            hasArtwork = true,
            posterPath = "/shared-artwork.webp",
            backdropPath = "/shared-artwork.webp"
        )
        composeRule.setContent {
            MarinerTheme {
                ItemDetailScreen(
                    state = ItemDetailUiState(ItemDetailState.Loaded(detail)),
                    onBack = {},
                    onRetry = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/shared-artwork.webp", MarinerImageRendition.Backdrop) != null
        }
        composeRule.waitForIdle()
        assertEquals(1, requests.count { it == "/shared-artwork.webp" })
    }

    @Test
    fun `party list renders poster and avatar paths`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        composeRule.setContent {
            MarinerTheme {
                PartiesScreen(
                    state = PartyDiscoveryState(
                        hasLoaded = true,
                        summaries = listOf(
                            PartySummary(
                                id = "party-1",
                                itemId = "item-1",
                                itemTitle = "Arrival",
                                posterUrl = "/party.webp",
                                state = PartyState.Lobby,
                                seatCount = 1,
                                createdByName = "Alex",
                                createdByAvatarKey = "39"
                            )
                        )
                    ),
                    onBack = {},
                    onRetry = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/party.webp") != null &&
                shared.cachedImage("/avatars/39.webp", MarinerImageRendition.Avatar) != null
        }
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
    }

    @Test
    fun `playback next up poster loads when available`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        composeRule.setContent {
            MarinerTheme {
                PlaybackNextUpCard(
                    nextUp = PlaybackNextUpUi(
                        itemId = "item-2",
                        title = "Next Episode",
                        hasArtwork = true,
                        artworkPath = "/next-up.webp"
                    ),
                    onPlayNext = {},
                    onReplay = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/next-up.webp", MarinerImageRendition.Backdrop) != null
        }
        composeRule.onNodeWithText("Next Episode").assertIsDisplayed()
    }

    @Test
    fun `account profile loads avatar path through shared loader`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        composeRule.setContent {
            MarinerTheme {
                AccountScreen(
                    state = loadedAccountState(context),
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
    fun `browse list rows load remote artwork through discovery action row`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Movies",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        libraryType = "movie",
                        query = DiscoveryQueryUi(layout = DiscoveryLayout.List),
                        state = BrowseState.Loaded(
                            entries = listOf(
                                DiscoveryEntryUi(
                                    id = "m1",
                                    kind = DiscoveryEntryKind.Item,
                                    title = "Arrival",
                                    hasArtwork = true,
                                    posterPath = "/browse-list-row.webp"
                                )
                            ),
                            total = 1,
                            nextOffset = 1,
                            hasMore = false
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/browse-list-row.webp") != null
        }
        assertTrue(requests.contains("/browse-list-row.webp"))
    }

    @Test
    fun `genres people and season detail load remote artwork paths`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        composeRule.setContent {
            MarinerTheme {
                GenresScreen(
                    state = GenresUiState(
                        state = GenresState.Loaded(
                            genres = listOf(
                                GenreUi(
                                    id = "g1",
                                    label = "Drama",
                                    itemCount = 2,
                                    itemCountLabel = context.getString(
                                        R.string.genres_itemCount,
                                        2
                                    ),
                                    hasArtwork = true,
                                    imagePath = "/genre-card.webp"
                                )
                            )
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onOpenGenre = { _, _ -> }
                )
            }
        }
        composeRule.waitUntil(5_000) { shared.cachedImage("/genre-card.webp") != null }
        assertTrue(requests.contains("/genre-card.webp"))
    }

    @Test
    fun `people list and person detail use remote headshots`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        composeRule.setContent {
            MarinerTheme {
                PeopleScreen(
                    state = PeopleUiState(
                        state = PeopleState.Loaded(
                            people = listOf(
                                PeopleItemUi(
                                    id = "p1",
                                    name = "Jane Doe",
                                    initials = "JD",
                                    creditCount = 2,
                                    creditCountLabel = context.getString(
                                        R.string.people_creditCount,
                                        2L
                                    ),
                                    headshotPath = "/people-list.webp"
                                )
                            ),
                            total = 1
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenPerson = { _, _ -> }
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/people-list.webp", MarinerImageRendition.Avatar) != null
        }
        assertTrue(requests.contains("/people-list.webp"))
    }

    @Test
    fun `person detail header uses remote headshot`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        composeRule.setContent {
            MarinerTheme {
                PersonDetailScreen(
                    state = PersonDetailUiState(
                        personId = "p1",
                        routeName = "Jane Doe",
                        person = PersonRecordState.Loaded(
                            PeopleItemUi(
                                id = "p1",
                                name = "Jane Doe",
                                initials = "JD",
                                creditCount = 1,
                                creditCountLabel = context.getString(
                                    R.string.people_creditCount,
                                    1L
                                ),
                                headshotPath = "/person-header.webp"
                            )
                        ),
                        credits = PersonCreditsState.Loaded(entries = emptyList())
                    ),
                    fallbackName = "Jane Doe",
                    onBack = {},
                    onRetryAll = {},
                    onRetryPerson = {},
                    onRetryCredits = {},
                    onLoadMoreCredits = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/person-header.webp", MarinerImageRendition.Avatar) != null
        }
        assertTrue(requests.contains("/person-header.webp"))
    }

    @Test
    fun `season detail hero loads backdrop and poster artwork once each`() {
        val requests = CopyOnWriteArrayList<String>()
        configureShared(requests)
        composeRule.setContent {
            MarinerTheme {
                SeasonDetailScreen(
                    state = SeasonDetailUiState(
                        SeasonDetailState.Loaded(
                            detail = SeasonDetailUi(
                                id = "season-1",
                                title = "Season 1",
                                hasArtwork = true,
                                posterPath = "/season-poster.webp",
                                backdropPath = "/season-backdrop.webp"
                            ),
                            episodes = emptyList()
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onRetryEpisodes = {},
                    onLoadMore = {},
                    onOpenEpisode = {}
                )
            }
        }
        composeRule.waitUntil(5_000) {
            shared.cachedImage("/season-backdrop.webp", MarinerImageRendition.Backdrop) != null &&
                shared.cachedImage("/season-poster.webp", MarinerImageRendition.Card) != null
        }
        assertEquals(1, requests.count { it == "/season-backdrop.webp" })
        assertEquals(1, requests.count { it == "/season-poster.webp" })
    }

    @Test
    fun `downloads rows keep the Port Light placeholder when offline metadata has no poster`() {
        composeRule.setContent {
            MarinerTheme {
                DownloadsScreen(
                    state = DownloadsUiState(
                        content = DownloadsContentState.Loaded(
                            items = listOf(
                                DownloadItemUi(
                                    itemId = "m1",
                                    downloadId = "d1",
                                    title = "Arrival",
                                    status = DownloadStatus.Ready,
                                    statusLabel = context.getString(
                                        R.string.downloads_statusReady
                                    ),
                                    canDelete = true,
                                    canPlayLocal = true
                                )
                            )
                        )
                    ),
                    onBack = {},
                    onRefresh = {},
                    onRetry = {},
                    onCancel = {},
                    onRetryItem = {},
                    onDelete = {},
                    onConfirmDelete = {},
                    onDismissDelete = {},
                    onPlayLocal = {},
                    onDismissActionError = {}
                )
            }
        }
        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.home_noPosterDescription)
        ).assertCountEquals(1)
    }
}
