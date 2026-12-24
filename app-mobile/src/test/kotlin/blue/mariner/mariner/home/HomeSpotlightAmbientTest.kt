package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.visual.distinctColors
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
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
@Config(qualifiers = "en-w411dp-h891dp")
class HomeSpotlightAmbientTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `ambient tint and visible art share one delayed fetch and decode`() {
        val loader = MarinerImageLoader()
        val fetchCount = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()
        val path = "/preview/backdrop-harbor.png"
        loader.configure("ambient-shared") { requestedPath, _ ->
            fetchCount.incrementAndGet()
            gate.await()
            ArtworkFetchResult.Success(SyntheticMediaArt.png(requestedPath), "image/png")
        }
        var card by mutableStateOf(resumeCard(path))
        setSpotlight(loader) { card }

        composeRule.waitUntil(5_000) { fetchCount.get() == 1 }
        composeRule.waitForIdle()
        assertEquals(1, fetchCount.get())
        composeRule.onNodeWithTag("home-spotlight-ambient").assertDoesNotExist()

        gate.complete(Unit)
        composeRule.waitUntil(5_000) {
            loader.cachedImage(path, MarinerImageRendition.Backdrop) != null &&
                ambientPresent()
        }
        composeRule.waitForIdle()
        assertEquals(1, fetchCount.get())
        composeRule.onNodeWithTag("home-spotlight-ambient").assertIsDisplayed()
        val image = composeRule.onNodeWithTag("home-spotlight")
            .captureToImage()
            .asAndroidBitmap()
        assertTrue(
            "visible stage artwork did not render",
            distinctColors(image) >= 6
        )
    }

    @Test
    fun `ambient tint clears on path change until the replacement art succeeds`() {
        val loader = MarinerImageLoader()
        val fetchCount = AtomicInteger(0)
        val firstGate = CompletableDeferred<Unit>()
        val secondGate = CompletableDeferred<Unit>()
        val gates = ArrayDeque<CompletableDeferred<Unit>>().apply {
            add(firstGate)
            add(secondGate)
        }
        val lock = Any()
        loader.configure("ambient-path") { path, _ ->
            fetchCount.incrementAndGet()
            val gate = synchronized(lock) { gates.removeFirst() }
            gate.await()
            ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
        }
        val first = "/preview/backdrop-harbor.png"
        val second = "/preview/backdrop-city.png"
        var card by mutableStateOf(resumeCard(first))
        setSpotlight(loader) { card }

        composeRule.waitUntil(5_000) { fetchCount.get() == 1 }
        firstGate.complete(Unit)
        composeRule.waitUntil(5_000) {
            loader.cachedImage(first, MarinerImageRendition.Backdrop) != null && ambientPresent()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home-spotlight-ambient").assertIsDisplayed()

        composeRule.runOnIdle { card = resumeCard(second) }
        composeRule.waitForIdle()
        composeRule.waitUntil(5_000) { fetchCount.get() == 2 }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home-spotlight-ambient").assertDoesNotExist()

        secondGate.complete(Unit)
        composeRule.waitUntil(5_000) {
            loader.cachedImage(second, MarinerImageRendition.Backdrop) != null && ambientPresent()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home-spotlight-ambient").assertIsDisplayed()
        assertEquals(2, fetchCount.get())
    }

    @Test
    fun `ambient tint clears on namespace change until replacement art succeeds`() {
        val loader = MarinerImageLoader()
        val fetchCount = AtomicInteger(0)
        val firstGate = CompletableDeferred<Unit>()
        val secondGate = CompletableDeferred<Unit>()
        val gates = ArrayDeque<CompletableDeferred<Unit>>().apply {
            add(firstGate)
            add(secondGate)
        }
        val lock = Any()
        loader.configure("ambient-first-account") { path, _ ->
            fetchCount.incrementAndGet()
            val gate = synchronized(lock) { gates.removeFirst() }
            gate.await()
            ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
        }
        val path = "/preview/backdrop-forest.png"
        var card by mutableStateOf(resumeCard(path))
        setSpotlight(loader) { card }

        composeRule.waitUntil(5_000) { fetchCount.get() == 1 }
        firstGate.complete(Unit)
        composeRule.waitUntil(5_000) {
            loader.cachedImage(path, MarinerImageRendition.Backdrop) != null && ambientPresent()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home-spotlight-ambient").assertIsDisplayed()

        composeRule.runOnIdle { loader.setNamespace("ambient-second-account") }
        composeRule.waitForIdle()
        composeRule.waitUntil(5_000) { fetchCount.get() == 2 }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home-spotlight-ambient").assertDoesNotExist()

        secondGate.complete(Unit)
        composeRule.waitUntil(5_000) {
            loader.cachedImage(path, MarinerImageRendition.Backdrop) != null && ambientPresent()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home-spotlight-ambient").assertIsDisplayed()
        assertEquals(2, fetchCount.get())
    }

    private fun ambientPresent(): Boolean = runCatching {
        composeRule.onAllNodesWithTag("home-spotlight-ambient")
            .fetchSemanticsNodes()
            .isNotEmpty()
    }.getOrDefault(false)

    private fun setSpotlight(loader: MarinerImageLoader, card: () -> HomeCard) {
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                ) {
                    HomeSpotlightCard(
                        spotlight = HomeSpotlight(card(), HomeSpotlightSource.ContinueWatching),
                        viewportWidth = 411.dp,
                        viewportHeight = 891.dp,
                        refreshEnabled = true,
                        onRefresh = {},
                        onOpenItem = {},
                        onOpenShow = {},
                        onPlay = { _, _ -> },
                        modifier = Modifier.fillMaxWidth(),
                        imageLoader = loader
                    )
                }
            }
        }
    }

    private fun resumeCard(path: String): HomeCard = HomeCard(
        id = "resume-1",
        title = "The Long Crossing",
        subtitle = "Harbor Lights",
        progress = 0.42f,
        durationSeconds = 3600.0,
        positionSeconds = 1512.0,
        seasonNumber = 2,
        episodeNumber = 3,
        hasArtwork = true,
        destination = HomeCardDestination.Item,
        canStartParty = true,
        posterPath = "/preview/poster-harbor.png",
        backdropPath = path,
        overview = "A keeper rows through the last lit channel."
    )
}
