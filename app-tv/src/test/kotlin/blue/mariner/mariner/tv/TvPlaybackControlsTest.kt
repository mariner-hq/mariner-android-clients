package blue.mariner.mariner.tv

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import blue.mariner.mariner.tv.playback.TvPlaybackControlsHolder
import blue.mariner.mariner.tv.playback.TvPlaybackScreenContent
import blue.mariner.mariner.tv.playback.TvPlaybackUiPhase
import blue.mariner.mariner.tv.playback.TvPlaybackUiState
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
@Config(qualifiers = "w960dp-h540dp")
class TvPlaybackControlsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var virtualNowMs = 0L

    private fun controls(): TvPlaybackControlsHolder =
        TvPlaybackControlsHolder(clockMs = { virtualNowMs })

    private fun readyState(
        isPlaying: Boolean = true,
        positionMs: Long = 30_000L,
        phase: TvPlaybackUiPhase = TvPlaybackUiPhase.Ready,
        reason: PlaybackReason = PlaybackReason.DirectSupported
    ) = TvPlaybackUiState(
        itemId = "item-1",
        title = "Arrival",
        phase = phase,
        positionMs = positionMs,
        durationMs = 120_000L,
        isPlaying = isPlaying,
        mode = PlaybackMode.Direct,
        reason = reason
    )

    private fun advance(controls: TvPlaybackControlsHolder, deltaMs: Long) {
        virtualNowMs += deltaMs
        composeRule.runOnIdle { controls.onIdleTimeout() }
        composeRule.waitForIdle()
    }

    private fun assertHidden() {
        composeRule.onNodeWithText("Arrival").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_close))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_pause))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_seekForward))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_seekBarDescription, "0:30", "2:00")
        ).assertDoesNotExist()
    }

    private fun assertVisible() {
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_close))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_seekForward))
            .assertIsDisplayed()
    }

    @Test
    fun `ready playing hides chrome at idle timeout without progress ticks resetting it`() {
        val controls = controls()
        var uiState by mutableStateOf(readyState())
        composeRule.setContent {
            MarinerTheme {
                TvPlaybackScreenContent(
                    state = uiState,
                    onClose = {},
                    onRetry = {},
                    onReplay = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    controls = controls,
                    touchExplorationEnabled = false
                )
            }
        }
        composeRule.waitForIdle()
        assertVisible()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_pause))
            .assertIsFocused()

        advance(controls, 2_000L)
        assertVisible()
        composeRule.runOnIdle { uiState = uiState.copy(positionMs = 40_000L) }
        composeRule.waitForIdle()
        advance(controls, 999L)
        assertVisible()
        advance(controls, 1L)
        assertHidden()
        advance(controls, 60_000L)
        assertHidden()
    }

    @Test
    fun `directional reveal restores pause focus without activating controls`() {
        val controls = controls()
        var toggles = 0
        var seeks = 0
        composeRule.setContent {
            MarinerTheme {
                TvPlaybackScreenContent(
                    state = readyState(),
                    onClose = {},
                    onRetry = {},
                    onReplay = {},
                    onTogglePlayPause = { toggles += 1 },
                    onSeek = { seeks += 1 },
                    controls = controls,
                    touchExplorationEnabled = false
                )
            }
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        composeRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        assertVisible()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_pause))
            .assertIsFocused()
        assertEquals(0, toggles)
        assertEquals(0, seeks)
    }

    @Test
    fun `center reveal does not activate and an explicit center press toggles once`() {
        val controls = controls()
        var toggles = 0
        composeRule.setContent {
            MarinerTheme {
                TvPlaybackScreenContent(
                    state = readyState(),
                    onClose = {},
                    onRetry = {},
                    onReplay = {},
                    onTogglePlayPause = { toggles += 1 },
                    onSeek = {},
                    controls = controls,
                    touchExplorationEnabled = false
                )
            }
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        composeRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        assertVisible()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_pause))
            .assertIsFocused()
        assertEquals(0, toggles)

        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_pause))
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(1, toggles)
    }

    @Test
    fun `repeated reveal hide cycles and rapid input keep focus and reset idle time`() {
        val controls = controls()
        var toggles = 0
        composeRule.setContent {
            MarinerTheme {
                TvPlaybackScreenContent(
                    state = readyState(),
                    onClose = {},
                    onRetry = {},
                    onReplay = {},
                    onTogglePlayPause = { toggles += 1 },
                    onSeek = {},
                    controls = controls,
                    touchExplorationEnabled = false
                )
            }
        }
        composeRule.waitForIdle()
        repeat(3) {
            advance(controls, 3_000L)
            assertHidden()
            composeRule.onNode(isFocused()).performKeyInput {
                pressKey(Key.DirectionRight)
            }
            composeRule.waitForIdle()
            assertVisible()
            composeRule.onNodeWithText(context.getString(R.string.tvPlayback_pause))
                .assertIsFocused()
            composeRule.onNode(isFocused()).performKeyInput {
                pressKey(Key.DirectionRight)
                pressKey(Key.DirectionLeft)
                pressKey(Key.DirectionLeft)
            }
            composeRule.waitForIdle()
            advance(controls, 2_999L)
            assertVisible()
            advance(controls, 1L)
            assertHidden()
        }
        assertEquals(0, toggles)
    }

    @Test
    fun `pause buffering and error show controls and keep them visible`() {
        val controls = controls()
        var uiState by mutableStateOf(readyState())
        composeRule.setContent {
            MarinerTheme {
                TvPlaybackScreenContent(
                    state = uiState,
                    onClose = {},
                    onRetry = {},
                    onReplay = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    controls = controls,
                    touchExplorationEnabled = false
                )
            }
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        composeRule.runOnIdle { uiState = uiState.copy(isPlaying = false) }
        composeRule.waitForIdle()
        assertVisible()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_play))
            .assertIsDisplayed()
            .assertIsFocused()
        advance(controls, 60_000L)
        assertVisible()

        composeRule.runOnIdle { uiState = readyState() }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        composeRule.runOnIdle {
            uiState = readyState(phase = TvPlaybackUiPhase.Buffering)
        }
        composeRule.waitForIdle()
        assertVisible()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_buffering))
            .assertIsDisplayed()
        advance(controls, 60_000L)
        assertVisible()

        composeRule.runOnIdle { uiState = readyState() }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        val message = context.getString(R.string.tvErrors_timeout)
        composeRule.runOnIdle {
            uiState = readyState(phase = TvPlaybackUiPhase.Failed(message))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_errorTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_retry))
            .assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_close))
            .assertIsDisplayed()
        advance(controls, 60_000L)
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_close))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_retry))
            .assertIsDisplayed()
    }

    @Test
    fun `fallback notice keeps controls visible`() {
        val controls = controls()
        val uiState = readyState(reason = PlaybackReason.PlaybackError)
        composeRule.setContent {
            MarinerTheme {
                TvPlaybackScreenContent(
                    state = uiState,
                    onClose = {},
                    onRetry = {},
                    onReplay = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    controls = controls,
                    touchExplorationEnabled = false
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_fallbackNotice))
            .assertIsDisplayed()
        advance(controls, 60_000L)
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_fallbackNotice))
            .assertIsDisplayed()
        assertVisible()
    }

    @Test
    fun `back closes while controls are hidden and close works after reveal`() {
        val controls = controls()
        var closes = 0
        val owner = TestBackDispatcherOwner()
        val backInput = TestBackInput()
        owner.navigationEventDispatcher.addInput(backInput)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides owner
            ) {
                MarinerTheme {
                    BackHandler { closes += 1 }
                    TvPlaybackScreenContent(
                        state = readyState(),
                        onClose = { closes += 1 },
                        onRetry = {},
                        onReplay = {},
                        onTogglePlayPause = {},
                        onSeek = {},
                        controls = controls,
                        touchExplorationEnabled = false
                    )
                }
            }
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()
        composeRule.runOnIdle { backInput.pressBack() }
        composeRule.waitForIdle()
        assertEquals(1, closes)

        composeRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_pause))
            .assertIsFocused()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_close))
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(2, closes)
    }

    @Test
    fun `media keys stay active while hidden and reveal chrome`() {
        val controls = controls()
        var toggles = 0
        val seeks = mutableListOf<Long>()
        composeRule.setContent {
            MarinerTheme {
                TvPlaybackScreenContent(
                    state = readyState(),
                    onClose = {},
                    onRetry = {},
                    onReplay = {},
                    onTogglePlayPause = { toggles += 1 },
                    onSeek = { seeks += it },
                    controls = controls,
                    touchExplorationEnabled = false
                )
            }
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        composeRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.MediaPlayPause)
        }
        composeRule.waitForIdle()
        assertEquals(1, toggles)
        assertVisible()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_pause))
            .assertIsFocused()

        advance(controls, 3_000L)
        assertHidden()
        composeRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.MediaFastForward)
        }
        composeRule.waitForIdle()
        assertEquals(listOf(40_000L), seeks)
        assertVisible()

        advance(controls, 3_000L)
        assertHidden()
        composeRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.MediaRewind)
        }
        composeRule.waitForIdle()
        assertEquals(listOf(40_000L, 20_000L), seeks)
        assertVisible()
    }

    @Test
    fun `touch exploration keeps controls visible for the extended timeout`() {
        val controls = controls()
        composeRule.setContent {
            MarinerTheme {
                TvPlaybackScreenContent(
                    state = readyState(),
                    onClose = {},
                    onRetry = {},
                    onReplay = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    controls = controls,
                    touchExplorationEnabled = true
                )
            }
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertVisible()
        advance(controls, 6_999L)
        assertVisible()
        advance(controls, 1L)
        assertHidden()

        composeRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        assertVisible()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_pause))
            .assertIsFocused()
    }

    @Test
    fun `revealed controls keep slider seek and exit remotely reachable`() {
        val controls = controls()
        val seeks = mutableListOf<Long>()
        var closes = 0
        composeRule.setContent {
            MarinerTheme {
                TvPlaybackScreenContent(
                    state = readyState(),
                    onClose = { closes += 1 },
                    onRetry = {},
                    onReplay = {},
                    onTogglePlayPause = {},
                    onSeek = { seeks += it },
                    controls = controls,
                    touchExplorationEnabled = false
                )
            }
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()
        composeRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_pause))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_seekForward))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(listOf(40_000L), seeks)

        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_seekForward))
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        val seekDescription = context.getString(
            R.string.tvPlayback_seekBarDescription,
            "0:30",
            "2:00"
        )
        composeRule.onNodeWithContentDescription(seekDescription)
            .assertIsFocused()
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                setProgress(0.75f)
            }
        composeRule.waitForIdle()
        assertTrue(seeks.contains(90_000L))

        composeRule.onNodeWithContentDescription(seekDescription)
            .performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_close))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(1, closes)
    }

    private class TestBackDispatcherOwner : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher = NavigationEventDispatcher()
    }

    private class TestBackInput : NavigationEventInput() {
        fun pressBack() {
            dispatchOnBackCompleted()
        }
    }
}
