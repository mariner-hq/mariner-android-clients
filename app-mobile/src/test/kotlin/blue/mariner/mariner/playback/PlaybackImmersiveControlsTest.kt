package blue.mariner.mariner.playback

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import blue.mariner.mariner.R
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
internal class PlaybackImmersiveControlsTest : PlaybackControlsFixture() {
    @Test
    fun `steady idle hides overlay under progress ticks and tap reveals without activation`() {
        val controls = controls()
        var toggles = 0
        val seeks = mutableListOf<Long>()
        var uiState by mutableStateOf(
            playingVideo.copy(
                extras = PlaybackExtrasUi(
                    available = true,
                    subtitleOverlayText = "Hello caption"
                )
            )
        )
        setPlaybackContent {
            Player(
                controls,
                state = uiState,
                callbacks = playbackCallbacks.copy(
                    onTogglePlayPause = { toggles += 1 },
                    onSeek = { seeks += it }
                )
            )
        }
        composeRule.waitForIdle()
        assertTransportVisible()
        composeRule.onNodeWithText("Hello caption").assertIsDisplayed()
        val seekDescription = context.getString(
            R.string.playback_seekDescription,
            "0:30",
            "2:00"
        )
        composeRule.onNodeWithContentDescription(seekDescription).assertIsDisplayed()
        assertTrue(accessibilityManager.requestedTimeouts.isNotEmpty())
        assertTrue(
            accessibilityManager.requestedTimeouts.all {
                it == PlaybackControlsVisibility.DEFAULT_IDLE_TIMEOUT_MS
            }
        )
        assertTrue(accessibilityManager.lastContainsText)
        assertTrue(accessibilityManager.lastContainsControls)

        advance(controls, 2_000L)
        assertTransportVisible()
        composeRule.runOnIdle { uiState = uiState.copy(positionMs = 40_000L) }
        composeRule.waitForIdle()
        advance(controls, 999L)
        assertTransportVisible()
        advance(controls, 1L)
        assertTransportHidden()
        composeRule.onNodeWithText("Hello caption").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_seekDescription, "0:40", "2:00")
        ).assertDoesNotExist()

        composeRule.onRoot().performTouchInput { click() }
        composeRule.waitForIdle()
        assertTransportVisible()
        composeRule.onRoot().performTouchInput { click() }
        assertTransportHidden()
        composeRule.onRoot().performTouchInput { click() }
        assertTransportVisible()
        composeRule.onNodeWithText("Hello caption").assertIsDisplayed()
        assertEquals(0, toggles)
        assertTrue(seeks.isEmpty())
    }

    @Test
    fun `scrubbing holds overlay open and release seeks then restarts idle`() {
        val controls = controls()
        val seeks = mutableListOf<Long>()
        setPlaybackContent {
            Player(
                controls,
                callbacks = playbackCallbacks.copy(onSeek = { seeks += it })
            )
        }
        composeRule.waitForIdle()
        assertTransportVisible()
        val seekNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)
        )
        seekNode.performTouchInput {
            down(center)
            moveTo(Offset(center.x + width * 0.25f, center.y))
        }
        composeRule.waitForIdle()
        advance(controls, 5_000L)
        assertTransportVisible()
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performTouchInput { up() }
        composeRule.waitForIdle()
        assertTrue(seeks.isNotEmpty())
        assertTrue(seeks.last() > 30_000L)
        advance(controls, 2_999L)
        assertTransportVisible()
        advance(controls, 1L)
        assertTransportHidden()
    }

    @Test
    fun `paused and buffering states keep controls visible without auto hide`() {
        val controls = controls()
        var uiState by mutableStateOf(playingVideo)
        setPlaybackContent {
            Player(
                controls,
                state = uiState
            )
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertTransportHidden()

        composeRule.runOnIdle { uiState = uiState.copy(isPlaying = false) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).assertIsDisplayed()
        advance(controls, 60_000L)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).assertIsDisplayed()

        composeRule.runOnIdle { uiState = playingVideo }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertTransportHidden()

        composeRule.runOnIdle {
            uiState = playingVideo.copy(phase = PlaybackUiPhase.Buffering)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_buffering))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_pauseDescription)
        ).assertIsDisplayed()
        advance(controls, 60_000L)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_pauseDescription)
        ).assertIsDisplayed()
    }

    @Test
    fun `loading and failed states stay visible and retry recovers into steady playback`() {
        val controls = controls()
        var retries = 0
        var toggles = 0
        var uiState by mutableStateOf(
            PlaybackUiState(
                itemId = "item-1",
                title = "Arrival",
                phase = PlaybackUiPhase.Loading,
                mode = PlaybackMode.Direct,
                reason = PlaybackReason.DirectSupported
            )
        )
        setPlaybackContent {
            Player(
                controls,
                state = uiState,
                callbacks = playbackCallbacks.copy(
                    onRetry = { retries += 1 },
                    onTogglePlayPause = { toggles += 1 }
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_close))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_pauseDescription)
        ).assertDoesNotExist()
        advance(controls, 60_000L)
        composeRule.onNodeWithText(context.getString(R.string.playback_loading))
            .assertIsDisplayed()

        val message = context.getString(R.string.errors_timeout)
        composeRule.runOnIdle {
            uiState = playingVideo.copy(phase = PlaybackUiPhase.Failed(message))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_errorTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_retry))
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, retries)
        advance(controls, 60_000L)
        composeRule.onNodeWithText(context.getString(R.string.playback_retry))
            .assertIsDisplayed()

        composeRule.runOnIdle { uiState = playingVideo }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_pauseDescription)
        ).assertIsDisplayed()
        advance(controls, 3_000L)
        assertTransportHidden()
        composeRule.onRoot().performTouchInput { click() }
        composeRule.waitForIdle()
        assertTransportVisible()
        assertEquals(0, toggles)
    }

    @Test
    fun `touch exploration prevents auto hide and reveals hidden controls immediately`() {
        val controls = controls()
        var touchExplorationEnabled by mutableStateOf(false)
        setPlaybackContent {
            PlaybackScreenContent(
                state = playingVideo,
                callbacks = playbackCallbacks,
                controls = controls,
                touchExplorationEnabled = touchExplorationEnabled
            )
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertTransportHidden()

        composeRule.runOnIdle { touchExplorationEnabled = true }
        composeRule.waitForIdle()
        assertTransportVisible()
        advance(controls, 60_000L)
        assertTransportVisible()

        composeRule.runOnIdle { touchExplorationEnabled = false }
        composeRule.waitForIdle()
        advance(controls, 2_999L)
        assertTransportVisible()
        advance(controls, 1L)
        assertTransportHidden()
    }

    @Test
    fun `non touch exploration respects system recommended controls timeout`() {
        val controls = controls()
        val recommended = RecordingAccessibilityManager().apply {
            recommendedTimeout = { original -> original + 4_000L }
        }
        setPlaybackContent(accessibility = recommended) {
            Player(controls)
        }
        composeRule.waitForIdle()
        assertTrue(recommended.requestedTimeouts.isNotEmpty())
        assertTrue(
            recommended.requestedTimeouts.all {
                it == PlaybackControlsVisibility.DEFAULT_IDLE_TIMEOUT_MS
            }
        )
        assertTrue(recommended.lastContainsText)
        assertTrue(recommended.lastContainsControls)
        advance(controls, 6_999L)
        assertTransportVisible()
        advance(controls, 1L)
        assertTransportHidden()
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
            PlaybackScreen(
                state = playingVideo,
                onClose = {},
                onRetry = {},
                onTogglePlayPause = {},
                onSeek = {},
                onReplay = {}
            )
        }
        composeRule.waitForIdle()
        assertTransportVisible()
        assertEquals(listOf(3_000L), recommended.requestedTimeouts)
        ShadowSystemClock.advanceBy(Duration.ofMillis(60_000L))
        composeRule.waitForIdle()
        assertTransportVisible()

        composeRule.runOnIdle {
            Shadows.shadowOf(androidAccessibilityManager).setTouchExplorationEnabled(false)
        }
        composeRule.waitForIdle()
        assertEquals(listOf(3_000L, 3_000L), recommended.requestedTimeouts)
        ShadowSystemClock.advanceBy(Duration.ofMillis(3_000L))
        composeRule.mainClock.advanceTimeBy(3_000L)
        composeRule.waitForIdle()
        assertTransportHidden()
    }

    @Test
    fun `steady fallback notice keeps a readable interval before receding`() {
        val controls = controls()
        val uiState = playingVideo.copy(reason = PlaybackReason.PlaybackError, isFallback = true)
        setPlaybackContent {
            Player(
                controls,
                state = uiState
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_fallbackTitle))
            .assertIsDisplayed()
        assertTrue(
            accessibilityManager.requestedTimeouts.all {
                it == PlaybackControlsVisibility.FALLBACK_NOTICE_TIMEOUT_MS
            }
        )
        advance(controls, PlaybackControlsVisibility.FALLBACK_NOTICE_TIMEOUT_MS - 1)
        composeRule.onNodeWithText(context.getString(R.string.playback_fallbackTitle))
            .assertIsDisplayed()
        advance(controls, 1)
        assertTransportHidden()
        composeRule.onNodeWithText(context.getString(R.string.playback_fallbackTitle))
            .assertDoesNotExist()
    }
}
