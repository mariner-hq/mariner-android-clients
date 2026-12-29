package blue.mariner.mariner.downloads

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w411dp-h891dp")
internal class DownloadsLazyArtworkTest : DownloadsScreenFixture() {
    private val sharedLoader = MarinerImageLoader.Shared

    @After
    fun reset() {
        sharedLoader.setFetcher(null)
        sharedLoader.setNamespace(null)
        sharedLoader.clear()
        MarinerThemeRuntime.reset()
    }

    private fun configuredRequests(): List<String> {
        val requests = CopyOnWriteArrayList<String>()
        sharedLoader.configure("downloads-offline-test") { path, _ ->
            requests += path
            ArtworkFetchResult.Failed(MarinerError.Network(IllegalStateException("offline")))
        }
        return requests
    }

    private fun items(count: Int): List<DownloadItemUi> = (1..count).map { index ->
        mapper.map(
            sampleDownloadEntity(
                itemId = "item-$index",
                downloadId = "download-$index",
                title = "Offline Film $index",
                tierName = "1080p",
                finalSizeBytes = 2_400_000_000L,
                expectedSizeBytes = 2_400_000_000L
            )
        )
    }

    @Test
    fun `downloads render lazily with Port Light tiles and never request artwork offline`() {
        val requests = configuredRequests()
        val allItems = items(60)
        val recorder = DownloadsScreenRecorder()
        show { recorder.Screen(DownloadsUiState(content = DownloadsContentState.Loaded(allItems))) }
        composeRule.waitForIdle()
        val initialCards = composeRule.onAllNodesWithTag("download-item-card")
            .fetchSemanticsNodes().size
        assertTrue(
            "expected bounded initial card composition, got $initialCards",
            initialCards in 1..12
        )
        assertTrue("must not eagerly compose every download", initialCards < allItems.size)
        assertTrue("offline rows must issue no artwork fetches: $requests", requests.isEmpty())
        assertTrue(
            "each composed tile keeps the Port Light placeholder",
            composeRule.onAllNodesWithContentDescription(
                context.getString(R.string.home_noPosterDescription)
            ).fetchSemanticsNodes().size >= initialCards
        )

        composeRule.onNodeWithTag("downloads-grid")
            .performScrollToNode(hasText("Offline Film 50"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Offline Film 50").assertIsDisplayed()
        val scrolledCards = composeRule.onAllNodesWithTag("download-item-card")
            .fetchSemanticsNodes().size
        assertTrue(
            "scrolling should keep card composition bounded, got $scrolledCards",
            scrolledCards < allItems.size
        )
        assertTrue("scrolling must not fetch artwork: $requests", requests.isEmpty())
    }
}
