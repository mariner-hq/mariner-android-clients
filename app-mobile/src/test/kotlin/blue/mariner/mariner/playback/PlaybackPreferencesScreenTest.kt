package blue.mariner.mariner.playback

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.PlaybackNextUpItem
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.core.playback.PlaybackOnFinishBehaviour
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour
import blue.mariner.mariner.core.testing.MainDispatcherRule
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
@Config(qualifiers = "w600dp-h1600dp")
class PlaybackPreferencesScreenTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `next up card shows localized countdown stay action and accessible live text`() {
        var plays = 0
        var replays = 0
        var closes = 0
        var dismisses = 0
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        title = "Arrival",
                        phase = PlaybackUiPhase.Ended,
                        durationMs = 100_000L,
                        positionMs = 100_000L,
                        extras = PlaybackExtrasUi(
                            available = true,
                            nextUp = PlaybackNextUpUi("item-2", "Next Episode"),
                            nextUpRemainingSeconds = 7
                        )
                    ),
                    onClose = { closes += 1 },
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = { replays += 1 },
                    onPlayNext = { _, _ -> plays += 1 },
                    onDismissNextUp = { dismisses += 1 }
                )
            }
        }
        composeRule.onNodeWithText(
            context.getString(R.string.playback_nextUpCountdown, 7)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpStay))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, dismisses)
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpPlay))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, plays)
        composeRule.onNodeWithText(context.getString(R.string.playback_replay))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, replays)
        composeRule.onNodeWithText(context.getString(R.string.playback_close))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, closes)
    }

    @Test
    fun `next up countdown is not a changing live region while the offer stays polite`() {
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        title = "Arrival",
                        phase = PlaybackUiPhase.Ended,
                        extras = PlaybackExtrasUi(
                            available = true,
                            nextUp = PlaybackNextUpUi("item-2", "Next Episode"),
                            nextUpRemainingSeconds = 7
                        )
                    ),
                    onClose = {},
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpTitle))
            .assert(
                SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
            )
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpCountdown, 7))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.StateDescription,
                    context.getString(R.string.playback_nextUpCountdown, 7)
                )
            )
    }

    @Test
    fun `next up card omits countdown when autoplay is off`() {
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        title = "Arrival",
                        phase = PlaybackUiPhase.Ended,
                        extras = PlaybackExtrasUi(
                            available = true,
                            nextUp = PlaybackNextUpUi("item-2", "Next Episode"),
                            nextUpRemainingSeconds = null
                        )
                    ),
                    onClose = {},
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpCountdown, 10))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpTitle))
            .assertIsDisplayed()
    }

    @Test
    fun `resume prompt shows position choices touch targets and clears via callbacks`() {
        var resumes = 0
        var restarts = 0
        var closes = 0
        composeRule.setContent {
            MarinerTheme {
                PlaybackScreen(
                    state = PlaybackUiState(
                        title = "Arrival",
                        phase = PlaybackUiPhase.Loading,
                        resumePrompt = PlaybackResumePromptUi(45_000L, 100_000L)
                    ),
                    onClose = { closes += 1 },
                    onRetry = {},
                    onTogglePlayPause = {},
                    onSeek = {},
                    onReplay = {},
                    onResumeFromPrompt = { resumes += 1 },
                    onRestartFromPrompt = { restarts += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.playback_resumePromptTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.playback_resumePromptMessage, "0:45")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_resumePromptResume))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, resumes)
        composeRule.onNodeWithText(context.getString(R.string.playback_resumePromptRestart))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, restarts)
        composeRule.onNodeWithText(context.getString(R.string.common_cancel))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, closes)
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h1600dp", fontScale = 1.3f)
    fun `arabic rtl large font renders prompt and countdown strings and targets`() {
        composeRule.setContent {
            MarinerTheme {
                Column {
                    PlaybackScreen(
                        state = PlaybackUiState(
                            title = "Arrival",
                            phase = PlaybackUiPhase.Ended,
                            extras = PlaybackExtrasUi(
                                available = true,
                                nextUp = PlaybackNextUpUi("item-2", "Next Episode"),
                                nextUpRemainingSeconds = 4
                            )
                        ),
                        onClose = {},
                        onRetry = {},
                        onTogglePlayPause = {},
                        onSeek = {},
                        onReplay = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText(
            context.getString(R.string.playback_nextUpCountdown, 4)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpStay))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText(context.getString(R.string.playback_nextUpTitle))
            .assertIsDisplayed()
    }

    @Test
    fun `playback route emits finish navigation and autoplay callbacks through route wiring`() {
        val gateway = FakePlaybackGateway()
        gateway.nextUpHandler = {
            PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
        }
        val engine = FakePlaybackEngine()
        val viewModel = createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = FakePlaybackPreferencesSource(
                PlaybackPreferences(
                    autoplayNext = true,
                    nextUpWait = 0,
                    onFinish = PlaybackOnFinishBehaviour.Home,
                    resumeBehaviour = PlaybackResumeBehaviour.Resume
                )
            )
        )
        val events = mutableListOf<PlaybackEvent>()
        composeRule.setContent {
            MarinerTheme {
                PlaybackRoute(
                    itemId = "item-1",
                    title = "Arrival",
                    onBack = {},
                    onPlayNext = { id, title -> events += PlaybackEvent.PlayNext(id, title) },
                    viewModel = viewModel
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.phase == PlaybackUiPhase.Ready
        }
        engine.emit(PlaybackEngineEvent.Ended)
        composeRule.waitUntil(timeoutMillis = 5_000L) { events.isNotEmpty() }
        assertEquals(
            listOf<PlaybackEvent>(PlaybackEvent.PlayNext("item-2", "Next Episode")),
            events
        )
        assertTrue(viewModel.uiState.value.extras.nextUp == null)
    }

    @Test
    fun `playback route emits details navigation after local finish`() {
        val gateway = FakePlaybackGateway()
        val engine = FakePlaybackEngine()
        val viewModel = createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = FakePlaybackPreferencesSource(
                PlaybackPreferences(
                    autoplayNext = false,
                    onFinish = PlaybackOnFinishBehaviour.Details,
                    resumeBehaviour = PlaybackResumeBehaviour.Resume
                )
            )
        )
        var opened: String? = null
        composeRule.setContent {
            MarinerTheme {
                PlaybackRoute(
                    itemId = "item-1",
                    title = "Arrival",
                    onBack = {},
                    onOpenDetails = { opened = it },
                    viewModel = viewModel
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.phase == PlaybackUiPhase.Ready
        }
        engine.emit(PlaybackEngineEvent.Ended)
        composeRule.waitUntil(timeoutMillis = 5_000L) { opened == "item-1" }
        assertEquals("item-1", opened)
        viewModel.close()
    }

    @Test
    fun `playback route events are ignored while lifecycle is stopped`() {
        val gateway = FakePlaybackGateway()
        gateway.nextUpHandler = {
            PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
        }
        val engine = FakePlaybackEngine()
        val viewModel = createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            preferencesSource = FakePlaybackPreferencesSource(
                PlaybackPreferences(
                    autoplayNext = true,
                    nextUpWait = 0,
                    resumeBehaviour = PlaybackResumeBehaviour.Resume
                )
            )
        )
        val events = mutableListOf<String>()
        val lifecycleOwner = object : androidx.lifecycle.LifecycleOwner {
            val registry = androidx.lifecycle.LifecycleRegistry(this)
            override val lifecycle: androidx.lifecycle.Lifecycle get() = registry
        }
        composeRule.runOnUiThread {
            lifecycleOwner.registry.currentState = androidx.lifecycle.Lifecycle.State.CREATED
        }
        composeRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.lifecycle.compose.LocalLifecycleOwner provides lifecycleOwner
            ) {
                MarinerTheme {
                    PlaybackRoute(
                        itemId = "item-1",
                        title = "Arrival",
                        onBack = {},
                        onPlayNext = { id, _ -> events += id },
                        viewModel = viewModel
                    )
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.phase == PlaybackUiPhase.Ready
        }
        engine.emit(PlaybackEngineEvent.Ended)
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.phase == PlaybackUiPhase.Ended &&
                viewModel.uiState.value.extras.nextUp != null
        }
        composeRule.waitForIdle()
        assertTrue(events.isEmpty())

        composeRule.runOnUiThread {
            lifecycleOwner.registry.currentState = androidx.lifecycle.Lifecycle.State.STARTED
        }
        composeRule.waitForIdle()
        assertTrue(events.isEmpty())
        viewModel.close()
    }
}
