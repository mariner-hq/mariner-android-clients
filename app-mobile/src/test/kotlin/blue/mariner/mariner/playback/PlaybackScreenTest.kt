package blue.mariner.mariner.playback

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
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
class PlaybackScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loading state shows title mode explanation loading and close action`() {
        var closes = 0
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        itemId = "item-1",
                        title = "Arrival",
                        phase = PlaybackUiPhase.Loading,
                        positionMs = 30_000L,
                        durationMs = 100_000L,
                        mode = PlaybackMode.Direct,
                        reason = PlaybackReason.DirectSupported
                    ),
                    onClose = { closes += 1 },
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {}
                )
            }
        }

        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_modeLabel))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_modeLabel))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_modeDirect))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_reasonDirectSupported))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsClose))
            .performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_close))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, closes)
    }

    @Test
    fun `ready state exposes mode explanation accessible controls and seek`() {
        var toggles = 0
        val seeks = mutableListOf<Long>()
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        itemId = "item-1",
                        title = "Arrival",
                        phase = PlaybackUiPhase.Ready,
                        positionMs = 30_000L,
                        durationMs = 120_000L,
                        isPlaying = false,
                        mode = PlaybackMode.Hls,
                        reason = PlaybackReason.ProbePending
                    ),
                    onClose = {},
                    onRetry = {},
                    onTogglePlayPause = { toggles += 1 },
                    onSeek = { seeks += it },
                    onReplay = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.playback_modeAdaptive))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_modeAdaptive))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_reasonProbePending))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsClose))
            .performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        )
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, toggles)
        composeRule.onNodeWithText("0:30").assertIsDisplayed()
        composeRule.onNodeWithText("2:00").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_play))
            .assertIsDisplayed().performClick()
        assertEquals(2, toggles)
        listOf(R.string.party_goBack10, R.string.party_goForward10).forEach {
            composeRule.onNodeWithContentDescription(context.getString(it))
                .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        }
        assertEquals(listOf(20_000L, 40_000L), seeks)
        val seekDescription = context.getString(
            R.string.playback_seekDescription,
            "0:30",
            "2:00"
        )
        composeRule.onNodeWithContentDescription(seekDescription)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                setProgress(0.75f)
            }
        composeRule.waitForIdle()
        assertTrue(seeks.isNotEmpty())
        assertEquals(90_000L, seeks.last())
    }

    @Test
    fun `buffering state keeps controls and shows buffering overlay`() {
        var toggles = 0
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        title = "Arrival",
                        phase = PlaybackUiPhase.Buffering,
                        durationMs = 100_000L,
                        positionMs = 10_000L,
                        isPlaying = true,
                        mode = PlaybackMode.Direct,
                        reason = PlaybackReason.DirectSupported
                    ),
                    onClose = {},
                    onRetry = {},
                    onTogglePlayPause = { toggles += 1 },
                    onSeek = {},
                    onReplay = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.playback_buffering))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_bufferingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_pauseDescription)
        )
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, toggles)
    }

    @Test
    fun `error state renders localized message retry and close`() {
        var retries = 0
        var closes = 0
        val message = context.getString(R.string.errors_timeout)
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        title = "Arrival",
                        phase = PlaybackUiPhase.Failed(message)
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
            .assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_retry))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_close))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
        assertEquals(1, closes)
    }

    @Test
    fun `ended state renders replay action`() {
        var replays = 0
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        title = "Arrival",
                        phase = PlaybackUiPhase.Ended,
                        durationMs = 100_000L,
                        positionMs = 100_000L,
                        mode = PlaybackMode.Direct,
                        reason = PlaybackReason.DirectSupported
                    ),
                    onClose = {},
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = { replays += 1 }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.playback_ended))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_endedMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_replay))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, replays)
    }

    @Test
    fun `fallback state shows adaptive mode and fallback explanation`() {
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        title = "Arrival",
                        phase = PlaybackUiPhase.Ready,
                        durationMs = 100_000L,
                        mode = PlaybackMode.Hls,
                        reason = PlaybackReason.PlaybackError,
                        isFallback = true
                    ),
                    onClose = {},
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.playback_modeAdaptive))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.playback_fallbackTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_fallbackMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_modeAdaptive))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_reasonProbeFailed))
            .assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized playback strings`() {
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        title = "Arrival",
                        phase = PlaybackUiPhase.Ready,
                        durationMs = 100_000L,
                        positionMs = 10_000L,
                        mode = PlaybackMode.Direct,
                        reason = PlaybackReason.DirectSupported
                    ),
                    onClose = {},
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_modeLabel))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_modeDirect))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_reasonDirectSupported))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsClose))
            .performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_close))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Playback mode").assertDoesNotExist()
        composeRule.onNodeWithText("Play").assertDoesNotExist()
    }
}
