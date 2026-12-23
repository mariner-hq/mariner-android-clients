package blue.mariner.mariner.playback

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.AccessibilityManager as ComposeAccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
class PlaybackImmersiveControlsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val accessibilityManager = RecordingAccessibilityManager()
    private var virtualNowMs = 0L

    private fun controls(): PlaybackControlsVisibility =
        PlaybackControlsVisibility(clockMs = { virtualNowMs })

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
        phase: PlaybackUiPhase = PlaybackUiPhase.Ready,
        reason: PlaybackReason = PlaybackReason.DirectSupported,
        extras: PlaybackExtrasUi = PlaybackExtrasUi()
    ) = PlaybackUiState(
        itemId = "item-1",
        title = "Arrival",
        phase = phase,
        positionMs = positionMs,
        durationMs = 120_000L,
        isPlaying = isPlaying,
        mode = PlaybackMode.Direct,
        reason = reason,
        isFallback = reason == PlaybackReason.PlaybackError,
        extras = extras
    )

    private fun callbacks(
        onClose: () -> Unit = {},
        onRetry: () -> Unit = {},
        onTogglePlayPause: () -> Unit = {},
        onSeek: (Long) -> Unit = {},
        onReplay: () -> Unit = {},
        onResumeFromPrompt: () -> Unit = {},
        onRestartFromPrompt: () -> Unit = {},
        onDismissNextUp: () -> Unit = {},
        onSelectSubtitle: (String?) -> Unit = {},
        onReloadSubtitles: () -> Unit = {},
        onSkipMarker: () -> Unit = {},
        onPreviousChapter: () -> Unit = {},
        onNextChapter: () -> Unit = {},
        onSeekChapter: (Int) -> Unit = {},
        onPreviewTrickplay: (Long) -> Unit = {},
        onClearTrickplayPreview: () -> Unit = {},
        onManageSubtitles: () -> Unit = {},
        onPlayNext: (String, String) -> Unit = { _, _ -> }
    ) = PlaybackScreenCallbacks(
        onClose = onClose,
        onRetry = onRetry,
        onTogglePlayPause = onTogglePlayPause,
        onSeek = onSeek,
        onReplay = onReplay,
        onResumeFromPrompt = onResumeFromPrompt,
        onRestartFromPrompt = onRestartFromPrompt,
        onDismissNextUp = onDismissNextUp,
        onSelectSubtitle = onSelectSubtitle,
        onReloadSubtitles = onReloadSubtitles,
        onSkipMarker = onSkipMarker,
        onPreviousChapter = onPreviousChapter,
        onNextChapter = onNextChapter,
        onSeekChapter = onSeekChapter,
        onPreviewTrickplay = onPreviewTrickplay,
        onClearTrickplayPreview = onClearTrickplayPreview,
        onManageSubtitles = onManageSubtitles,
        onPlayNext = onPlayNext
    )

    private fun advance(controls: PlaybackControlsVisibility, deltaMs: Long) {
        virtualNowMs += deltaMs
        composeRule.runOnIdle { controls.onIdleTimeout() }
        composeRule.waitForIdle()
    }

    private fun assertVisible() {
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_close))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_pauseDescription)
        ).assertIsDisplayed()
    }

    private fun assertHidden() {
        composeRule.onNodeWithText("Arrival").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_close))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_pauseDescription)
        ).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).assertDoesNotExist()
    }

    @Test
    fun `steady idle hides overlay under progress ticks and tap reveals without activation`() {
        val controls = controls()
        var toggles = 0
        val seeks = mutableListOf<Long>()
        var uiState by mutableStateOf(
            readyState(
                extras = PlaybackExtrasUi(
                    available = true,
                    subtitleOverlayText = "Hello caption"
                )
            )
        )
        setPlaybackContent {
            PlaybackScreenContent(
                state = uiState,
                callbacks = callbacks(
                    onTogglePlayPause = { toggles += 1 },
                    onSeek = { seeks += it }
                ),
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        assertVisible()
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
        assertVisible()
        composeRule.runOnIdle { uiState = uiState.copy(positionMs = 40_000L) }
        composeRule.waitForIdle()
        advance(controls, 999L)
        assertVisible()
        advance(controls, 1L)
        assertHidden()
        composeRule.onNodeWithText("Hello caption").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_seekDescription, "0:40", "2:00")
        ).assertDoesNotExist()

        composeRule.onRoot().performTouchInput { click() }
        composeRule.waitForIdle()
        assertVisible()
        composeRule.onNodeWithText("Hello caption").assertIsDisplayed()
        assertEquals(0, toggles)
        assertTrue(seeks.isEmpty())
    }

    @Test
    fun `scrubbing holds overlay open and release seeks then restarts idle`() {
        val controls = controls()
        val seeks = mutableListOf<Long>()
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(),
                callbacks = callbacks(onSeek = { seeks += it }),
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        assertVisible()
        val seekNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)
        )
        seekNode.performTouchInput {
            down(center)
            moveTo(Offset(center.x + width * 0.25f, center.y))
        }
        composeRule.waitForIdle()
        advance(controls, 5_000L)
        assertVisible()
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performTouchInput { up() }
        composeRule.waitForIdle()
        assertTrue(seeks.isNotEmpty())
        assertTrue(seeks.last() > 30_000L)
        advance(controls, 2_999L)
        assertVisible()
        advance(controls, 1L)
        assertHidden()
    }

    @Test
    fun `paused and buffering states keep controls visible without auto hide`() {
        val controls = controls()
        var uiState by mutableStateOf(readyState())
        setPlaybackContent {
            PlaybackScreenContent(
                state = uiState,
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        composeRule.runOnIdle { uiState = uiState.copy(isPlaying = false) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).assertIsDisplayed()
        advance(controls, 60_000L)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).assertIsDisplayed()

        composeRule.runOnIdle { uiState = readyState() }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()

        composeRule.runOnIdle {
            uiState = readyState(phase = PlaybackUiPhase.Buffering)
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
            PlaybackScreenContent(
                state = uiState,
                callbacks = callbacks(
                    onRetry = { retries += 1 },
                    onTogglePlayPause = { toggles += 1 }
                ),
                controls = controls,
                touchExplorationEnabled = false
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
            uiState = readyState(phase = PlaybackUiPhase.Failed(message))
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

        composeRule.runOnIdle { uiState = readyState() }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_pauseDescription)
        ).assertIsDisplayed()
        advance(controls, 3_000L)
        assertHidden()
        composeRule.onRoot().performTouchInput { click() }
        composeRule.waitForIdle()
        assertVisible()
        assertEquals(0, toggles)
    }

    @Test
    fun `touch exploration prevents auto hide and reveals hidden controls immediately`() {
        val controls = controls()
        var touchExplorationEnabled by mutableStateOf(false)
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(),
                callbacks = callbacks(),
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
    fun `non touch exploration respects system recommended controls timeout`() {
        val controls = controls()
        val recommended = RecordingAccessibilityManager().apply {
            recommendedTimeout = { original -> original + 4_000L }
        }
        setPlaybackContent(accessibility = recommended) {
            PlaybackScreenContent(
                state = readyState(),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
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
            PlaybackScreen(
                state = readyState(),
                onClose = {},
                onRetry = {},
                onTogglePlayPause = {},
                onSeek = {},
                onReplay = {}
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
    fun `steady fallback notice keeps a readable interval before receding`() {
        val controls = controls()
        val uiState = readyState(reason = PlaybackReason.PlaybackError)
        setPlaybackContent {
            PlaybackScreenContent(
                state = uiState,
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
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
        assertHidden()
        composeRule.onNodeWithText(context.getString(R.string.playback_fallbackTitle))
            .assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp")
    fun `compact landscape fills dark surface and settings sheet stays reachable`() {
        val controls = controls()
        var closes = 0
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(
                    isPlaying = false,
                    extras = PlaybackExtrasUi(
                        available = true,
                        chapters = PlaybackChaptersUi.Loaded(
                            chapters = listOf(PlaybackChapterUi("c1", "One", 10_000L)),
                            analysis = PlaybackMarkerAnalysisState.Completed,
                            analysisPending = false
                        )
                    )
                ),
                callbacks = callbacks(onClose = { closes += 1 }),
                controls = controls,
                touchExplorationEnabled = false,
                playerSurface = { modifier ->
                    Box(modifier.testTag("player-surface"))
                }
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player-surface")
            .assertWidthIsEqualTo(640.dp)
            .assertHeightIsEqualTo(360.dp)
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_subtitlesManage))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsClose))
            .performScrollTo()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsClose))
            .assertDoesNotExist()
        composeRule.onNodeWithTag("playback-settings-sheet").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_close))
            .assertIsDisplayed()
        assertEquals(0, closes)
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp", fontScale = 2f)
    fun `rtl two hundred percent keeps overlay controls and settings reachable`() {
        val controls = controls()
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(
                    isPlaying = false,
                    extras = PlaybackExtrasUi(
                        available = true,
                        subtitleOverlayText = "Hello caption",
                        chapters = PlaybackChaptersUi.Loaded(
                            chapters = listOf(PlaybackChapterUi("c1", "One", 10_000L)),
                            analysis = PlaybackMarkerAnalysisState.Completed,
                            analysisPending = false
                        )
                    )
                ),
                callbacks = callbacks(),
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Hello caption").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.playback_close))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_playDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        )
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsClose))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        composeRule.onNodeWithText("Player settings").assertDoesNotExist()
        composeRule.onNodeWithText("Play").assertDoesNotExist()
    }

    @Test
    fun `back dismisses settings sheet before closing playback`() {
        val controls = controls()
        var closes = 0
        val owner = TestBackDispatcherOwner()
        val backInput = TestBackInput()
        owner.navigationEventDispatcher.addInput(backInput)
        setPlaybackContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                BackHandler { closes += 1 }
                PlaybackScreenContent(
                    state = readyState(extras = PlaybackExtrasUi(available = true)),
                    callbacks = callbacks(onClose = { closes += 1 }),
                    controls = controls,
                    touchExplorationEnabled = false
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsTitle))
            .assertIsDisplayed()
        composeRule.waitForIdle()

        composeRule.runOnIdle { backInput.pressBack() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsClose))
            .assertDoesNotExist()
        composeRule.onNodeWithTag("playback-settings-sheet").assertDoesNotExist()
        assertEquals(0, closes)

        composeRule.runOnIdle { backInput.pressBack() }
        composeRule.waitForIdle()
        assertEquals(1, closes)
    }

    @Test
    fun `system back on settings dialog dismisses sheet without leaving playback`() {
        val controls = controls()
        var closes = 0
        setPlaybackContent {
            PlaybackScreenContent(
                state = readyState(extras = PlaybackExtrasUi(available = true)),
                callbacks = callbacks(onClose = { closes += 1 }),
                controls = controls,
                touchExplorationEnabled = false
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.playback_settingsOpenDescription)
        ).performClick()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsTitle))
            .assertIsDisplayed()
        composeRule.waitForIdle()
        val dialog = checkNotNull(ShadowDialog.getLatestDialog() as? ComponentDialog)
        composeRule.runOnUiThread { dialog.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.playback_settingsClose))
            .assertDoesNotExist()
        composeRule.onNodeWithTag("playback-settings-sheet").assertDoesNotExist()
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        assertEquals(0, closes)
    }

    @Test
    fun `back closes playback while controls are hidden`() {
        val controls = controls()
        var closes = 0
        val owner = TestBackDispatcherOwner()
        val backInput = TestBackInput()
        owner.navigationEventDispatcher.addInput(backInput)
        setPlaybackContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                BackHandler { closes += 1 }
                PlaybackScreenContent(
                    state = readyState(),
                    callbacks = callbacks(onClose = { closes += 1 }),
                    controls = controls,
                    touchExplorationEnabled = false
                )
            }
        }
        composeRule.waitForIdle()
        advance(controls, 3_000L)
        assertHidden()
        composeRule.runOnIdle { backInput.pressBack() }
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

    private class TestBackDispatcherOwner : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher = NavigationEventDispatcher()
    }

    private class TestBackInput : NavigationEventInput() {
        fun pressBack() {
            dispatchOnBackCompleted()
        }
    }
}
