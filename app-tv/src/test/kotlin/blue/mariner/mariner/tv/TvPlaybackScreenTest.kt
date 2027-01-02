package blue.mariner.mariner.tv

import android.content.Context
import androidx.activity.ComponentDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.NativeOption
import blue.mariner.mariner.core.playback.NativeSetting
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import blue.mariner.mariner.tv.playback.TvPlaybackScreen
import blue.mariner.mariner.tv.playback.TvPlaybackUiPhase
import blue.mariner.mariner.tv.playback.TvPlaybackUiState
import blue.mariner.mariner.tv.playback.formatPlaybackTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvPlaybackScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `player settings select native tracks and return focus without closing playback`() {
        val audio = NativeOption(
            NativeSetting.Audio,
            false,
            2,
            "fr",
            "Director",
            serverAudioIndex = 17,
            commentary = true
        )
        val text = NativeOption(NativeSetting.Captions, false, 1, label = "English CC")
        val changes = mutableListOf<NativeOption>()
        composeRule.setContent {
            MarinerTheme {
                TvPlaybackScreen(
                    state = TvPlaybackUiState(
                        phase = TvPlaybackUiPhase.Ready,
                        isPlaying = true,
                        nativeOptions = listOf(audio, text)
                    ),
                    onClose = { error("Unexpected close") },
                    onRetry = {},
                    onReplay = {},
                    onSeek = { error("Unexpected seek") },
                    onTogglePlayPause = { error("Unexpected pause") },
                    onNativeOption = { changes.add(it) }
                )
            }
        }
        val settings = composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_settingsTitle)
        )
        composeRule.pressFocused(Key.DirectionUp)
        settings.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        val commentary = composeRule.onNodeWithText("Commentary", substring = true)
        commentary.performKeyInput { pressKey(Key.DirectionDown) }
        commentary.assertIsFocused().performKeyInput {
            pressKey(Key.DirectionCenter)
            pressKey(Key.DirectionDown)
        }
        composeRule.onNodeWithText("English CC", substring = true)
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertEquals(listOf(audio, text), changes) }
        composeRule.onNodeWithText(
            context.getString(R.string.tvPlayback_settingsTitle)
        ).assertExists()
        val dialog = checkNotNull(ShadowDialog.getLatestDialog() as? ComponentDialog)
        composeRule.runOnUiThread { dialog.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        settings.assertIsFocused()
    }

    @Composable
    private fun PlaybackScreen(
        state: TvPlaybackUiState,
        onClose: () -> Unit = {},
        onRetry: () -> Unit = {},
        onReplay: () -> Unit = {},
        onTogglePlayPause: () -> Unit = {},
        onSeek: (Long) -> Unit = {}
    ) {
        MarinerTheme {
            TvPlaybackScreen(
                state = state,
                onClose = onClose,
                onRetry = onRetry,
                onReplay = onReplay,
                onTogglePlayPause = onTogglePlayPause,
                onSeek = onSeek
            )
        }
    }

    @Test
    fun `loading state shows title loading and close action`() {
        var closes = 0
        composeRule.setContent {
            PlaybackScreen(
                state = TvPlaybackUiState(
                    itemId = "item-1",
                    title = "Arrival",
                    phase = TvPlaybackUiPhase.Loading,
                    positionMs = 30_000L,
                    durationMs = 120_000L,
                    mode = PlaybackMode.Direct,
                    reason = PlaybackReason.DirectSupported
                ),
                onClose = { closes += 1 }
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_closePlayer)
        )
            .assertIsDisplayed()
            .assertIsFocused()
            .performClick()
        assertEquals(1, closes)
    }

    @Test
    fun `ready state exposes controls time slider seek and play pause focus`() {
        var toggles = 0
        val seeks = mutableListOf<Long>()
        composeRule.setContent {
            PlaybackScreen(
                state = TvPlaybackUiState(
                    itemId = "item-1",
                    title = "Arrival",
                    phase = TvPlaybackUiPhase.Ready,
                    positionMs = 30_000L,
                    durationMs = 120_000L,
                    isPlaying = false,
                    mode = PlaybackMode.Hls,
                    reason = PlaybackReason.ProbePending
                ),
                onTogglePlayPause = { toggles += 1 },
                onSeek = { seeks += it }
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_modeAdaptive))
            .assertIsDisplayed()
        composeRule.onNodeWithText("0:30").assertIsDisplayed()
        composeRule.onNodeWithText("2:00").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_seekBackward)
        )
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_seekForward)
        )
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(listOf(20_000L, 40_000L), seeks)

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_playDescription)
        )
            .assertIsDisplayed()
            .assertIsFocused()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, toggles)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_playDescription)
        ).assertIsDisplayed()

        val seekDescription = context.getString(
            R.string.tvPlayback_seekBarDescription,
            "0:30",
            "2:00"
        )
        composeRule.onNodeWithContentDescription(seekDescription)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                setProgress(0.75f)
            }
        composeRule.waitForIdle()
        assertTrue(seeks.contains(90_000L))
    }

    @Test
    fun `buffering state keeps controls and shows buffering overlay`() {
        var toggles = 0
        composeRule.setContent {
            PlaybackScreen(
                state = TvPlaybackUiState(
                    title = "Arrival",
                    phase = TvPlaybackUiPhase.Buffering,
                    positionMs = 10_000L,
                    durationMs = 100_000L,
                    isPlaying = true,
                    mode = PlaybackMode.Direct,
                    reason = PlaybackReason.DirectSupported
                ),
                onTogglePlayPause = { toggles += 1 }
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_buffering))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_bufferingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        )
            .performClick()
        assertEquals(1, toggles)
    }

    @Test
    fun `ended state shows replay and focuses it`() {
        var replays = 0
        composeRule.setContent {
            PlaybackScreen(
                state = TvPlaybackUiState(
                    title = "Arrival",
                    phase = TvPlaybackUiPhase.Ended,
                    positionMs = 120_000L,
                    durationMs = 120_000L,
                    mode = PlaybackMode.Direct,
                    reason = PlaybackReason.DirectSupported
                ),
                onReplay = { replays += 1 }
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_ended))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_endedMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_replay))
            .assertIsFocused()
            .performClick()
        assertEquals(1, replays)
    }

    @Test
    fun `error state renders localized message retry and close without fallback notice`() {
        var retries = 0
        var closes = 0
        val message = context.getString(R.string.tvErrors_timeout)
        composeRule.setContent {
            PlaybackScreen(
                state = TvPlaybackUiState(
                    title = "Arrival",
                    phase = TvPlaybackUiPhase.Failed(message),
                    reason = PlaybackReason.PlaybackError
                ),
                onClose = { closes += 1 },
                onRetry = { retries += 1 }
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_errorTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_fallbackNotice))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_retry))
            .assertIsFocused()
            .performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_closePlayer)
        )
            .performClick()
        assertEquals(1, retries)
        assertEquals(1, closes)
    }

    @Test
    fun `fallback notice appears while adaptive fallback is loading or ready`() {
        var phase by mutableStateOf<TvPlaybackUiPhase>(
            TvPlaybackUiPhase.Loading
        )
        composeRule.setContent {
            PlaybackScreen(
                state = TvPlaybackUiState(
                    itemId = "item-1",
                    title = "Arrival",
                    phase = phase,
                    durationMs = 120_000L,
                    mode = PlaybackMode.Hls,
                    reason = PlaybackReason.PlaybackError
                )
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_fallbackNotice))
            .assertIsDisplayed()
        composeRule.runOnIdle { phase = TvPlaybackUiPhase.Ready }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_fallbackNotice))
            .assertIsDisplayed()
        composeRule.runOnIdle { phase = TvPlaybackUiPhase.Failed("failed") }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_fallbackNotice))
            .assertDoesNotExist()
    }

    @Test
    fun `large font wraps a long playback title and keeps controls usable`() {
        val longTitle = "A very long film title that should wrap across lines on a large font " +
            "television layout without hiding the close or play controls"
        var toggles = 0
        composeRule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(density = 1f, fontScale = 2f)
            ) {
                PlaybackScreen(
                    state = TvPlaybackUiState(
                        itemId = "item-1",
                        title = longTitle,
                        phase = TvPlaybackUiPhase.Ready,
                        positionMs = 30_000L,
                        durationMs = 120_000L,
                        isPlaying = true,
                        mode = PlaybackMode.Hls,
                        reason = PlaybackReason.ProbePending
                    ),
                    onTogglePlayPause = { toggles += 1 }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(longTitle).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_closePlayer)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        )
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, toggles)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        ).assertIsDisplayed()
    }

    @Test
    fun `time formatter handles minutes hours and clamps negative values`() {
        assertEquals("0:00", formatPlaybackTime(-5_000L))
        assertEquals("0:30", formatPlaybackTime(30_000L))
        assertEquals("2:00", formatPlaybackTime(120_000L))
        assertEquals("1:01:01", formatPlaybackTime(3_661_000L))
    }
}
