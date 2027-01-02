package blue.mariner.mariner.playback

import androidx.activity.ComponentDialog
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.Season
import blue.mariner.mariner.core.playback.EpisodeAction
import blue.mariner.mariner.core.playback.EpisodeNavigationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
internal class PlaybackEpisodeScreenTest : PlaybackScreenFixture() {
    private val navigation = EpisodeNavigationState(
        itemId = "now",
        episode = true,
        next = EpisodeAction.Ready,
        seasons = listOf(Season("one", "show", 1), Season("two", "show", 2)),
        seasonId = "one",
        episodes = listOf(
            MediaItem("now", "Pilot", episodeNumber = 1),
            MediaItem("later", "Return", episodeNumber = 2)
        ),
        progress = mapOf(
            "now" to PlaybackStateResponse("now", 100.0, 100.0, true, 1),
            "later" to PlaybackStateResponse("later", 20.0, 100.0, false, 1)
        )
    )
    private val ready = PlaybackUiState(
        itemId = "now",
        phase = PlaybackUiPhase.Ready,
        episodes = navigation
    )

    @Test
    fun transportRespectsBoundariesAndRetries() {
        showScreen(ready)
        description(R.string.playback_previousEpisode).assertIsNotEnabled()
        description(R.string.playback_nextUpMetadata).clickTouchTarget()
        updateScreen { copy(episodes = navigation.copy(previous = EpisodeAction.Retry)) }
        description(R.string.playback_retryPrevious).clickTouchTarget()
        text(R.string.detail_episodes).clickTouchTarget()
        assertEquals(
            listOf(EpisodeIntent.Next, EpisodeIntent.Previous, EpisodeIntent.Open),
            episodeActions
        )
        updateScreen { copy(isLocal = true) }
        text(R.string.detail_episodes).assertDoesNotExist()
    }

    @Test
    fun drawerShowsSelectedSeasonCurrentEpisodeAndWatchHistory() {
        showScreen(ready.copy(episodes = navigation.copy(open = true)))
        text(R.string.detail_seasonNumber, 1).assertIsSelected()
        text(R.string.playback_episodeCurrent).assertIsDisplayed()
        text(R.string.playback_episodeWatched).assertIsDisplayed()
        text(R.string.home_progressPercentage, 20).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Return").performClick()
        text(R.string.detail_seasonNumber, 2).performClick()
        assertTrue(EpisodeIntent.Visible("later") in episodeActions)
        assertTrue(EpisodeIntent.Select("later") in episodeActions)
        assertTrue(EpisodeIntent.Season("two") in episodeActions)
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 2f)
    fun largeRtlRetryAndBackStayInsideTheDrawer() {
        val failed = navigation.copy(open = true, failed = true, episodes = emptyList())
        showScreen(ready.copy(episodes = failed))
        text(R.string.playback_retry).performScrollTo().clickTouchTarget()
        val dialog = checkNotNull(ShadowDialog.getLatestDialog() as? ComponentDialog)
        composeRule.runOnUiThread { dialog.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(listOf(EpisodeIntent.Retry, EpisodeIntent.Close), episodeActions)
        assertEquals(0, calls(Action.Close))
    }
}
