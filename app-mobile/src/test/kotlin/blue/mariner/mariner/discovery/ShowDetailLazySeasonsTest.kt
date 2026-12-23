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
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.home.SyntheticMediaArt
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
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
class ShowDetailLazySeasonsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = DiscoveryContentMapper(context)
    private val sharedLoader = MarinerImageLoader.Shared

    @After
    fun resetArtworkLoader() {
        sharedLoader.configure(namespace = null, fetcher = null)
        sharedLoader.clear()
    }

    @Test
    fun `sixty seasons compose rows and load posters lazily and reach the last season`() {
        val requested = CopyOnWriteArrayList<String>()
        sharedLoader.configure("show-detail-lazy-seasons") { path, _ ->
            requested += path
            ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
        }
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
        composeRule.setContent {
            MarinerTheme {
                ShowDetailScreen(
                    state = ShowDetailUiState(ShowDetailState.Loaded(detail)),
                    onBack = {},
                    onRetry = {},
                    onOpenSeason = {}
                )
            }
        }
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
