package blue.mariner.mariner.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.PlaybackNextUpItem
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackResumeBehaviour
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackNextUpPlaybackTest {
    @get:Rule
    val mainDispatcherRule = PlaybackTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `next up is not requested before ended or near end`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.nextUpHandler = {
            PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next"))
        }
        val engine = FakePlaybackEngine()
        val ticker = FakePlaybackTicker()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            ticker = ticker
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        engine.positionMs = 20_000L
        ticker.tick()
        withContext(Dispatchers.Default) { delay(30L) }
        assertTrue(gateway.nextUpRequests.isEmpty())
        assertNull(viewModel.uiState.value.extras.nextUp)
        viewModel.close()
    }

    @Test
    fun `ended playback loads next up exposes metadata and reoffers after replay`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.nextUpHandler = {
            PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }

        engine.emit(PlaybackEngineEvent.Ended)
        val ended = viewModel.uiState.awaitState { it.extras.nextUp != null }
        assertEquals(PlaybackNextUpUi("item-2", "Next Episode"), ended.extras.nextUp)
        assertEquals(listOf("item-1"), gateway.nextUpRequests)

        engine.emit(PlaybackEngineEvent.Ended)
        viewModel.onForeground()
        withContext(Dispatchers.Default) { delay(30L) }
        assertEquals(1, gateway.nextUpRequests.size)
        assertEquals(
            PlaybackNextUpUi("item-2", "Next Episode"),
            viewModel.uiState.value.extras.nextUp
        )

        viewModel.replay()
        awaitCondition { engine.prepares.size == 2 }
        assertNull(viewModel.uiState.value.extras.nextUp)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.emit(PlaybackEngineEvent.Ended)
        val reoffered = viewModel.uiState.awaitState { it.extras.nextUp != null }
        assertEquals("item-2", reoffered.extras.nextUp?.itemId)
        assertEquals(2, gateway.nextUpRequests.size)
        viewModel.close()
    }

    @Test
    fun `near end position triggers next up once while ready`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.nextUpHandler = {
            PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next"))
        }
        val engine = FakePlaybackEngine()
        engine.duration = 100_000L
        val ticker = FakePlaybackTicker()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            ticker = ticker
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.positionMs = 100_000L
        ticker.tick()
        awaitCondition { gateway.nextUpRequests.size == 1 }
        viewModel.close()
    }

    @Test
    fun `none error and guarded items do not show a next up card`() = runTest {
        val cases = listOf(
            "none" to PlaybackNextUpResult.None,
            "self" to PlaybackNextUpResult.Available(PlaybackNextUpItem("item-1", "Self")),
            "blank" to PlaybackNextUpResult.Available(PlaybackNextUpItem(" ", "Blank")),
            "album" to PlaybackNextUpResult.Available(
                PlaybackNextUpItem("item-2", "Track", albumId = "album-1")
            ),
            "missing" to PlaybackNextUpResult.Available(
                PlaybackNextUpItem("item-2", "Missing", missingSince = 1_720_000_000L)
            )
        )
        cases.forEach { (_, result) ->
            val gateway = FakePlaybackGateway()
            gateway.nextUpHandler = { result }
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context = context,
                gateway = gateway,
                engine = engine
            )
            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            engine.emit(PlaybackEngineEvent.Ended)
            awaitCondition { gateway.nextUpRequests.size == 1 }
            withContext(Dispatchers.Default) { delay(30L) }
            assertEquals(PlaybackUiPhase.Ended, viewModel.uiState.value.phase)
            assertNull(viewModel.uiState.value.extras.nextUp)
            viewModel.close()
        }

        val errorGateway = FakePlaybackGateway()
        errorGateway.nextUpHandler = { throw MarinerError.Network(IOException("offline")) }
        val errorEngine = FakePlaybackEngine()
        val errorViewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = errorGateway,
            engine = errorEngine
        )
        errorViewModel.load("item-1", "Arrival")
        awaitCondition { errorEngine.prepares.size == 1 }
        errorEngine.emit(PlaybackEngineEvent.Ready)
        errorViewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        errorEngine.emit(PlaybackEngineEvent.Ended)
        awaitCondition { errorGateway.nextUpRequests.size == 1 }
        withContext(Dispatchers.Default) { delay(30L) }
        assertEquals(PlaybackUiPhase.Ended, errorViewModel.uiState.value.phase)
        assertNull(errorViewModel.uiState.value.extras.nextUp)
        errorViewModel.close()
    }

    @Test
    fun `next up unauthorized routes session expiry`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.nextUpHandler = { throw MarinerError.Unauthorized() }
        val session = FakeSessionGateway()
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            session = session,
            engine = engine
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.emit(PlaybackEngineEvent.Ended)

        awaitCondition { session.unauthorizedCalls == 1 }
        assertNull(session.session.value)
        assertNull(viewModel.uiState.value.extras.nextUp)
        viewModel.close()
    }

    @Test
    fun `next up timeout maps to no card without crashing`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.nextUpHandler = {
            CompletableDeferred<PlaybackNextUpResult>().await()
        }
        val engine = FakePlaybackEngine()
        val timing = testPlaybackTiming.copy(nextUpTimeoutMs = 25L)
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            timing = timing
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.emit(PlaybackEngineEvent.Ended)
        awaitCondition { gateway.nextUpRequests.size == 1 }
        withContext(Dispatchers.Default) { delay(60L) }
        assertEquals(PlaybackUiPhase.Ended, viewModel.uiState.value.phase)
        assertNull(viewModel.uiState.value.extras.nextUp)
        settleAndClose(viewModel)
    }

    @Test
    fun `next up transient failure is retryable on a later evaluation`() = runTest {
        val gateway = FakePlaybackGateway()
        var attempts = 0
        gateway.nextUpHandler = {
            attempts += 1
            if (attempts == 1) {
                throw MarinerError.Network(IOException("offline"))
            }
            PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.emit(PlaybackEngineEvent.Ended)
        awaitCondition { gateway.nextUpRequests.size == 1 }
        withContext(Dispatchers.Default) { delay(40L) }
        assertNull(viewModel.uiState.value.extras.nextUp)

        viewModel.onForeground()
        awaitCondition { gateway.nextUpRequests.size == 2 }
        val card = viewModel.uiState.awaitState { it.extras.nextUp != null }
        assertEquals("item-2", card.extras.nextUp?.itemId)
        viewModel.close()
    }

    @Test
    fun `same item replay in flight refetches and offers next up cleanly`() = runTest {
        val gateway = FakePlaybackGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<PlaybackNextUpResult>()
        var calls = 0
        gateway.nextUpHandler = {
            calls += 1
            if (calls == 1) {
                started.complete(Unit)
                release.await()
            } else {
                PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
            }
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.emit(PlaybackEngineEvent.Ended)
        awaitCondition { started.isCompleted }

        viewModel.replay()
        awaitCondition { engine.prepares.size == 2 }
        release.complete(
            PlaybackNextUpResult.Available(PlaybackNextUpItem("item-3", "Stale"))
        )
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.emit(PlaybackEngineEvent.Ended)
        val offered = viewModel.uiState.awaitState { it.extras.nextUp != null }
        assertEquals("item-2", offered.extras.nextUp?.itemId)
        assertEquals(2, gateway.nextUpRequests.size)
        settleAndClose(viewModel)
    }

    private suspend fun settleAndClose(viewModel: PlaybackViewModel) {
        viewModel.close()
        withContext(Dispatchers.Default) { delay(100L) }
    }

    @Test
    fun `next up card carries available artwork runtime and episode context`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.nextUpDetailsHandler = {
            PlaybackNextUpFetchResult.Available(
                PlaybackNextUpDetails(
                    item = PlaybackNextUpItem("item-2", "Next Episode"),
                    posterUrl = "https://media.example.com/poster.jpg",
                    runtimeMinutes = 45L,
                    episodeNumber = 2L
                )
            )
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.emit(PlaybackEngineEvent.Ended)
        val offered = viewModel.uiState.awaitState { it.extras.nextUp != null }
        val card = requireNotNull(offered.extras.nextUp)
        assertEquals("item-2", card.itemId)
        assertTrue(card.hasArtwork)
        assertEquals(45L, card.runtimeMinutes)
        assertEquals(2L, card.episodeNumber)
        viewModel.close()
    }

    @Test
    fun `stale next up response after item change is ignored`() = runTest {
        val gateway = FakePlaybackGateway()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<PlaybackNextUpResult>()
        gateway.nextUpHandler = {
            started.complete(Unit)
            release.await()
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine
        )
        viewModel.load("item-1", "Old")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.emit(PlaybackEngineEvent.Ended)
        awaitCondition { started.isCompleted }

        viewModel.load("item-2", "New")
        awaitCondition { engine.prepares.size == 2 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        release.complete(
            PlaybackNextUpResult.Available(PlaybackNextUpItem("item-3", "Stale"))
        )
        withContext(Dispatchers.Default) { delay(40L) }

        assertEquals("item-2", viewModel.uiState.value.itemId)
        assertNull(viewModel.uiState.value.extras.nextUp)
        assertEquals(listOf("item-1"), gateway.nextUpRequests)
        assertFalse(viewModel.uiState.value.isLocal)
        viewModel.close()
    }

    @Test
    fun `local playback fallback to online clears local next up flag`() = runTest {
        val file = java.nio.file.Files.createTempFile("next-up-local", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2, 3))
            val gateway = FakePlaybackGateway()
            gateway.localCopyHandler = { itemId ->
                blue.mariner.mariner.downloads.sampleLocalCopy(file = file, itemId = itemId)
            }
            gateway.nextUpHandler = {
                PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
            }
            val engine = FakePlaybackEngine()
            val viewModel = mainDispatcherRule.createPlaybackViewModel(
                context,
                gateway = gateway,
                engine = engine
            )
            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            val local = viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
            assertTrue(local.isLocal)
            assertFalse(local.extras.available)

            gateway.localCopyHandler = { null }
            viewModel.retry()
            awaitCondition { engine.prepares.size == 2 }
            engine.emit(PlaybackEngineEvent.Ready)
            viewModel.uiState.awaitState {
                it.phase == PlaybackUiPhase.Ready && it.extras.available
            }
            engine.emit(PlaybackEngineEvent.Ended)
            val offered = viewModel.uiState.awaitState { it.extras.nextUp != null }
            assertEquals("item-2", offered.extras.nextUp?.itemId)
            assertEquals(listOf("item-1"), gateway.nextUpRequests)
            viewModel.close()
        } finally {
            file.delete()
        }
    }

    @Test
    fun `dismiss then replay reoffers next up for the same item`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.nextUpHandler = {
            PlaybackNextUpResult.Available(PlaybackNextUpItem("item-2", "Next Episode"))
        }
        val engine = FakePlaybackEngine()
        val viewModel = mainDispatcherRule.createPlaybackViewModel(
            context,
            gateway = gateway,
            engine = engine,
            preferencesSource = FakePlaybackPreferencesSource(
                PlaybackPreferences(
                    autoplayNext = false,
                    resumeBehaviour = PlaybackResumeBehaviour.Resume
                )
            )
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.emit(PlaybackEngineEvent.Ended)
        val offered = viewModel.uiState.awaitState { it.extras.nextUp != null }
        assertEquals("item-2", offered.extras.nextUp?.itemId)

        viewModel.dismissNextUp()
        assertNull(viewModel.uiState.value.extras.nextUp)
        viewModel.replay()
        awaitCondition { engine.prepares.size == 2 }
        assertNull(viewModel.uiState.value.extras.nextUp)
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
        engine.emit(PlaybackEngineEvent.Ended)
        val reoffered = viewModel.uiState.awaitState { it.extras.nextUp != null }
        assertEquals("item-2", reoffered.extras.nextUp?.itemId)
        assertEquals(2, gateway.nextUpRequests.size)
        viewModel.close()
    }
}
