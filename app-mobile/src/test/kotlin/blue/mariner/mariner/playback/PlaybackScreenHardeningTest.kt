package blue.mariner.mariner.playback

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import blue.mariner.mariner.R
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
internal class PlaybackScreenHardeningTest : PlaybackScreenFixture() {
    private fun showTimeoutOverlay() {
        showScreen(timeoutState)
        text(R.string.playback_errorTitle).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `unknown duration shows indeterminate total without seek controls`() {
        showScreen(
            PlaybackUiState(
                title = "Live",
                phase = PlaybackUiPhase.Ready,
                positionMs = 30_000L,
                durationMs = 0L,
                mode = PlaybackMode.Hls,
                reason = PlaybackReason.ProbePending
            )
        )

        composeRule.onNodeWithText("0:30").assertIsDisplayed()
        text(R.string.playback_durationUnknown).assertIsDisplayed()
        description(R.string.party_goForward10).assertDoesNotExist()
        val progressNodes = composeRule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        ).fetchSemanticsNodes()
        assertTrue(progressNodes.isEmpty())
        description(R.string.playback_playDescription).assertIsDisplayed()
    }

    @Test
    fun `hdr requested with sdr tone mapped delivery shows honest indicator`() {
        showScreen(
            PlaybackUiState(
                title = "HDR",
                phase = PlaybackUiPhase.Ready,
                durationMs = 100_000L,
                mode = PlaybackMode.Hls,
                reason = PlaybackReason.HdrUnsupported,
                hdrRequested = true,
                deliveredMode = "sdr_tone_mapped"
            )
        )
        text(R.string.playback_hdrToneMapped).assertDoesNotExist()
        openSettings()
        text(R.string.playback_hdrToneMapped).assertIsDisplayed()

        updateScreen { copy(deliveredMode = "hdr") }
        text(R.string.playback_hdrToneMapped).assertDoesNotExist()

        updateScreen { copy(hdrRequested = false, deliveredMode = "sdr_tone_mapped") }
        text(R.string.playback_hdrToneMapped).assertDoesNotExist()

        updateScreen { copy(hdrRequested = true, deliveredMode = null) }
        text(R.string.playback_hdrToneMapped).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp", fontScale = 2.0f)
    fun `narrow large font error overlay wraps actions and remains reachable`() {
        showTimeoutOverlay()
        text(R.string.playback_retry)
            .performScrollTo()
            .assertIsDisplayed().clickTouchTarget()
        text(R.string.playback_close)
            .performScrollTo()
            .assertIsDisplayed().clickTouchTarget()
        assertEquals(1, calls(Action.Retry))
        assertEquals(1, calls(Action.Close))
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp")
    fun `landscape compact indicator keeps mode and controls reachable`() {
        showScreen(
            PlaybackUiState(
                title = "Arrival",
                phase = PlaybackUiPhase.Ready,
                durationMs = 100_000L,
                positionMs = 10_000L,
                mode = PlaybackMode.Hls,
                reason = PlaybackReason.ProbePending
            )
        )

        text(R.string.playback_modeLabel).assertDoesNotExist()
        description(R.string.playback_settingsOpenDescription)
            .assertIsDisplayed()
            .clickTouchTarget()
        text(R.string.playback_modeLabel).assertIsDisplayed()
        text(R.string.playback_modeAdaptive).assertIsDisplayed()
        text(R.string.playback_reasonProbePending).assertIsDisplayed()
        description(R.string.playback_settingsClose).performClick()
        description(R.string.playback_playDescription).assertIsDisplayed().clickTouchTarget()
        assertEquals(1, calls(Action.Toggle))
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp", fontScale = 1.5f)
    fun `landscape large font error overlay actions are reachable`() {
        showTimeoutOverlay()
        text(R.string.playback_retry)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        text(R.string.playback_close)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, calls(Action.Retry))
        assertEquals(1, calls(Action.Close))
    }

    @Test
    fun `status overlays and fallback expose polite live regions`() {
        showScreen(
            PlaybackUiState(
                title = "Arrival",
                phase = PlaybackUiPhase.Loading,
                mode = PlaybackMode.Direct,
                reason = PlaybackReason.DirectSupported
            )
        )
        assertLiveRegionExists()

        updateScreen {
            copy(
                phase = PlaybackUiPhase.Buffering,
                positionMs = 10_000L,
                durationMs = 100_000L,
                isPlaying = true
            )
        }
        assertLiveRegionExists()

        updateScreen {
            copy(
                phase = PlaybackUiPhase.Ended,
                positionMs = 100_000L,
                isPlaying = false
            )
        }
        text(R.string.playback_ended).assertIsDisplayed()
        assertLiveRegionExists()

        updateScreen {
            copy(
                phase = PlaybackUiPhase.Ready,
                mode = PlaybackMode.Hls,
                reason = PlaybackReason.PlaybackError,
                isFallback = true,
                positionMs = 10_000L
            )
        }
        text(R.string.playback_fallbackTitle).assertIsDisplayed()
        assertLiveRegionExists()

        updateScreen {
            copy(
                phase = PlaybackUiPhase.Failed(context.getString(R.string.playback_errorMessage)),
                isFallback = false
            )
        }
        text(R.string.playback_errorTitle).assertIsDisplayed()
        assertLiveRegionExists()
    }
}
