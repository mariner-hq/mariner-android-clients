package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.home.SyntheticMediaArt
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class SearchArtworkTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sharedLoader = MarinerImageLoader.Shared

    @After
    fun reset() {
        sharedLoader.setFetcher(null)
        sharedLoader.setNamespace(null)
        sharedLoader.clear()
        MarinerThemeRuntime.reset()
    }

    private fun configureArtwork(): MutableList<String> {
        val requested = CopyOnWriteArrayList<String>()
        sharedLoader.configure("search-artwork-test") { path, _ ->
            requested += path
            ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
        }
        return requested
    }

    private fun setSearch(state: SearchUiState) {
        composeRule.setContent {
            MarinerTheme {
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

    @Test
    fun `result artwork loads lazily for composed cards and scrolls without loading all`() {
        val requests = configureArtwork()
        val items = (1..40).map { index ->
            DiscoveryEntryUi(
                id = "movie-$index",
                kind = if (index % 3 == 0) DiscoveryEntryKind.Show else DiscoveryEntryKind.Item,
                title = "Result $index",
                subtitle = "2016",
                hasArtwork = true,
                posterPath = "/preview/poster-harbor-$index.png",
                backdropPath = "/preview/backdrop-city-$index.png"
            )
        }
        setSearch(
            SearchUiState(
                query = "arrival",
                result = SearchResultState.Success(
                    query = "arrival",
                    items = items,
                    total = items.size.toLong()
                )
            )
        )
        composeRule.waitUntil(8_000) {
            requests.isNotEmpty() &&
                requests.all { path ->
                    sharedLoader.cachedImage(path, MarinerImageRendition.Card) != null
                }
        }
        composeRule.waitForIdle()
        repeat(3) {
            composeRule.waitUntil(8_000) {
                requests.isNotEmpty() &&
                    requests.all { path ->
                        sharedLoader.cachedImage(path, MarinerImageRendition.Card) != null
                    }
            }
            composeRule.waitForIdle()
        }

        assertTrue(
            "expected bounded initial artwork requests, got ${requests.size}",
            requests.size in 1..12
        )
        assertEquals(requests.size, requests.distinct().size)
        assertTrue(
            "scrollable results must not eagerly load every card",
            requests.size < items.size
        )
        assertTrue(
            "poster rendition should be requested instead of backdrop",
            requests.all { it.startsWith("/preview/poster-harbor-") }
        )
        requests.forEach { path ->
            assertNotNull(
                "requested poster $path should be decoded as Card rendition",
                sharedLoader.cachedImage(path, MarinerImageRendition.Card)
            )
        }
        assertTrue(
            "visible result cards should render",
            composeRule.onAllNodesWithTag("search-result-card").fetchSemanticsNodes().isNotEmpty()
        )

        composeRule.onNodeWithTag("search-results")
            .performScrollToNode(hasText("Result 36"))
        composeRule.waitUntil(8_000) {
            requests.any { it.contains("harbor-36.png") }
        }
        composeRule.waitForIdle()
        assertTrue(
            "scrolling should add bounded artwork instead of every result",
            requests.size < items.size && requests.distinct().size == requests.size
        )
        composeRule.onNodeWithText("Result 36").assertIsDisplayed()
    }

    @Test
    fun `backdrop only results request Backdrop rendition once`() {
        val requests = configureArtwork()
        setSearch(
            SearchUiState(
                query = "arrival",
                result = SearchResultState.Success(
                    query = "arrival",
                    items = listOf(
                        DiscoveryEntryUi(
                            id = "m1",
                            kind = DiscoveryEntryKind.Item,
                            title = "Backdrop Only",
                            hasArtwork = true,
                            backdropPath = "/preview/backdrop-forest.png"
                        )
                    ),
                    total = 1
                )
            )
        )
        composeRule.waitUntil(8_000) {
            sharedLoader.cachedImage(
                "/preview/backdrop-forest.png",
                MarinerImageRendition.Backdrop
            ) != null
        }
        composeRule.waitForIdle()
        assertEquals(listOf("/preview/backdrop-forest.png"), requests)
        assertNotNull(
            sharedLoader.cachedImage(
                "/preview/backdrop-forest.png",
                MarinerImageRendition.Backdrop
            )
        )
        composeRule.onNodeWithText("Backdrop Only").assertIsDisplayed()
    }

    @Test
    fun `missing artwork uses Port Light fallback without artwork requests`() {
        val requests = configureArtwork()
        setSearch(
            SearchUiState(
                query = "arrival",
                result = SearchResultState.Success(
                    query = "arrival",
                    items = listOf(
                        DiscoveryEntryUi(
                            id = "m1",
                            kind = DiscoveryEntryKind.Item,
                            title = "No Poster",
                            hasArtwork = false
                        ),
                        DiscoveryEntryUi(
                            id = "s1",
                            kind = DiscoveryEntryKind.Show,
                            title = "Also Missing",
                            hasArtwork = false
                        )
                    ),
                    total = 2
                )
            )
        )
        composeRule.waitForIdle()
        assertTrue(
            "missing artwork must not issue remote requests: $requests",
            requests.isEmpty()
        )
        composeRule.onNodeWithText("No Poster").assertIsDisplayed()
        composeRule.onNodeWithText("Also Missing").assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodesWithTag("search-result-card").fetchSemanticsNodes().size == 2
        )
        assertFalse(
            context.getString(R.string.home_noPosterDescription).isBlank()
        )
    }

    @Test
    fun `people headshots load lazily as Avatar renditions and stay bounded`() {
        val requests = configureArtwork()
        val people = (1..30).map { index ->
            PersonUi(
                id = "person-$index",
                name = "Person $index",
                subtitle = context.getString(R.string.search_creditCount, index.toLong()),
                headshotPath = "/preview/headshot-harbor-$index.png"
            )
        }
        setSearch(
            SearchUiState(
                query = "person",
                scope = SearchScope.People,
                result = SearchResultState.Success(
                    query = "person",
                    people = people,
                    total = people.size.toLong()
                )
            )
        )
        composeRule.waitUntil(8_000) {
            requests.isNotEmpty() &&
                requests.all { path ->
                    sharedLoader.cachedImage(path, MarinerImageRendition.Avatar) != null
                }
        }
        composeRule.waitForIdle()
        repeat(3) {
            composeRule.waitUntil(8_000) {
                requests.isNotEmpty() &&
                    requests.all { path ->
                        sharedLoader.cachedImage(path, MarinerImageRendition.Avatar) != null
                    }
            }
            composeRule.waitForIdle()
        }
        assertTrue(
            "expected bounded headshot requests, got ${requests.size}",
            requests.size in 1..12
        )
        assertTrue("people list must not eagerly load every headshot", requests.size < people.size)
        assertTrue(
            "headshots should request the Avatar rendition",
            requests.all { path ->
                sharedLoader.cachedImage(path, MarinerImageRendition.Avatar) != null
            }
        )
        composeRule.onNodeWithTag("search-results")
            .performScrollToNode(hasText("Person 25"))
        composeRule.waitUntil(8_000) {
            requests.any { it.contains("headshot-harbor-25.png") }
        }
        composeRule.waitForIdle()
        assertTrue(
            "scrolling should remain lazy for headshots",
            requests.size < people.size
        )
    }
}
