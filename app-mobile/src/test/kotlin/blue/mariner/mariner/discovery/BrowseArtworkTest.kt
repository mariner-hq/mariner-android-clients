package blue.mariner.mariner.discovery

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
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
class BrowseArtworkTest {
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
        sharedLoader.configure("browse-artwork-test") { path, _ ->
            requested += path
            ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
        }
        return requested
    }

    private fun setBrowse(entries: List<DiscoveryEntryUi>) {
        composeRule.setContent {
            MarinerTheme {
                BrowseScreen(
                    state = BrowseUiState(
                        libraryTitle = "Harbor Films",
                        typeLabel = context.getString(R.string.home_libraryTypeMovie),
                        libraryType = "movie",
                        state = BrowseState.Loaded(
                            entries = entries,
                            total = entries.size.toLong(),
                            nextOffset = entries.size.toLong(),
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
    }

    @Test
    fun `large library poster artwork loads lazily and stays bounded while scrolling`() {
        val requests = configureArtwork()
        val entries = (1..40).map { index ->
            DiscoveryEntryUi(
                id = "movie-$index",
                kind = if (index % 3 == 0) DiscoveryEntryKind.Show else DiscoveryEntryKind.Item,
                title = "Result $index",
                subtitle = "2016",
                metadata = "8 episodes",
                hasArtwork = true,
                posterPath = "/preview/poster-harbor-$index.png",
                backdropPath = "/preview/backdrop-city-$index.png"
            )
        }
        setBrowse(entries)
        waitForCachedCards(requests, 0)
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
            "expected bounded initial poster requests, got ${requests.size}",
            requests.size in 1..15
        )
        assertEquals(requests.size, requests.distinct().size)
        assertTrue(
            "large browse library must not eagerly load every poster",
            requests.size < entries.size
        )
        assertTrue(
            "poster rendition should be requested instead of backdrop",
            requests.all { it.startsWith("/preview/poster-harbor-") }
        )
        requests.forEach { path ->
            assertNotNull(
                "requested poster $path should decode as Card rendition",
                sharedLoader.cachedImage(path, MarinerImageRendition.Card)
            )
        }
        val composedCards = composeRule.onAllNodesWithTag("browse-poster-card")
            .fetchSemanticsNodes().size
        assertTrue("visible poster cards should render", composedCards > 0)
        assertTrue("lazy grid should not compose all 40 cards", composedCards < entries.size)

        composeRule.onNodeWithTag("browse-grid").performScrollToIndex(35)
        composeRule.waitUntil(8_000) {
            requests.any { it.contains("harbor-36.png") }
        }
        composeRule.waitForIdle()
        assertTrue(
            "scrolling should add bounded artwork instead of every poster: " +
                "requests=${requests.size}, distinct=${requests.distinct().size}",
            requests.size < entries.size && requests.distinct().size == requests.size
        )
        composeRule.onNodeWithText("Result 36").assertIsDisplayed()
    }

    @Test
    fun `backdrop only browse entries request Backdrop rendition once`() {
        val requests = configureArtwork()
        setBrowse(
            listOf(
                DiscoveryEntryUi(
                    id = "m1",
                    kind = DiscoveryEntryKind.Item,
                    title = "Backdrop Only",
                    hasArtwork = true,
                    backdropPath = "/preview/backdrop-forest.png"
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
        setBrowse(
            listOf(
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
            )
        )
        composeRule.waitForIdle()
        assertTrue(
            "missing artwork must not issue remote requests: $requests",
            requests.isEmpty()
        )
        composeRule.onNodeWithText("No Poster").assertIsDisplayed()
        composeRule.onNodeWithText("Also Missing").assertIsDisplayed()
        composeRule.onAllNodesWithTag("browse-poster-card")
            .assertCountEquals(2)
        composeRule.onAllNodesWithContentDescription(
            context.getString(R.string.home_noPosterDescription)
        ).assertCountEquals(2)
        assertFalse(
            context.getString(R.string.home_noPosterDescription).isBlank()
        )
    }

    private fun waitForCachedCards(requested: List<String>, minimum: Int) {
        composeRule.waitForIdle()
        if (minimum > 0) {
            composeRule.waitUntil(8_000) { requested.size >= minimum }
        }
        assertTrue(requested.size >= minimum)
    }
}
