package blue.mariner.mariner.playback

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.AccessibilityManager as ComposeAccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.playback.PlaybackMarkerKind
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
class PlaybackControlsRegressionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var virtualNowMs = 0L

    @After
    fun tearDownTheme() {
        MarinerThemeRuntime.reset()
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

    private fun setPlaybackContent(content: @Composable () -> Unit) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAccessibilityManager provides accessibilityManager()
            ) {
                MarinerTheme {
                    content()
                }
            }
        }
    }

    private fun readyState(
        isPlaying: Boolean = false,
        phase: PlaybackUiPhase = PlaybackUiPhase.Ready,
        extras: PlaybackExtrasUi = PlaybackExtrasUi(),
        resumePrompt: PlaybackResumePromptUi? = null
    ) = PlaybackUiState(
        itemId = "item-1",
        title = "Arrival",
        phase = phase,
        positionMs = 30_000L,
        durationMs = 120_000L,
        isPlaying = isPlaying,
        mode = PlaybackMode.Direct,
        reason = PlaybackReason.DirectSupported,
        extras = extras,
        resumePrompt = resumePrompt
    )

    private fun chapters(count: Int = 2) = PlaybackChaptersUi.Loaded(
        chapters = (0 until count).map { index ->
            PlaybackChapterUi("c$index", "Chapter ${index + 1}", index * 10_000L)
        },
        analysis = PlaybackMarkerAnalysisState.Completed,
        analysisPending = false
    )

    private fun callbacks(
        onSeek: (Long) -> Unit = {},
        onSkipMarker: () -> Unit = {},
        onPreviousChapter: () -> Unit = {},
        onNextChapter: () -> Unit = {},
        onSeekChapter: (Int) -> Unit = {},
        onPreviewTrickplay: (Long) -> Unit = {},
        onClearTrickplayPreview: () -> Unit = {}
    ) = PlaybackScreenCallbacks(
        onClose = {},
        onRetry = {},
        onTogglePlayPause = {},
        onSeek = onSeek,
        onReplay = {},
        onResumeFromPrompt = {},
        onRestartFromPrompt = {},
        onDismissNextUp = {},
        onSelectSubtitle = {},
        onReloadSubtitles = {},
        onSkipMarker = onSkipMarker,
        onPreviousChapter = onPreviousChapter,
        onNextChapter = onNextChapter,
        onSeekChapter = onSeekChapter,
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
    fun `touch hold suspends idle and release restarts the deadline`() {
        val controls = controls()
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(isPlaying = true),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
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
            PlaybackScreenContent(
                state = readyState(isPlaying = true),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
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
            PlaybackScreenContent(
                state = readyState(isPlaying = true),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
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
            PlaybackScreenContent(
                state = readyState(isPlaying = true),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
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
            PlaybackScreenContent(
                state = readyState(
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
                ),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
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
    fun `cancelled scrub clears preview and never seeks or leaves a stale fraction`() {
        val controls = controls()
        val seeks = mutableListOf<Long>()
        var clears = 0
        val state = readyState(
            isPlaying = true,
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
            readyState(
                isPlaying = true,
                extras = PlaybackExtrasUi(
                    available = true,
                    trickplayAvailable = true,
                    trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
                )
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
            readyState(
                isPlaying = false,
                extras = PlaybackExtrasUi(
                    available = true,
                    trickplayAvailable = true,
                    trickplayPreview = PlaybackTrickplayPreviewUi.Failed(30_000L)
                )
            )
        )
        setPlaybackContent {
            PlaybackScreenContent(
                state = state,
                callbacks = callbacks(onClearTrickplayPreview = { clears += 1 }),
                controls = controls(),
                touchExplorationEnabled = false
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
    @Config(qualifiers = "w640dp-h360dp")
    fun `compact landscape keeps transport and seek visible ahead of extras`() {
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
                        )
                    )
                ),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false,
                playerSurface = { modifier -> Box(modifier.testTag("player-surface")) }
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player-surface").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_seekDescription, "0:30", "2:00")
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_chapterNext)
        ).assertIsDisplayed()
    }

    @Test
    fun `newly available skip marker reveals hidden controls`() {
        val controls = controls()
        var state by mutableStateOf(readyState(isPlaying = true))
        setPlaybackContent {
            PlaybackScreenContent(
                state = state,
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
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
    fun `subtitle clearance follows measured controls height instead of a fixed gap`() {
        val controls = controls()
        var state by mutableStateOf(
            readyState(
                isPlaying = false,
                extras = PlaybackExtrasUi(
                    available = true,
                    subtitleOverlayText = "Hello caption"
                )
            )
        )
        setPlaybackContent {
            PlaybackScreenContent(
                state = state,
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        val compactSubtitleBottom = composeRule.onNodeWithText("Hello caption")
            .fetchSemanticsNode().boundsInRoot.bottom
        composeRule.runOnUiThread {
            state = state.copy(
                extras = state.extras.copy(
                    chapters = chapters(),
                    currentChapterIndex = 0,
                    activeSkipMarker = PlaybackSkipUi(
                        kind = PlaybackMarkerKind.Intro,
                        title = "Opening",
                        endMs = 45_000L
                    )
                )
            )
        }
        composeRule.waitForIdle()
        val tallSubtitleBottom = composeRule.onNodeWithText("Hello caption")
            .fetchSemanticsNode().boundsInRoot.bottom
        val playTop = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).fetchSemanticsNode().boundsInRoot.top
        assertTrue(tallSubtitleBottom < compactSubtitleBottom)
        assertTrue(tallSubtitleBottom <= playTop)
    }

    @Test
    fun `idle keeps the full player surface while subtitles stay independent`() {
        val controls = controls()
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(
                    isPlaying = true,
                    extras = PlaybackExtrasUi(
                        available = true,
                        subtitleOverlayText = "Hello caption"
                    )
                ),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false,
                playerSurface = { modifier -> Box(modifier.testTag("player-surface")) }
            )
        }
        composeRule.waitForIdle()
        val surfaceBounds = composeRule.onNodeWithTag("player-surface")
            .fetchSemanticsNode().boundsInRoot
        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(rootBounds, surfaceBounds)
        composeRule.onNodeWithText("Hello caption").assertIsDisplayed()
        advance(controls, 3_000L)
        assertControlsHidden()
        composeRule.onNodeWithText("Hello caption").assertIsDisplayed()
        assertEquals(
            rootBounds,
            composeRule.onNodeWithTag("player-surface")
                .fetchSemanticsNode().boundsInRoot
        )
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 2f)
    fun `centered overlays stay below top controls in rtl two hundred percent`() {
        val controls = controls()
        var state by mutableStateOf(readyState(isPlaying = false))
        setPlaybackContent {
            PlaybackScreenContent(
                state = state,
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        val close = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_close)
        ).fetchSemanticsNode().boundsInRoot

        composeRule.runOnUiThread {
            state = state.copy(
                resumePrompt = PlaybackResumePromptUi(45_000L, 120_000L)
            )
        }
        composeRule.waitForIdle()
        val resume = composeRule.onNodeWithText(
            context.getString(R.string.playback_resumePromptResume)
        ).performScrollTo()
        assertTrue(resume.fetchSemanticsNode().boundsInRoot.top >= close.bottom)

        composeRule.runOnUiThread {
            state = state.copy(
                resumePrompt = null,
                phase = PlaybackUiPhase.Ended,
                extras = PlaybackExtrasUi(
                    available = true,
                    nextUp = PlaybackNextUpUi("item-2", "Next Episode")
                )
            )
        }
        composeRule.waitForIdle()
        val playNext = composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_nextUpPlayDescription, "Next Episode")
        ).performScrollTo()
        assertTrue(playNext.fetchSemanticsNode().boundsInRoot.top >= close.bottom)

        val message = context.getString(R.string.errors_timeout)
        composeRule.runOnUiThread {
            state = state.copy(
                phase = PlaybackUiPhase.Failed(message),
                extras = PlaybackExtrasUi()
            )
        }
        composeRule.waitForIdle()
        val retry = composeRule.onNodeWithText(
            context.getString(R.string.playback_retry)
        ).performScrollTo()
        assertTrue(retry.fetchSemanticsNode().boundsInRoot.top >= close.bottom)
    }

    @Test
    fun `light and dark media chrome use dark scrims with accessible contrast`() {
        var media: PlaybackMediaColors? = null
        composeRule.setContent {
            MarinerTheme {
                val colors = playbackMediaColors()
                SideEffect { media = colors }
            }
        }
        val snapshots = listOf(
            MarinerThemeSnapshot.MarinerLight,
            MarinerThemeSnapshot.MarinerDark
        )
        for (snapshot in snapshots) {
            composeRule.runOnUiThread {
                MarinerThemeRuntime.apply(snapshot, cache = false)
            }
            composeRule.waitForIdle()
            val colors = checkNotNull(media)
            assertTrue(
                "media scrim must stay dark in ${snapshot.id}",
                colors.scrim.luminance() < 0.05f
            )
            if (snapshot.isLight) {
                assertNotEquals(MarinerPalette.SurfaceContainerLowest, colors.scrim)
            }
            val worstCaseVideo = Color.White
            val scrimOverVideo = composite(
                colors.scrim.copy(alpha = 0.78f),
                worstCaseVideo
            )
            assertTrue(contrastRatio(colors.content, scrimOverVideo) >= 4.5)
            val mutedOverScrim = composite(colors.mutedContent, scrimOverVideo)
            assertTrue(contrastRatio(mutedOverScrim, scrimOverVideo) >= 4.5)
        }
    }

    @Test
    fun `playback scopes system bars to dark media and restores the shell background`() {
        var activity: Activity? = null
        var showPlayback by mutableStateOf(false)
        val initialBackground = MarinerPalette.backgroundFor(MarinerThemeSnapshot.MarinerLight)
            .toArgb()
        setPlaybackContent {
            val currentContext = LocalContext.current
            SideEffect {
                activity = currentContext.findActivity()
            }
            if (showPlayback) {
                PlaybackScreenContent(
                    state = readyState(isPlaying = false),
                    callbacks = callbacks(),
                    controls = controls(),
                    touchExplorationEnabled = false
                )
            }
        }
        composeRule.waitForIdle()
        val host = checkNotNull(activity)
        val controller = WindowCompat.getInsetsController(host.window, host.window.decorView)
        composeRule.runOnUiThread {
            MarinerThemeRuntime.apply(MarinerThemeSnapshot.MarinerLight, cache = false)
            host.window.setBackgroundDrawable(ColorDrawable(initialBackground))
            controller.isAppearanceLightStatusBars = true
            controller.isAppearanceLightNavigationBars = true
            showPlayback = true
        }
        composeRule.waitForIdle()
        assertFalse(controller.isAppearanceLightStatusBars)
        assertFalse(controller.isAppearanceLightNavigationBars)
        val activeBackground = (host.window.decorView.background as? ColorDrawable)?.color
        assertTrue(activeBackground != null)
        assertTrue(Color(checkNotNull(activeBackground)).luminance() < 0.05f)

        composeRule.runOnUiThread { showPlayback = false }
        composeRule.waitForIdle()
        assertTrue(controller.isAppearanceLightStatusBars)
        assertTrue(controller.isAppearanceLightNavigationBars)
        assertEquals(
            initialBackground,
            (host.window.decorView.background as? ColorDrawable)?.color
        )
    }

    private fun Context.findActivity(): Activity? {
        var current: Context? = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return current as? Activity
    }

    private fun composite(foreground: Color, background: Color): Color {
        val alpha = foreground.alpha
        return Color(
            red = foreground.red * alpha + background.red * (1f - alpha),
            green = foreground.green * alpha + background.green * (1f - alpha),
            blue = foreground.blue * alpha + background.blue * (1f - alpha),
            alpha = 1f
        )
    }

    private fun contrastRatio(first: Color, second: Color): Float {
        val firstLuminance = first.luminance()
        val secondLuminance = second.luminance()
        val lighter = maxOf(firstLuminance, secondLuminance)
        val darker = minOf(firstLuminance, secondLuminance)
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}
