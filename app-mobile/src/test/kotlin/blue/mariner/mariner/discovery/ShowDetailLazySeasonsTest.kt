package blue.mariner.mariner.discovery

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import blue.mariner.mariner.visual.recordArtwork
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w411dp-h891dp")
internal class ShowDetailLazySeasonsTest : DetailArtworkScreenFixture() {
    @Test
    fun `sixty seasons compose rows and load posters lazily and reach the last season`() {
        val requested = sharedLoader.recordArtwork("show-detail-lazy-seasons")
        val seasons = (1..60).map { number ->
            SeasonUi(
                id = "season-$number",
                title = "Season $number",
                subtitle = "Season $number, ${2000 + number}",
                overview = "Season $number overview.",
                posterPath = "/preview/season-$number.png"
            )
        }
        val detail = mapper.showDetail(sampleShowDetail()).copy(seasons = seasons)
        render { ShowContent(ShowDetailUiState(ShowDetailState.Loaded(detail))) }
        composeRule.waitForIdle()
        composeRule.waitUntil(5_000) {
            requested.contains("/preview/season-1.png") &&
                sharedLoader.cachedImage("/preview/season-1.png") != null
        }

        val initialComposed = composeRule.onAllNodesWithTag("show-detail-season")
            .fetchSemanticsNodes().size
        assertTrue(
            "only initial season rows should compose, got $initialComposed",
            initialComposed in 1..8
        )
        val initialRequested = requested.toList()
        assertTrue(
            "initial poster loads must stay bounded, got ${initialRequested.size}",
            initialRequested.size < 20
        )

        composeRule.onNodeWithTag("show-detail-scroll")
            .performScrollToNode(hasText("Season 60"))
        composeRule.waitUntil(5_000) {
            requested.contains("/preview/season-60.png")
        }
        composeRule.onNodeWithText("Season 60").assertIsDisplayed()
        assertTrue(
            "lazy season rows must not fetch all 60 posters, got ${requested.size}",
            requested.size < 60
        )
    }
}
