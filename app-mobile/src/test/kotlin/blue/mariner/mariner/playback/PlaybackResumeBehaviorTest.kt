package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.downloads.sampleLocalCopy
import blue.mariner.mariner.offline.OfflineLocalPlaybackState
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackResumeBehaviorTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private inner class SavedPlayback(
        positionSeconds: Double = 45.0,
        behaviour: PlaybackResumeBehaviour = PlaybackResumeBehaviour.Ask
    ) {
        val gateway = FakePlaybackGateway().apply {
            playbackStateHandler = {
                samplePlaybackState(positionSeconds = positionSeconds, durationSeconds = 100.0)
            }
        }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
        val source = FakePlaybackPreferencesSource(PlaybackPreferences(resumeBehaviour = behaviour))
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            session = session,
            engine = engine,
            preferencesSource = source
        )

        suspend fun awaitPrompt() {
            viewModel.load("item-1", "Arrival")
            val state = viewModel.uiState.awaitState { it.resumePrompt != null }
            assertEquals(PlaybackResumePromptUi(45_000L, 100_000L), state.resumePrompt)
            assertTrue(engine.prepares.isEmpty())
        }

        suspend fun assertStartedAt(positionMs: Long) {
            awaitCondition { engine.prepares.size == 1 }
            assertEquals(positionMs, engine.prepares.single().startPositionMs)
            assertNull(viewModel.uiState.value.resumePrompt)
        }
    }

    private suspend fun withPrompt(check: suspend SavedPlayback.() -> Unit) {
        val playback = SavedPlayback()
        try {
            playback.awaitPrompt()
            playback.check()
        } finally {
            playback.viewModel.close()
        }
    }

    @Test
    fun `resume ask pauses with prompt and starts at chosen position without writing progress`() =
        runTest {
            withPrompt {
                assertTrue(gateway.updateRequests.isEmpty())
                viewModel.resumeFromPrompt()
                viewModel.restartFromPrompt()
                assertStartedAt(45_000L)
                assertTrue(gateway.updateRequests.isEmpty())
            }
        }

    @Test
    fun `resume prompt restart starts over and preserves saved progress until writes`() = runTest {
        withPrompt {
            viewModel.restartFromPrompt()
            viewModel.resumeFromPrompt()
            assertStartedAt(0L)
            assertTrue(gateway.updateRequests.isEmpty())
        }
    }

    @Test
    fun `resume resume restart and threshold decisions skip the prompt where documented`() =
        runTest {
            suspend fun checkStart(
                behaviour: PlaybackResumeBehaviour,
                saved: Double,
                expectedMs: Long
            ) {
                with(SavedPlayback(saved, behaviour)) {
                    viewModel.load("item-1", "Arrival")
                    assertStartedAt(expectedMs)
                    viewModel.close()
                }
            }
            checkStart(PlaybackResumeBehaviour.Resume, 45.0, 45_000L)
            checkStart(PlaybackResumeBehaviour.Restart, 45.0, 0L)
            checkStart(PlaybackResumeBehaviour.Ask, 30.0, 30_000L)
            checkStart(PlaybackResumeBehaviour.Ask, 85.0, 85_000L)
        }

    @Test
    fun `local offline resume follows the ask preference with zero network`() = runTest {
        val file = Files.createTempFile("resume-local", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2, 3))
            val gateway = FakePlaybackGateway()
            gateway.localCopyHandler = { itemId -> sampleLocalCopy(file = file, itemId = itemId) }
            gateway.localResumeHandler = { itemId ->
                OfflineLocalPlaybackState(
                    itemId = itemId,
                    positionSeconds = 45.0,
                    durationSeconds = 100.0,
                    completed = false,
                    updatedAt = 1L
                )
            }
            gateway.technicalInfoHandler = { error("network technical info requested") }
            gateway.playbackStateHandler = { error("network playback state requested") }
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                engine = engine,
                preferencesSource = FakePlaybackPreferencesSource(
                    PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Ask)
                )
            )
            viewModel.load("item-1", "Arrival")
            val prompt = viewModel.uiState.awaitState { it.resumePrompt != null }
            assertTrue(prompt.isLocal)
            assertEquals(45_000L, prompt.resumePrompt?.positionMs)
            assertTrue(engine.prepares.isEmpty())
            assertTrue(gateway.saveLocalResumeRequests.isEmpty())

            viewModel.restartFromPrompt()
            awaitCondition { engine.prepares.size == 1 }
            assertEquals(0L, engine.prepares.single().startPositionMs)
            assertTrue(gateway.technicalInfoRequests.isEmpty())
            assertTrue(gateway.playbackStateRequests.isEmpty())
            assertTrue(gateway.saveLocalResumeRequests.isEmpty())
            viewModel.close()
        } finally {
            file.delete()
        }
    }

    @Test
    fun `prompt is cleared by cancel close background and auth reset`() = runTest {
        withPrompt {
            viewModel.close()
            assertNull(viewModel.uiState.value.resumePrompt)
        }
        withPrompt {
            viewModel.onBackground()
            val prompt = PlaybackResumePromptUi(45_000L, 100_000L)
            assertEquals(prompt, viewModel.uiState.value.resumePrompt)
            assertTrue(engine.prepares.isEmpty())
            viewModel.onForeground()
            assertEquals(prompt, viewModel.uiState.value.resumePrompt)
            viewModel.resumeFromPrompt()
            assertStartedAt(45_000L)
        }
        withPrompt {
            session.sessionState.value = null
            viewModel.uiState.awaitState { it.resumePrompt == null }
            viewModel.resumeFromPrompt()
            assertTrue(engine.prepares.isEmpty())
        }
    }

    @Test
    fun `retry after failed prepare preserves the chosen start position`() = runTest {
        withPrompt {
            engine.prepareFailure = RuntimeException("decoder failure")
            viewModel.restartFromPrompt()
            viewModel.uiState.awaitState { it.phase is PlaybackUiPhase.Failed }
            assertStartedAt(0L)
            engine.prepareFailure = null
            viewModel.retry()
            awaitCondition { engine.prepares.size == 2 }
            assertEquals(0L, engine.prepares.last().startPositionMs)
            assertNull(viewModel.uiState.value.resumePrompt)
        }
    }

    @Test
    fun `resume preference change while prompt is open resolves the prompt`() = runTest {
        withPrompt {
            source.emit(PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Resume))
            assertStartedAt(45_000L)
        }
        withPrompt {
            source.emit(PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Restart))
            assertStartedAt(0L)
        }
    }

    @Test
    fun `cancelled resume prompt returns to loadable idle state`() = runTest {
        withPrompt {
            viewModel.cancelResumePrompt()
            assertNull(viewModel.uiState.value.resumePrompt)
            assertEquals(PlaybackUiPhase.Idle, viewModel.uiState.value.phase)
            assertEquals("", viewModel.uiState.value.itemId)
            assertTrue(engine.prepares.isEmpty())
            awaitPrompt()
            viewModel.resumeFromPrompt()
            assertStartedAt(45_000L)
        }
    }

    @Test
    fun `resume preference change while prompt is backgrounded resolves on foreground`() = runTest {
        withPrompt {
            viewModel.onBackground()
            source.emit(PlaybackPreferences(resumeBehaviour = PlaybackResumeBehaviour.Resume))
            withContext(Dispatchers.Default) { delay(30L) }
            assertTrue(engine.prepares.isEmpty())
            assertTrue(viewModel.uiState.value.resumePrompt != null)
            viewModel.onForeground()
            assertStartedAt(45_000L)
        }
    }
}
