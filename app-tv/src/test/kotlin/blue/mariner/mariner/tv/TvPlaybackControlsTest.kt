package blue.mariner.mariner.tv

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.AccessibilityManager as ComposeAccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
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
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import blue.mariner.mariner.core.testing.BackDispatcherFixture
import blue.mariner.mariner.tv.playback.TvPlaybackControlsHolder
import blue.mariner.mariner.tv.playback.TvPlaybackScreen
import blue.mariner.mariner.tv.playback.TvPlaybackScreenContent
import blue.mariner.mariner.tv.playback.TvPlaybackUiPhase
import blue.mariner.mariner.tv.playback.TvPlaybackUiState
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvPlaybackControlsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val accessibilityManager = RecordingAccessibilityManager()
    private var virtualNowMs = 0L

    private fun controls(): TvPlaybackControlsHolder =
        TvPlaybackControlsHolder(clockMs = { virtualNowMs })

    private fun setPlaybackContent(
        accessibility: ComposeAccessibilityManager = accessibilityManager,
        content: @Composable () -> Unit
    ) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAccessibilityManager provides accessibility) {
                MarinerTheme {
                    content()
                }
            }
        }
    }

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
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_closePlayer)
        )
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        )
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_seekForward)
        )
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_seekBarDescription, "0:30", "2:00")
        ).assertDoesNotExist()
    }

    private fun assertVisible() {
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_closePlayer)
        )
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_seekForward)
        )
            .assertIsDisplayed()
    }

    @Test
    fun `ready playing hides chrome at idle timeout without progress ticks resetting it`() {
        val controls = controls()
        var uiState by mutableStateOf(readyState())
        setPlaybackContent {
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
        composeRule.waitForIdle()
        assertVisible()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        )
            .assertIsFocused()
        assertTrue(accessibilityManager.requestedTimeouts.isNotEmpty())
        assertTrue(accessibilityManager.requestedTimeouts.all { it == 3_000L })
        assertTrue(accessibilityManager.lastContainsText)
        assertTrue(accessibilityManager.lastContainsControls)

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
        setPlaybackContent {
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
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        composeRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        assertVisible()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        )
            .assertIsFocused()
        assertEquals(0, toggles)
        assertEquals(0, seeks)
    }

    @Test
    fun `held center reveal does not activate and an explicit center press toggles once`() {
        val controls = controls()
        var toggles = 0
        setPlaybackContent {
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
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        composeRule.onNode(isFocused()).performKeyInput {
            keyDown(Key.DirectionCenter)
            advanceEventTime(1_000L)
            keyUp(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        assertVisible()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        )
            .assertIsFocused()
        assertEquals(0, toggles)

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        )
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(1, toggles)
    }

    @Test
    fun `repeated reveal hide cycles and rapid input keep focus and reset idle time`() {
        val controls = controls()
        var toggles = 0
        setPlaybackContent {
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
        composeRule.waitForIdle()
        repeat(3) {
            advance(controls, 3_000L)
            assertHidden()
            composeRule.onNode(isFocused()).performKeyInput {
                pressKey(Key.DirectionRight)
            }
            composeRule.waitForIdle()
            assertVisible()
            composeRule.onNodeWithContentDescription(
                context.getString(R.string.tvPlayback_pauseDescription)
            )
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
        setPlaybackContent {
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
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        composeRule.runOnIdle { uiState = uiState.copy(isPlaying = false) }
        composeRule.waitForIdle()
        assertVisible()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_playDescription)
        )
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
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_closePlayer)
        )
            .assertIsDisplayed()
        advance(controls, 60_000L)
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_closePlayer)
        )
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_retry))
            .assertIsDisplayed()
    }

    @Test
    fun `steady playing fallback shows notice then auto hides after readable interval`() {
        val controls = controls()
        val uiState = readyState(reason = PlaybackReason.PlaybackError)
        val notice = context.getString(R.string.tvPlayback_fallbackNotice)
        setPlaybackContent {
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
        composeRule.waitForIdle()
        composeRule.onNodeWithText(notice).assertIsDisplayed()
        assertVisible()
        assertTrue(accessibilityManager.requestedTimeouts.isNotEmpty())
        assertTrue(
            accessibilityManager.requestedTimeouts.all {
                it == TvPlaybackControlsHolder.FALLBACK_NOTICE_TIMEOUT_MS
            }
        )

        advance(controls, TvPlaybackControlsHolder.FALLBACK_NOTICE_TIMEOUT_MS - 1)
        composeRule.onNodeWithText(notice).assertIsDisplayed()
        assertVisible()
        advance(controls, 1)
        assertHidden()
        composeRule.onNodeWithText(notice).assertDoesNotExist()

        composeRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        assertVisible()
        composeRule.onNodeWithText(notice).assertIsDisplayed()
        advance(controls, TvPlaybackControlsHolder.FALLBACK_NOTICE_TIMEOUT_MS - 1)
        composeRule.onNodeWithText(notice).assertIsDisplayed()
        advance(controls, 1)
        assertHidden()
        composeRule.onNodeWithText(notice).assertDoesNotExist()
    }

    @Test
    fun `fallback transition from hidden playback reveals notice for readable interval`() {
        val controls = controls()
        var uiState by mutableStateOf(readyState())
        val notice = context.getString(R.string.tvPlayback_fallbackNotice)
        setPlaybackContent {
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
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        composeRule.runOnIdle {
            uiState = uiState.copy(reason = PlaybackReason.PlaybackError)
        }
        composeRule.waitForIdle()
        assertVisible()
        composeRule.onNodeWithText(notice).assertIsDisplayed()
        advance(controls, TvPlaybackControlsHolder.FALLBACK_NOTICE_TIMEOUT_MS - 1)
        composeRule.onNodeWithText(notice).assertIsDisplayed()
        advance(controls, 1)
        assertHidden()
        composeRule.onNodeWithText(notice).assertDoesNotExist()
    }

    @Test
    fun `back closes while controls are hidden and close works after reveal`() {
        val controls = controls()
        var closes = 0
        val owner = BackDispatcherFixture()
        setPlaybackContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides owner
            ) {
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
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()
        composeRule.runOnIdle { owner.pressBack() }
        composeRule.waitForIdle()
        assertEquals(1, closes)

        composeRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        )
            .assertIsFocused()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_closePlayer)
        )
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
        setPlaybackContent {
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
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        composeRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.MediaPlayPause)
        }
        composeRule.waitForIdle()
        assertEquals(1, toggles)
        assertVisible()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        )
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
    fun `held media play pause key repeats do not multiply toggles`() {
        val controls = controls()
        var toggles = 0
        setPlaybackContent {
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
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        composeRule.onNode(isFocused()).performKeyInput {
            keyDown(Key.MediaPlayPause)
            advanceEventTime(1_500L)
            keyUp(Key.MediaPlayPause)
        }
        composeRule.waitForIdle()
        assertEquals(1, toggles)
        assertVisible()
    }

    @Test
    fun `enabling exploration during hidden playback reveals controls and prevents auto hide`() {
        val controls = controls()
        var touchExplorationEnabled by mutableStateOf(false)
        setPlaybackContent {
            TvPlaybackScreenContent(
                state = readyState(),
                onClose = {},
                onRetry = {},
                onReplay = {},
                onTogglePlayPause = {},
                onSeek = {},
                controls = controls,
                touchExplorationEnabled = touchExplorationEnabled
            )
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        composeRule.runOnIdle { touchExplorationEnabled = true }
        composeRule.waitForIdle()
        assertVisible()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        )
            .assertIsFocused()
        advance(controls, 60_000L)
        assertVisible()

        composeRule.runOnIdle { touchExplorationEnabled = false }
        composeRule.waitForIdle()
        advance(controls, 2_999L)
        assertVisible()
        advance(controls, 1L)
        assertHidden()
    }

    @Test
    fun `non-touch-exploration respects system recommended controls timeout`() {
        val controls = controls()
        val recommended = RecordingAccessibilityManager().apply {
            recommendedTimeout = { original -> original + 4_000L }
        }
        setPlaybackContent(accessibility = recommended) {
            TvPlaybackScreenContent(
                state = readyState(),
                onClose = {},
                onRetry = {},
                onReplay = {},
                onTogglePlayPause = {},
                onSeek = {},
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        assertTrue(recommended.requestedTimeouts.isNotEmpty())
        assertTrue(recommended.requestedTimeouts.all { it == 3_000L })
        assertTrue(recommended.lastContainsText)
        assertTrue(recommended.lastContainsControls)
        advance(controls, 6_999L)
        assertVisible()
        advance(controls, 1L)
        assertHidden()
    }

    @Test
    fun `disabling touch exploration recalculates recommended timeout on same provider`() {
        val controls = controls()
        var touchExplorationEnabled by mutableStateOf(true)
        val recommended = RecordingAccessibilityManager().apply {
            recommendedTimeout = { original ->
                if (touchExplorationEnabled) Long.MAX_VALUE else original
            }
        }
        setPlaybackContent(accessibility = recommended) {
            TvPlaybackScreenContent(
                state = readyState(),
                onClose = {},
                onRetry = {},
                onReplay = {},
                onTogglePlayPause = {},
                onSeek = {},
                controls = controls,
                touchExplorationEnabled = touchExplorationEnabled
            )
        }
        composeRule.waitForIdle()
        assertVisible()
        assertEquals(listOf(3_000L), recommended.requestedTimeouts)
        advance(controls, 60_000L)
        assertVisible()

        composeRule.runOnIdle { touchExplorationEnabled = false }
        composeRule.waitForIdle()
        assertEquals(listOf(3_000L, 3_000L), recommended.requestedTimeouts)
        advance(controls, 2_999L)
        assertVisible()
        advance(controls, 1L)
        assertHidden()
    }

    @Test
    fun `production touch exploration listener recalculates timeout and hides controls`() {
        val androidAccessibilityManager =
            context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        Shadows.shadowOf(androidAccessibilityManager).setTouchExplorationEnabled(true)
        val recommended = RecordingAccessibilityManager().apply {
            recommendedTimeout = { original ->
                if (androidAccessibilityManager.isTouchExplorationEnabled) {
                    Long.MAX_VALUE
                } else {
                    original
                }
            }
        }
        setPlaybackContent(accessibility = recommended) {
            TvPlaybackScreen(
                state = readyState(),
                onClose = {},
                onRetry = {},
                onReplay = {},
                onTogglePlayPause = {},
                onSeek = {}
            )
        }
        composeRule.waitForIdle()
        assertVisible()
        assertEquals(listOf(3_000L), recommended.requestedTimeouts)
        ShadowSystemClock.advanceBy(Duration.ofMillis(60_000L))
        composeRule.waitForIdle()
        assertVisible()

        composeRule.runOnIdle {
            Shadows.shadowOf(androidAccessibilityManager).setTouchExplorationEnabled(false)
        }
        composeRule.waitForIdle()
        assertEquals(listOf(3_000L, 3_000L), recommended.requestedTimeouts)
        ShadowSystemClock.advanceBy(Duration.ofMillis(3_000L))
        composeRule.mainClock.advanceTimeBy(3_000L)
        composeRule.waitForIdle()
        assertHidden()
    }

    @Test
    fun `revealed controls keep slider seek and exit remotely reachable`() {
        val controls = controls()
        val seeks = mutableListOf<Long>()
        var closes = 0
        setPlaybackContent {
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
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()
        composeRule.onNode(isFocused()).performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        )
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_seekForward)
        )
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(listOf(40_000L), seeks)

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_seekForward)
        )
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
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_closePlayer)
        )
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(1, closes)
    }

    private class RecordingAccessibilityManager : ComposeAccessibilityManager {
        var recommendedTimeout: (Long) -> Long = { it }
        val requestedTimeouts = mutableListOf<Long>()
        var lastContainsIcons = false
        var lastContainsText = false
        var lastContainsControls = false

        override fun calculateRecommendedTimeoutMillis(
            originalTimeoutMillis: Long,
            containsIcons: Boolean,
            containsText: Boolean,
            containsControls: Boolean
        ): Long {
            requestedTimeouts += originalTimeoutMillis
            lastContainsIcons = containsIcons
            lastContainsText = containsText
            lastContainsControls = containsControls
            return recommendedTimeout(originalTimeoutMillis)
        }
    }
}
