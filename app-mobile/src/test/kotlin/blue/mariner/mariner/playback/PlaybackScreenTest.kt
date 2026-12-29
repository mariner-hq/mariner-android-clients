package blue.mariner.mariner.playback

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
internal class PlaybackScreenTest : PlaybackScreenFixture() {
    private val direct = PlaybackUiState(
        title = "Arrival",
        phase = PlaybackUiPhase.Ready,
        positionMs = 10_000L,
        durationMs = 100_000L,
        mode = PlaybackMode.Direct,
        reason = PlaybackReason.DirectSupported
    )

    private fun assertDirectSettingsAndClose() {
        text(R.string.playback_modeLabel).assertIsDisplayed()
        text(R.string.playback_modeDirect).assertIsDisplayed()
        text(R.string.playback_reasonDirectSupported).assertIsDisplayed()
        description(R.string.playback_settingsClose).performClick()
    }

    @Test
    fun `loading state shows title mode explanation loading and close action`() {
        showScreen(
            direct.copy(itemId = "item-1", phase = PlaybackUiPhase.Loading, positionMs = 30_000L)
        )

        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        text(R.string.playback_loading).assertIsDisplayed()
        description(R.string.playback_loadingAccessibility).assertIsDisplayed()
        text(R.string.playback_modeLabel).assertDoesNotExist()
        description(R.string.playback_playDescription).assertDoesNotExist()
        description(R.string.playback_settingsOpenDescription)
            .assertIsDisplayed()
            .clickTouchTarget()
        assertDirectSettingsAndClose()
        description(R.string.playback_close).assertIsDisplayed().clickTouchTarget()
        assertEquals(1, calls(Action.Close))
    }

    @Test
    fun `ready state exposes mode explanation accessible controls and seek`() {
        showScreen(pausedVideo.copy(mode = PlaybackMode.Hls, reason = PlaybackReason.ProbePending))

        text(R.string.playback_modeAdaptive).assertDoesNotExist()
        description(R.string.playback_settingsOpenDescription).clickTouchTarget()
        text(R.string.playback_modeAdaptive).assertIsDisplayed()
        text(R.string.playback_reasonProbePending).assertIsDisplayed()
        description(R.string.playback_settingsClose).performClick()
        description(R.string.playback_playDescription).clickTouchTarget()
        assertEquals(1, calls(Action.Toggle))
        composeRule.onNodeWithText("0:30").assertIsDisplayed()
        composeRule.onNodeWithText("2:00").assertIsDisplayed()
        description(R.string.playback_play).assertIsDisplayed().performClick()
        assertEquals(2, calls(Action.Toggle))
        listOf(R.string.party_goBack10, R.string.party_goForward10).forEach {
            description(it).clickTouchTarget()
        }
        assertEquals(listOf(20_000L, 40_000L), seeks)
        description(R.string.playback_seekDescription, "0:30", "2:00")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .setProgress(0.75f)
        assertTrue(seeks.isNotEmpty())
        assertEquals(90_000L, seeks.last())
    }

    @Test
    fun `buffering state keeps controls and shows buffering overlay`() {
        showScreen(direct.copy(phase = PlaybackUiPhase.Buffering, isPlaying = true))

        text(R.string.playback_buffering).assertIsDisplayed()
        description(R.string.playback_bufferingAccessibility).assertIsDisplayed()
        description(R.string.playback_pauseDescription).clickTouchTarget()
        assertEquals(1, calls(Action.Toggle))
    }

    @Test
    fun `error state renders localized message retry and close`() {
        val message = context.getString(R.string.errors_timeout)
        showScreen(timeoutState)

        text(R.string.playback_errorTitle).assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        text(R.string.playback_retry).clickTouchTarget()
        text(R.string.playback_close).clickTouchTarget()
        assertEquals(1, calls(Action.Retry))
        assertEquals(1, calls(Action.Close))
    }

    @Test
    fun `ended state renders replay action`() {
        showScreen(direct.copy(phase = PlaybackUiPhase.Ended, positionMs = 100_000L))

        text(R.string.playback_ended).assertIsDisplayed()
        text(R.string.playback_endedMessage).assertIsDisplayed()
        text(R.string.playback_replay).clickTouchTarget()
        assertEquals(1, calls(Action.Replay))
    }

    @Test
    fun `fallback state shows adaptive mode and fallback explanation`() {
        showScreen(
            PlaybackUiState(
                title = "Arrival",
                phase = PlaybackUiPhase.Ready,
                durationMs = 100_000L,
                mode = PlaybackMode.Hls,
                reason = PlaybackReason.PlaybackError,
                isFallback = true
            )
        )

        text(R.string.playback_modeAdaptive).assertDoesNotExist()
        text(R.string.playback_fallbackTitle).assertIsDisplayed()
        text(R.string.playback_fallbackMessage).assertIsDisplayed()
        openSettings()
        text(R.string.playback_modeAdaptive).assertIsDisplayed()
        text(R.string.playback_reasonProbeFailed).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized playback strings`() {
        showScreen(direct)

        openSettings()
        assertDirectSettingsAndClose()
        description(R.string.playback_playDescription).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        description(R.string.playback_close).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Playback mode").assertDoesNotExist()
        composeRule.onNodeWithText("Play").assertDoesNotExist()
    }
}
