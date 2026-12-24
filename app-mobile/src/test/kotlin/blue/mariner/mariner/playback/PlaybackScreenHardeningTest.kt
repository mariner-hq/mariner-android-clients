package blue.mariner.mariner.playback

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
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
@Config(qualifiers = "w360dp-h640dp")
class PlaybackScreenHardeningTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `unknown duration shows indeterminate total without seek controls`() {
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        title = "Live",
                        phase = PlaybackUiPhase.Ready,
                        positionMs = 30_000L,
                        durationMs = 0L,
                        mode = PlaybackMode.Hls,
                        reason = PlaybackReason.ProbePending
                    ),
                    onClose = {},
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {}
                )
            }
        }

        composeRule.onNodeWithText("0:30").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_durationUnknown))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.party_goForward10))
            .assertDoesNotExist()
        val progressNodes = composeRule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        ).fetchSemanticsNodes()
        assertTrue(progressNodes.isEmpty())
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).assertIsDisplayed()
    }

    @Test
    fun `hdr requested with sdr tone mapped delivery shows honest indicator`() {
        var state by mutableStateOf(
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
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = state,
                    onClose = {},
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.playback_hdrToneMapped))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_hdrToneMapped))
            .assertIsDisplayed()

        composeRule.runOnUiThread { state = state.copy(deliveredMode = "hdr") }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_hdrToneMapped))
            .assertDoesNotExist()

        composeRule.runOnUiThread {
            state = state.copy(hdrRequested = false, deliveredMode = "sdr_tone_mapped")
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_hdrToneMapped))
            .assertDoesNotExist()

        composeRule.runOnUiThread {
            state = state.copy(hdrRequested = true, deliveredMode = null)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_hdrToneMapped))
            .assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp", fontScale = 2.0f)
    fun `narrow large font error overlay wraps actions and remains reachable`() {
        var retries = 0
        var closes = 0
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        title = "Arrival",
                        phase = PlaybackUiPhase.Failed(context.getString(R.string.errors_timeout))
                    ),
                    onClose = { closes += 1 },
                    onRetry = { retries += 1 },
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.playback_errorTitle))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_retry))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_close))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
        assertEquals(1, closes)
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp")
    fun `landscape compact indicator keeps mode and controls reachable`() {
        var toggles = 0
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        title = "Arrival",
                        phase = PlaybackUiPhase.Ready,
                        durationMs = 100_000L,
                        positionMs = 10_000L,
                        mode = PlaybackMode.Hls,
                        reason = PlaybackReason.ProbePending
                    ),
                    onClose = {},
                    onRetry = {},
                    onTogglePlayPause = { toggles += 1 },
                    onSeek = {},
                    onReplay = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.playback_modeLabel))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_modeLabel))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_modeAdaptive))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_reasonProbePending))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsClose))
            .performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, toggles)
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp", fontScale = 1.5f)
    fun `landscape large font error overlay actions are reachable`() {
        var retries = 0
        var closes = 0
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        title = "Arrival",
                        phase = PlaybackUiPhase.Failed(context.getString(R.string.errors_timeout))
                    ),
                    onClose = { closes += 1 },
                    onRetry = { retries += 1 },
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.playback_errorTitle))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_retry))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_close))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, retries)
        assertEquals(1, closes)
    }

    @Test
    fun `status overlays and fallback expose polite live regions`() {
        var state by mutableStateOf(
            PlaybackUiState(
                title = "Arrival",
                phase = PlaybackUiPhase.Loading,
                mode = PlaybackMode.Direct,
                reason = PlaybackReason.DirectSupported
            )
        )
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = state,
                    onClose = {},
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {}
                )
            }
        }
        assertLiveRegionExists()

        composeRule.runOnUiThread {
            state = state.copy(
                phase = PlaybackUiPhase.Buffering,
                positionMs = 10_000L,
                durationMs = 100_000L,
                isPlaying = true
            )
        }
        composeRule.waitForIdle()
        assertLiveRegionExists()

        composeRule.runOnUiThread {
            state = state.copy(
                phase = PlaybackUiPhase.Ended,
                positionMs = 100_000L,
                isPlaying = false
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_ended))
            .assertIsDisplayed()
        assertLiveRegionExists()

        composeRule.runOnUiThread {
            state = state.copy(
                phase = PlaybackUiPhase.Ready,
                mode = PlaybackMode.Hls,
                reason = PlaybackReason.PlaybackError,
                isFallback = true,
                positionMs = 10_000L
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_fallbackTitle))
            .assertIsDisplayed()
        assertLiveRegionExists()

        composeRule.runOnUiThread {
            state = state.copy(
                phase = PlaybackUiPhase.Failed(context.getString(R.string.playback_errorMessage)),
                isFallback = false
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_errorTitle))
            .assertIsDisplayed()
        assertLiveRegionExists()
    }

    private fun assertLiveRegionExists() {
        val nodes = composeRule.onAllNodes(
            SemanticsMatcher.expectValue(
                SemanticsProperties.LiveRegion,
                LiveRegionMode.Polite
            )
        ).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty())
    }
}
