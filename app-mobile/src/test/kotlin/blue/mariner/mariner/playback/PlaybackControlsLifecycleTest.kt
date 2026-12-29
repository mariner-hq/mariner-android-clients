package blue.mariner.mariner.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import blue.mariner.mariner.R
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
internal class PlaybackControlsLifecycleTest : PlaybackControlsFixture() {
    @Test
    fun `cancelled scrub clears preview and never seeks or leaves a stale fraction`() {
        val controls = controls()
        val seeks = mutableListOf<Long>()
        var clears = 0
        val state = pausedVideo.copy(
            isPlaying = true,
            extras = PlaybackExtrasUi(
                available = true,
                trickplayAvailable = true,
                trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
            )
        )
        setPlaybackContent {
            Player(
                controls,
                state = state,
                callbacks = playbackCallbacks.copy(
                    onSeek = { seeks += it },
                    onClearTrickplayPreview = { clears += 1 }
                )
            )
        }
        composeRule.waitForIdle()
        val seekNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)
        )
        seekNode.performTouchInput {
            down(center)
            moveTo(Offset(center.x + width * 0.25f, center.y))
            cancel()
        }
        composeRule.waitForIdle()
        assertTrue(seeks.isEmpty())
        assertEquals(1, clears)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_seekDescription, "0:30", "2:00")
        ).assertIsDisplayed()
    }

    @Test
    fun `phase loss clears an interrupted scrub and trickplay without stale seek`() {
        val controls = controls()
        val seeks = mutableListOf<Long>()
        var clears = 0
        var state by mutableStateOf(
            pausedVideo.copy(
                isPlaying = true,
                extras = PlaybackExtrasUi(
                    available = true,
                    trickplayAvailable = true,
                    trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
                )
            )
        )
        setPlaybackContent {
            Player(
                controls,
                state = state,
                callbacks = playbackCallbacks.copy(
                    onSeek = { seeks += it },
                    onClearTrickplayPreview = { clears += 1 }
                )
            )
        }
        composeRule.waitForIdle()
        val seekNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)
        )
        seekNode.performTouchInput {
            down(center)
            moveTo(Offset(center.x + width * 0.25f, center.y))
        }
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            state = state.copy(
                phase = PlaybackUiPhase.Ended,
                isPlaying = false,
                extras = state.extras.copy(
                    trickplayPreview = null,
                    nextUp = PlaybackNextUpUi("item-2", "Next Episode")
                )
            )
        }
        composeRule.waitForIdle()
        assertTrue(seeks.isEmpty())
        assertTrue(clears >= 1)
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpTitle))
            .assertIsDisplayed()

        composeRule.runOnUiThread {
            state = state.copy(
                phase = PlaybackUiPhase.Ready,
                isPlaying = true,
                extras = state.extras.copy(
                    trickplayPreview = null,
                    nextUp = null
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_seekDescription, "0:30", "2:00")
        ).assertIsDisplayed()
        assertTrue(seeks.isEmpty())
    }

    @Test
    fun `trickplay preview clears when playback leaves active phase`() {
        var clears = 0
        var state by mutableStateOf(
            pausedVideo.copy(
                isPlaying = false,
                extras = PlaybackExtrasUi(
                    available = true,
                    trickplayAvailable = true,
                    trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
                )
            )
        )
        setPlaybackContent {
            Player(
                controls(),
                state = state,
                callbacks = playbackCallbacks.copy(onClearTrickplayPreview = { clears += 1 })
            )
        }
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            state = state.copy(phase = PlaybackUiPhase.Failed("Offline"))
        }
        composeRule.waitForIdle()
        assertTrue(clears >= 1)
    }

    @Test
    fun `interrupted scrub cancel releases holds and clears preview`() {
        val controls = controls()
        val seeks = mutableListOf<Long>()
        var clears = 0
        val state = playingVideo.copy(
            extras = PlaybackExtrasUi(
                available = true,
                trickplayAvailable = true,
                trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
            )
        )
        setPlaybackContent {
            Player(
                controls,
                state = state,
                callbacks = playbackCallbacks.copy(
                    onSeek = { seeks += it },
                    onClearTrickplayPreview = { clears += 1 }
                )
            )
        }
        composeRule.waitForIdle()
        val seekNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)
        )
        seekNode.performTouchInput {
            down(center)
            moveTo(Offset(center.x + width * 0.25f, center.y))
            cancel()
        }
        composeRule.waitForIdle()
        assertTrue(seeks.isEmpty())
        assertEquals(1, clears)
        assertFalse(controls.isHeld)
        advance(controls, 3_000L)
        assertControlsHidden()
    }

    @Test
    fun `item change releases holds and starts fresh idle timing`() {
        val controls = controls()
        var state by mutableStateOf(playingVideo)
        setPlaybackContent {
            Player(
                controls,
                state = state
            )
        }
        composeRule.waitForIdle()
        composeRule.onRoot().performKeyInput { keyDown(Key.DirectionRight) }
        composeRule.waitForIdle()
        assertTrue(controls.isHeld)
        composeRule.runOnUiThread {
            state =
                playingVideo.copy(itemId = "item-2", extras = PlaybackExtrasUi(available = true))
        }
        composeRule.waitForIdle()
        assertFalse(controls.isHeld)
        advance(controls, 2_999L)
        assertControlsVisible()
        advance(controls, 1L)
        assertControlsHidden()
    }

    @Test
    fun `pointer hold releases when item changes mid gesture`() {
        val controls = controls()
        var state by mutableStateOf(playingVideo)
        setPlaybackContent {
            Player(
                controls,
                state = state
            )
        }
        composeRule.waitForIdle()
        composeRule.onRoot().performTouchInput {
            down(Offset(width * 0.5f, height * 0.35f))
        }
        composeRule.waitForIdle()
        assertTrue(controls.isHeld)
        composeRule.runOnUiThread {
            state = playingVideo.copy(itemId = "item-2")
        }
        composeRule.waitForIdle()
        assertFalse(controls.isHeld)
        advance(controls, 3_000L)
        assertControlsHidden()
    }

    @Test
    fun `background releases held keys and clears an active scrub`() {
        val controls = controls()
        val lifecycleOwner = TestLifecycleOwner()
        var clears = 0
        val seeks = mutableListOf<Long>()
        val state = playingVideo.copy(
            extras = PlaybackExtrasUi(
                available = true,
                trickplayAvailable = true,
                trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
            )
        )
        setPlaybackContent(lifecycleOwner = lifecycleOwner) {
            Player(
                controls,
                state = state,
                callbacks = playbackCallbacks.copy(
                    onSeek = { seeks += it },
                    onClearTrickplayPreview = { clears += 1 }
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onRoot().performKeyInput { keyDown(Key.DirectionRight) }
        composeRule.waitForIdle()
        val seekNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)
        )
        seekNode.performTouchInput {
            down(center)
            moveTo(Offset(center.x + width * 0.25f, center.y))
        }
        composeRule.waitForIdle()
        assertTrue(controls.isHeld)
        composeRule.runOnUiThread { lifecycleOwner.moveTo(Lifecycle.State.CREATED) }
        composeRule.waitForIdle()
        assertFalse(controls.isHeld)
        assertTrue(seeks.isEmpty())
        assertTrue(clears >= 1)
    }

    @Test
    fun `direct ready item swap keys idle effects to the new control owner`() {
        var state by mutableStateOf(playingVideo)
        var currentControls: PlaybackControlsVisibility? = null
        setPlaybackContent {
            val itemControls = remember(state.itemId) {
                controls()
            }
            currentControls = itemControls
            Player(
                itemControls,
                state = state
            )
        }
        composeRule.waitForIdle()
        val firstControls = checkNotNull(currentControls)
        advance(firstControls, 3_000L)
        assertControlsHidden()

        composeRule.runOnUiThread {
            state = playingVideo.copy(itemId = "item-2")
        }
        composeRule.waitForIdle()
        assertControlsVisible()
        val secondControls = checkNotNull(currentControls)
        assertTrue(firstControls !== secondControls)
        advance(secondControls, 2_999L)
        assertControlsVisible()
        advance(secondControls, 1L)
        assertControlsHidden()
    }

    @Test
    fun `background suspends idle and foreground restarts the full interval`() {
        val controls = controls()
        val lifecycleOwner = TestLifecycleOwner()
        setPlaybackContent(lifecycleOwner = lifecycleOwner) {
            Player(controls)
        }
        composeRule.waitForIdle()
        advance(controls, 1_000L)
        composeRule.runOnUiThread { lifecycleOwner.moveTo(Lifecycle.State.CREATED) }
        composeRule.waitForIdle()
        advance(controls, 10_000L)
        assertControlsVisible()

        composeRule.runOnUiThread { lifecycleOwner.moveTo(Lifecycle.State.RESUMED) }
        composeRule.waitForIdle()
        advance(controls, 2_999L)
        assertControlsVisible()
        advance(controls, 1L)
        assertControlsHidden()
    }

    @Test
    fun `scrub requests one trickplay preview per value change`() {
        val controls = controls()
        val previews = mutableListOf<Long>()
        setPlaybackContent {
            Player(
                controls,
                state = playingVideo.copy(
                    extras = PlaybackExtrasUi(
                        available = true,
                        trickplayAvailable = true
                    )
                ),
                callbacks = playbackCallbacks.copy(onPreviewTrickplay = { previews += it })
            )
        }
        composeRule.waitForIdle()
        val seekNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)
        )
        seekNode.performTouchInput {
            down(center)
            moveTo(Offset(center.x + width * 0.2f, center.y))
        }
        composeRule.waitForIdle()
        assertTrue(previews.isNotEmpty())
        assertEquals(previews.distinct(), previews)
    }

    @Test
    fun `stale trickplay preview clears when playback content is recreated`() {
        val controls = controls()
        var showPlayback by mutableStateOf(true)
        var clears = 0
        val state = playingVideo.copy(
            extras = PlaybackExtrasUi(
                available = true,
                trickplayAvailable = true,
                trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
            )
        )
        setPlaybackContent {
            if (showPlayback) {
                Player(
                    controls,
                    state = state,
                    callbacks = playbackCallbacks.copy(onClearTrickplayPreview = { clears += 1 })
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { showPlayback = false }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { showPlayback = true }
        composeRule.waitForIdle()
        assertTrue("recreating playback must clear a stale preview", clears >= 1)
    }

    private class TestLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this).apply {
            currentState = Lifecycle.State.RESUMED
        }
        override val lifecycle: Lifecycle
            get() = registry

        fun moveTo(state: Lifecycle.State) {
            registry.currentState = state
        }
    }
}
