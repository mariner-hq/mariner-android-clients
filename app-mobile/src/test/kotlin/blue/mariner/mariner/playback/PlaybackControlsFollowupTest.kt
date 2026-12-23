package blue.mariner.mariner.playback

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.AccessibilityManager as ComposeAccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.playback.PlaybackMarkerKind
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class PlaybackControlsFollowupTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var virtualNowMs = 0L

    @After
    fun tearDownTheme() {
        blue.mariner.mariner.core.design.MarinerThemeRuntime.reset()
    }

    private fun controls(): PlaybackControlsVisibility =
        PlaybackControlsVisibility(clockMs = { virtualNowMs })

    private fun accessibilityManager(): ComposeAccessibilityManager =
        object : ComposeAccessibilityManager {
            override fun calculateRecommendedTimeoutMillis(
                originalTimeoutMillis: Long,
                containsIcons: Boolean,
                containsText: Boolean,
                containsControls: Boolean
            ): Long = originalTimeoutMillis
        }

    private fun setPlaybackContent(
        lifecycleOwner: LifecycleOwner? = null,
        content: @Composable () -> Unit
    ) {
        composeRule.setContent {
            val owner = lifecycleOwner
            val wrapped = @Composable {
                CompositionLocalProvider(
                    LocalAccessibilityManager provides accessibilityManager()
                ) {
                    MarinerTheme {
                        content()
                    }
                }
            }
            if (owner != null) {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    wrapped()
                }
            } else {
                wrapped()
            }
        }
    }

    private fun readyState(
        itemId: String = "item-1",
        isPlaying: Boolean = true,
        phase: PlaybackUiPhase = PlaybackUiPhase.Ready,
        positionMs: Long = 30_000L,
        durationMs: Long = 120_000L,
        extras: PlaybackExtrasUi = PlaybackExtrasUi()
    ) = PlaybackUiState(
        itemId = itemId,
        title = "Arrival",
        phase = phase,
        positionMs = positionMs,
        durationMs = durationMs,
        isPlaying = isPlaying,
        mode = PlaybackMode.Direct,
        reason = PlaybackReason.DirectSupported,
        extras = extras
    )

    private fun chapters(count: Int = 2) = PlaybackChaptersUi.Loaded(
        chapters = (0 until count).map { index ->
            PlaybackChapterUi("c$index", "Chapter ${index + 1}", index * 10_000L)
        },
        analysis = PlaybackMarkerAnalysisState.Completed,
        analysisPending = false
    )

    private fun callbacks(
        onTogglePlayPause: () -> Unit = {},
        onSeek: (Long) -> Unit = {},
        onSkipMarker: () -> Unit = {},
        onPreviewTrickplay: (Long) -> Unit = {},
        onClearTrickplayPreview: () -> Unit = {}
    ) = PlaybackScreenCallbacks(
        onClose = {},
        onRetry = {},
        onTogglePlayPause = onTogglePlayPause,
        onSeek = onSeek,
        onReplay = {},
        onResumeFromPrompt = {},
        onRestartFromPrompt = {},
        onDismissNextUp = {},
        onSelectSubtitle = {},
        onReloadSubtitles = {},
        onSkipMarker = onSkipMarker,
        onPreviousChapter = {},
        onNextChapter = {},
        onSeekChapter = {},
        onPreviewTrickplay = onPreviewTrickplay,
        onClearTrickplayPreview = onClearTrickplayPreview,
        onManageSubtitles = {},
        onPlayNext = { _, _ -> }
    )

    private fun advance(controls: PlaybackControlsVisibility, deltaMs: Long) {
        virtualNowMs += deltaMs
        composeRule.runOnIdle { controls.onIdleTimeout() }
        composeRule.waitForIdle()
    }

    private fun assertControlsHidden() {
        composeRule.onNodeWithText("Arrival").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_close))
            .assertDoesNotExist()
    }

    private fun assertControlsVisible() {
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_close))
            .assertIsDisplayed()
    }

    @Test
    fun `pointer cancel releases touch hold so controls can idle hide`() {
        val controls = controls()
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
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
    fun `interrupted scrub cancel releases holds and clears preview`() {
        val controls = controls()
        val seeks = mutableListOf<Long>()
        var clears = 0
        val state = readyState(
            extras = PlaybackExtrasUi(
                available = true,
                trickplayAvailable = true,
                trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
            )
        )
        setPlaybackContent {
            PlaybackScreenContent(
                state = state,
                callbacks = callbacks(
                    onSeek = { seeks += it },
                    onClearTrickplayPreview = { clears += 1 }
                ),
                controls = controls,
                touchExplorationEnabled = false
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
    fun `missing key release on dialog releases keyboard hold`() {
        val controls = controls()
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(
                    extras = PlaybackExtrasUi(available = true)
                ),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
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
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsClose))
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
    fun `item change releases holds and starts fresh idle timing`() {
        val controls = controls()
        var state by mutableStateOf(readyState())
        setPlaybackContent {
            PlaybackScreenContent(
                state = state,
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        composeRule.onRoot().performKeyInput { keyDown(Key.DirectionRight) }
        composeRule.waitForIdle()
        assertTrue(controls.isHeld)
        composeRule.runOnUiThread {
            state = readyState(itemId = "item-2", extras = PlaybackExtrasUi(available = true))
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
        var state by mutableStateOf(readyState())
        setPlaybackContent {
            PlaybackScreenContent(
                state = state,
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        composeRule.onRoot().performTouchInput {
            down(Offset(width * 0.5f, height * 0.35f))
        }
        composeRule.waitForIdle()
        assertTrue(controls.isHeld)
        composeRule.runOnUiThread {
            state = readyState(itemId = "item-2")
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
        val state = readyState(
            extras = PlaybackExtrasUi(
                available = true,
                trickplayAvailable = true,
                trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
            )
        )
        setPlaybackContent(lifecycleOwner = lifecycleOwner) {
            PlaybackScreenContent(
                state = state,
                callbacks = callbacks(
                    onSeek = { seeks += it },
                    onClearTrickplayPreview = { clears += 1 }
                ),
                controls = controls,
                touchExplorationEnabled = false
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
        var state by mutableStateOf(readyState(itemId = "item-1"))
        var currentControls: PlaybackControlsVisibility? = null
        setPlaybackContent {
            val itemControls = remember(state.itemId) {
                PlaybackControlsVisibility(clockMs = { virtualNowMs })
            }
            currentControls = itemControls
            PlaybackScreenContent(
                state = state,
                callbacks = callbacks(),
                controls = itemControls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        val firstControls = checkNotNull(currentControls)
        advance(firstControls, 3_000L)
        assertControlsHidden()

        composeRule.runOnUiThread {
            state = readyState(itemId = "item-2")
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
            PlaybackScreenContent(
                state = readyState(),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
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
    fun `hidden center reveals and focuses play pause then activates once`() {
        val controls = controls()
        var toggles = 0
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(),
                callbacks = callbacks(onTogglePlayPause = { toggles += 1 }),
                controls = controls,
                touchExplorationEnabled = false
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
            PlaybackScreenContent(
                state = readyState(),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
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
            readyState(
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
                callbacks = callbacks(onSkipMarker = { skipped += 1 }),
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

    @Test
    fun `portrait transport comes before optional extras`() {
        val controls = controls()
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(
                    isPlaying = false,
                    extras = PlaybackExtrasUi(
                        available = true,
                        chapters = chapters(3),
                        currentChapterIndex = 0,
                        activeSkipMarker = PlaybackSkipUi(
                            kind = PlaybackMarkerKind.Intro,
                            title = "Opening",
                            endMs = 45_000L
                        ),
                        trickplayAvailable = true,
                        trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
                    )
                ),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_seekDescription, "0:30", "2:00")
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterNext)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_skipDescription, "Opening")
        ).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `scrub requests one trickplay preview per value change`() {
        val controls = controls()
        val previews = mutableListOf<Long>()
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(
                    extras = PlaybackExtrasUi(
                        available = true,
                        trickplayAvailable = true
                    )
                ),
                callbacks = callbacks(onPreviewTrickplay = { previews += it }),
                controls = controls,
                touchExplorationEnabled = false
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
        val state = readyState(
            extras = PlaybackExtrasUi(
                available = true,
                trickplayAvailable = true,
                trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
            )
        )
        setPlaybackContent {
            if (showPlayback) {
                PlaybackScreenContent(
                    state = state,
                    callbacks = callbacks(onClearTrickplayPreview = { clears += 1 }),
                    controls = controls,
                    touchExplorationEnabled = false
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

    @Test
    fun `idle subtitles anchor near the rendered video lower edge`() {
        val controls = controls()
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(
                    extras = PlaybackExtrasUi(
                        available = true,
                        subtitleOverlayText = "Hello caption"
                    )
                ),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false,
                videoBounds = Rect(0f, 180f, 360f, 400f)
            )
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertControlsHidden()
        val subtitle = composeRule.onNodeWithText("Hello caption")
            .fetchSemanticsNode().boundsInRoot
        assertTrue("subtitle $subtitle must stay above the video edge", subtitle.bottom <= 400f)
        assertTrue("subtitle $subtitle must sit near the video edge", subtitle.bottom >= 352f)
    }

    @Test
    fun `video bounds do not override measured control clearance`() {
        val controls = controls()
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(
                    isPlaying = false,
                    extras = PlaybackExtrasUi(
                        available = true,
                        subtitleOverlayText = "Hello caption"
                    )
                ),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false,
                videoBounds = Rect(0f, 0f, 360f, 640f)
            )
        }
        composeRule.waitForIdle()
        val subtitle = composeRule.onNodeWithText("Hello caption")
            .fetchSemanticsNode().boundsInRoot
        val play = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).fetchSemanticsNode().boundsInRoot
        assertTrue("subtitle $subtitle overlaps play $play", subtitle.bottom <= play.top)
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h360dp", fontScale = 2f)
    fun `compact rtl two hundred percent keeps buffering subtitle and controls separated`() {
        val controls = controls()
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(
                    isPlaying = false,
                    phase = PlaybackUiPhase.Buffering,
                    extras = PlaybackExtrasUi(
                        available = true,
                        subtitleOverlayText = "Hello caption",
                        chapters = chapters(2),
                        currentChapterIndex = 0,
                        activeSkipMarker = PlaybackSkipUi(
                            kind = PlaybackMarkerKind.Intro,
                            title = "Opening",
                            endMs = 45_000L
                        )
                    )
                ),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        val subtitle = composeRule.onNodeWithText("Hello caption")
            .fetchSemanticsNode().boundsInRoot
        val scrolledBuffering = composeRule.onNodeWithText(
            context.getString(R.string.playback_buffering)
        ).performScrollTo().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val play = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).fetchSemanticsNode().boundsInRoot
        val topControl = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_close)
        ).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "buffering $scrolledBuffering overlaps play $play",
            scrolledBuffering.bottom <= play.top
        )
        assertTrue(
            "buffering $scrolledBuffering overlaps top controls $topControl",
            scrolledBuffering.top >= topControl.bottom
        )
        assertTrue(
            "subtitle $subtitle overlaps play $play",
            subtitle.bottom <= play.top
        )
        assertTrue(
            "subtitle $subtitle overlaps top controls $topControl",
            subtitle.top >= topControl.bottom
        )
    }

    @Test
    @Config(qualifiers = "ar-w640dp-h360dp", fontScale = 2f)
    fun `compact rtl two hundred percent keeps essential controls in viewport without scrolling`() {
        val controls = controls()
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(
                    isPlaying = false,
                    extras = PlaybackExtrasUi(
                        available = true,
                        subtitleOverlayText = "Hello caption",
                        chapters = chapters(3),
                        currentChapterIndex = 1,
                        activeSkipMarker = PlaybackSkipUi(
                            kind = PlaybackMarkerKind.Intro,
                            title = "Opening",
                            endMs = 45_000L
                        )
                    )
                ),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val close = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_close)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText("Arrival")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val settings = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val play = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val previous = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterPrevious)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val next = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterNext)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertWidthIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val seek = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_seekDescription, "0:30", "2:00")
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val time = composeRule.onNodeWithText("0:30 / 2:00")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot

        listOf(
            "close" to close,
            "title" to title,
            "settings" to settings,
            "play" to play,
            "previous" to previous,
            "next" to next,
            "seek" to seek,
            "time" to time
        ).forEach { (name, bounds) ->
            assertTrue(
                "$name $bounds must stay fully inside the root $root without scrolling",
                bounds.left >= root.left - 0.5f &&
                    bounds.top >= root.top - 0.5f &&
                    bounds.right <= root.right + 0.5f &&
                    bounds.bottom <= root.bottom + 0.5f
            )
        }
        assertTrue(
            "title $title must stay on one line at 200% inside row height ${close.height}",
            title.height <= close.height + 1f
        )
        val playCenterX = (play.left + play.right) / 2f
        val rootCenterX = (root.left + root.right) / 2f
        assertTrue(
            "play button $play must stay horizontally centered in $root",
            kotlin.math.abs(playCenterX - rootCenterX) <= 1f
        )
        assertTrue(
            "previous $previous and play $play must not overlap",
            previous.right <= play.left + 0.5f || previous.left >= play.right - 0.5f
        )
        assertTrue(
            "next $next and play $play must not overlap",
            next.right <= play.left + 0.5f || next.left >= play.right - 0.5f
        )
        assertTrue(
            "seek $seek and time $time must not overlap",
            seek.bottom <= time.top + 0.5f
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
    fun `two hundred percent long title ellipsizes on one line with full semantics`() {
        val controls = controls()
        val longTitle = "The Extraordinary Arrival of a Very Long Named Vessel"
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(isPlaying = false).copy(title = longTitle),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        val titleNode = composeRule.onNodeWithText(longTitle).assertIsDisplayed()
        val titleSemantics = titleNode.fetchSemanticsNode()
        val title = titleSemantics.boundsInRoot
        val close = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_close)
        ).fetchSemanticsNode().boundsInRoot
        val settings = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).fetchSemanticsNode().boundsInRoot
        val fullText = titleSemantics.config[SemanticsProperties.Text]
            .joinToString(separator = "") { it.text }
        assertEquals(longTitle, fullText)
        assertTrue(
            "title $title must stay single line inside ${close.height}",
            title.height <= close.height + 1f
        )
        assertTrue(
            "title $title must not overlap close $close",
            title.left >= close.right - 0.5f
        )
        assertTrue(
            "title $title must not overlap settings $settings",
            title.right <= settings.left + 0.5f
        )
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
