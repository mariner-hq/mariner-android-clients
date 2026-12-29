package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import blue.mariner.mariner.R
import blue.mariner.mariner.core.playback.PlaybackMarkerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
internal class PlaybackControlsInputTest : PlaybackControlsFixture() {
    @Test
    fun `touch hold suspends idle and release restarts the deadline`() {
        val controls = controls()
        setPlaybackContent {
            Player(controls)
        }
        composeRule.waitForIdle()
        assertControlsVisible()
        composeRule.onRoot().performTouchInput {
            down(Offset(width * 0.5f, height * 0.35f))
            moveTo(Offset(width * 0.55f, height * 0.36f))
        }
        composeRule.waitForIdle()
        advance(controls, 8_000L)
        assertControlsVisible()
        composeRule.onRoot().performTouchInput { up() }
        composeRule.waitForIdle()
        advance(controls, 2_999L)
        assertControlsVisible()
        advance(controls, 1L)
        assertControlsHidden()
    }

    @Test
    fun `keyboard key hold suspends idle and release restores timeout`() {
        val controls = controls()
        setPlaybackContent {
            Player(controls)
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertControlsHidden()
        composeRule.onRoot().performKeyInput { keyDown(Key.DirectionRight) }
        composeRule.waitForIdle()
        assertControlsVisible()
        advance(controls, 8_000L)
        assertControlsVisible()
        composeRule.onRoot().performKeyInput { keyUp(Key.DirectionRight) }
        composeRule.waitForIdle()
        advance(controls, 2_999L)
        assertControlsVisible()
        advance(controls, 1L)
        assertControlsHidden()
    }

    @Test
    fun `hidden controls expose accessible and keyboard reveal`() {
        val controls = controls()
        setPlaybackContent {
            Player(controls)
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertControlsHidden()
        val reveal = context.getString(R.string.playback_controlsShow)
        composeRule.onNodeWithContentDescription(reveal)
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertControlsVisible()

        advance(controls, 3_000L)
        assertControlsHidden()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertControlsVisible()
    }

    @Test
    fun `focused controls suspend idle while keyboard navigation is active`() {
        val controls = controls()
        setPlaybackContent {
            Player(controls)
        }
        composeRule.waitForIdle()
        composeRule.onRoot().performKeyInput { pressKey(Key.Tab) }
        composeRule.waitForIdle()
        advance(controls, 8_000L)
        assertControlsVisible()
    }

    @Test
    fun `skip and chapter actions restart the idle deadline`() {
        val controls = controls()
        setPlaybackContent {
            Player(
                controls,
                state = pausedVideo.copy(
                    isPlaying = true,
                    extras = PlaybackExtrasUi(
                        available = true,
                        chapters = chapters(),
                        currentChapterIndex = 0,
                        activeSkipMarker = PlaybackSkipUi(
                            kind = PlaybackMarkerKind.Intro,
                            title = "Opening",
                            endMs = 45_000L
                        )
                    )
                )
            )
        }
        composeRule.waitForIdle()
        advance(controls, 1_000L)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterNext)
        ).performClick()
        composeRule.waitForIdle()
        advance(controls, 2_999L)
        assertControlsVisible()
        advance(controls, 1L)
        assertControlsHidden()

        composeRule.onRoot().performTouchInput { click() }
        composeRule.waitForIdle()
        advance(controls, 1_000L)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_skipDescription, "Opening")
        ).performClick()
        composeRule.waitForIdle()
        advance(controls, 2_999L)
        assertControlsVisible()
        advance(controls, 1L)
        assertControlsHidden()
    }

    @Test
    fun `newly available skip marker reveals hidden controls`() {
        val controls = controls()
        var state by mutableStateOf(playingVideo)
        setPlaybackContent {
            Player(
                controls,
                state = state
            )
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertControlsHidden()
        composeRule.runOnUiThread {
            state = state.copy(
                extras = PlaybackExtrasUi(
                    available = true,
                    activeSkipMarker = PlaybackSkipUi(
                        kind = PlaybackMarkerKind.Intro,
                        title = "Opening",
                        endMs = 45_000L
                    )
                )
            )
        }
        composeRule.waitForIdle()
        assertControlsVisible()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_skipDescription, "Opening")
        ).assertIsDisplayed()
    }

    @Test
    fun `pointer cancel releases touch hold so controls can idle hide`() {
        val controls = controls()
        setPlaybackContent {
            Player(controls)
        }
        composeRule.waitForIdle()
        composeRule.onRoot().performTouchInput {
            down(Offset(width * 0.5f, height * 0.35f))
            moveTo(Offset(width * 0.55f, height * 0.36f))
            cancel()
        }
        composeRule.waitForIdle()
        assertFalse(controls.isHeld)
        advance(controls, 3_000L)
        assertControlsHidden()
    }

    @Test
    fun `missing key release on dialog releases keyboard hold`() {
        val controls = controls()
        setPlaybackContent {
            Player(
                controls,
                state = playingVideo.copy(
                    extras = PlaybackExtrasUi(available = true)
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onRoot().performKeyInput { keyDown(Key.DirectionRight) }
        composeRule.waitForIdle()
        assertTrue(controls.isHeld)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.waitForIdle()
        assertFalse(controls.isHeld)
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_settingsClose))
            .performClick()
        composeRule.waitForIdle()
        assertFalse(
            "dialog close left a hold active: focus=" + controls.isHeldBy(PlaybackIdleHolds.Focus) +
                " keyboard=" + controls.isHeldBy(PlaybackIdleHolds.Keyboard) +
                " touch=" + controls.isHeldBy(PlaybackIdleHolds.Touch) +
                " scrub=" + controls.isHeldBy(PlaybackIdleHolds.Scrub) +
                " scroll=" + controls.isHeldBy(PlaybackIdleHolds.Scroll),
            controls.isHeld
        )
        advance(controls, 3_000L)
        assertControlsHidden()
    }

    @Test
    fun `hidden center reveals and focuses play pause then activates once`() {
        val controls = controls()
        var toggles = 0
        setPlaybackContent {
            Player(
                controls,
                callbacks = playbackCallbacks.copy(onTogglePlayPause = { toggles += 1 })
            )
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertControlsHidden()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertControlsVisible()
        assertEquals(0, toggles)
        val pause = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_pauseDescription)
        )
        pause.assertIsFocused()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(1, toggles)
    }

    @Test
    fun `hidden controls do not keep a blank tab target`() {
        val controls = controls()
        setPlaybackContent {
            Player(controls)
        }
        composeRule.waitForIdle()
        assertControlsVisible()
        val reveal = context.getString(R.string.playback_controlsShow)
        composeRule.onNodeWithContentDescription(reveal).assertDoesNotExist()
        advance(controls, 3_000L)
        assertControlsHidden()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertControlsVisible()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_pauseDescription)
        ).assertIsFocused()
        repeat(8) {
            composeRule.onRoot().performKeyInput { pressKey(Key.Tab) }
            composeRule.waitForIdle()
            composeRule.onNodeWithContentDescription(reveal).assertDoesNotExist()
            val focused = composeRule.onAllNodes(
                SemanticsMatcher.expectValue(
                    androidx.compose.ui.semantics.SemanticsProperties.Focused,
                    true
                )
            ).fetchSemanticsNodes()
            assertTrue("at most one control may be focused", focused.size <= 1)
            assertTrue(
                "focused node must be an actual control, not the blank reveal target",
                focused.all { node ->
                    node.config.contains(
                        androidx.compose.ui.semantics.SemanticsProperties.ContentDescription
                    ) ||
                        node.config.contains(
                            androidx.compose.ui.semantics.SemanticsProperties.Text
                        )
                }
            )
        }
    }

    @Test
    fun `active skip action stays discoverable after controls hide until marker expires`() {
        val controls = controls()
        var skipped = 0
        var state by mutableStateOf(
            playingVideo.copy(
                extras = PlaybackExtrasUi(
                    available = true,
                    activeSkipMarker = PlaybackSkipUi(
                        kind = PlaybackMarkerKind.Intro,
                        title = "Opening",
                        endMs = 45_000L
                    )
                )
            )
        )
        setPlaybackContent {
            PlaybackScreenContent(
                state = state,
                callbacks = playbackCallbacks.copy(onSkipMarker = { skipped += 1 }),
                controls = controls,
                touchExplorationEnabled = false,
                playerSurface = { modifier -> Box(modifier.testTag("player-surface")) }
            )
        }
        composeRule.waitForIdle()
        val skipDescription = context.getString(R.string.playback_skipDescription, "Opening")
        composeRule.onNodeWithContentDescription(skipDescription).assertIsDisplayed()
        advance(controls, 3_000L)
        assertControlsHidden()
        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(
            rootBounds,
            composeRule.onNodeWithTag("player-surface").fetchSemanticsNode().boundsInRoot
        )
        composeRule.onNodeWithContentDescription(skipDescription)
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, skipped)

        composeRule.runOnUiThread {
            state = state.copy(
                extras = state.extras.copy(activeSkipMarker = null)
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(skipDescription).assertDoesNotExist()
    }
}
