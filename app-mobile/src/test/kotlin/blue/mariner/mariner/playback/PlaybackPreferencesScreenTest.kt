package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackNextUpItem
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.core.playback.PlaybackOnFinishBehaviour
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour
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
internal class PlaybackPreferencesScreenTest : PlaybackScreenFixture() {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private fun nextUpState(seconds: Int?) = PlaybackUiState(
        title = "Arrival",
        phase = PlaybackUiPhase.Ended,
        extras = PlaybackExtrasUi(
            available = true,
            nextUp = nextEpisode,
            nextUpRemainingSeconds = seconds
        )
    )

    private fun autoplayGateway() = FakePlaybackGateway().apply {
        nextUpHandler = {
            PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
        }
    }

    private fun finishPlayback(engine: FakePlaybackEngine, viewModel: PlaybackViewModel) {
        composeRule.waitUntil(timeoutMillis = 5_000L) { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.phase == PlaybackUiPhase.Ready
        }
        engine.emit(PlaybackEngineEvent.Ended)
    }

    @Test
    fun `next up card shows localized countdown stay action and accessible live text`() {
        showScreen(nextUpState(7).copy(durationMs = 100_000L, positionMs = 100_000L))
        text(R.string.playback_nextUpCountdown, 7).assertIsDisplayed()
        text(R.string.playback_nextUpStay).clickTouchTarget()
        assertEquals(1, calls(Action.DismissNextUp))
        text(R.string.playback_nextUpPlay).clickTouchTarget()
        assertEquals(1, plays.size)
        text(R.string.playback_replay).clickTouchTarget()
        assertEquals(1, calls(Action.Replay))
        text(R.string.playback_close).clickTouchTarget()
        assertEquals(1, calls(Action.Close))
    }

    @Test
    fun `next up countdown is not a changing live region while the offer stays polite`() {
        showScreen(nextUpState(7))
        text(R.string.playback_nextUpTitle)
            .assert(
                SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
            )
        text(R.string.playback_nextUpCountdown, 7)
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
        showScreen(nextUpState(null))
        text(R.string.playback_nextUpCountdown, 10).assertDoesNotExist()
        text(R.string.playback_nextUpTitle).assertIsDisplayed()
    }

    @Test
    fun `resume prompt shows position choices touch targets and clears via callbacks`() {
        showScreen(
            PlaybackUiState(
                title = "Arrival",
                phase = PlaybackUiPhase.Loading,
                resumePrompt = PlaybackResumePromptUi(45_000L, 100_000L)
            )
        )
        text(R.string.playback_resumePromptTitle).assertIsDisplayed()
        text(R.string.playback_resumePromptMessage, "0:45").assertIsDisplayed()
        text(R.string.playback_resumePromptResume).clickTouchTarget()
        assertEquals(1, calls(Action.Resume))
        text(R.string.playback_resumePromptRestart).clickTouchTarget()
        assertEquals(1, calls(Action.Restart))
        text(R.string.common_cancel).clickTouchTarget()
        assertEquals(1, calls(Action.Close))
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h1600dp", fontScale = 1.3f)
    fun `arabic rtl large font renders prompt and countdown strings and targets`() {
        composeRule.setContent {
            MarinerTheme {
                Column {
                    Screen(nextUpState(4))
                }
            }
        }
        text(R.string.playback_nextUpCountdown, 4).assertIsDisplayed()
        text(R.string.playback_nextUpStay)
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        text(R.string.playback_nextUpTitle).assertIsDisplayed()
    }

    @Test
    fun `playback route emits finish navigation and autoplay callbacks through route wiring`() {
        val gateway = autoplayGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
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
        finishPlayback(engine, viewModel)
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
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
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
        finishPlayback(engine, viewModel)
        composeRule.waitUntil(timeoutMillis = 5_000L) { opened == "item-1" }
        assertEquals("item-1", opened)
        viewModel.close()
    }

    @Test
    fun `playback route events are ignored while lifecycle is stopped`() {
        val gateway = autoplayGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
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
        finishPlayback(engine, viewModel)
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
