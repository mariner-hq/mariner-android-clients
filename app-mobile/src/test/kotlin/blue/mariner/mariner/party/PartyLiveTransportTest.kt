package blue.mariner.mariner.party

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.party.PartyControlAction
import blue.mariner.mariner.core.playback.party.PartyMember
import blue.mariner.mariner.discovery.awaitState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PartyLiveTransportTest : PartyLiveViewModelFixture() {
    @Test
    fun `same session drift seeks and server echo drives play pause at 1x`() = runTest {
        loadReady()

        emitTransport(position = 40.0, playing = true)
        viewModel.uiState.awaitState { engine.seekCalls.isNotEmpty() }
        assertEquals(listOf(30_000L), engine.seekCalls)
        assertEquals(0, engine.pauseCalls)
        assertEquals(0, engine.playCalls)

        emitTransport(
            position = 40.5,
            playing = false,
            pausedBy = PartyMember("user-2", "Bob")
        )
        viewModel.uiState.awaitState { !it.isPlaying }
        assertEquals(1, engine.pauseCalls)
        assertEquals("Bob", viewModel.uiState.value.pausedBy?.displayName)

        emitTransport(position = 41.0, playing = true)
        viewModel.uiState.awaitState { it.isPlaying }
        assertEquals(1, engine.playCalls)
        assertEquals(1, engine.seekCalls.size)
        assertEquals(120.0, viewModel.uiState.value.durationSeconds, 0.0)
        assertEquals(listOf("720p"), viewModel.uiState.value.sharedTierNames)
    }

    @Test
    fun `seek hold pins target until landed or expired and clears on failure`() = runTest {
        sleeper = ManualPartySleeper()
        loadReady()

        viewModel.seekTo(50.0)
        viewModel.uiState.awaitState {
            gateway.controlRequests.any { it.second == PartyControlAction.Seek(50.0) }
        }
        clock.nowMillis = 5_000L
        ticker.tick()
        val held = viewModel.uiState.awaitState { it.positionSeconds == 50.0 }
        assertEquals(50.0, held.positionSeconds, 0.0)

        emitTransport(position = 49.5, playing = true)
        viewModel.uiState.awaitState { engine.seekCalls.isNotEmpty() }
        ticker.tick()
        viewModel.uiState.awaitState { it.positionSeconds != 50.0 }

        viewModel.seekTo(80.0)
        viewModel.uiState.awaitState { it.positionSeconds == 80.0 }
        clock.nowMillis = 16_000L
        ticker.tick()
        viewModel.uiState.awaitState { it.positionSeconds != 80.0 }

        gateway.controlHandler = { _, _ -> throw MarinerError.Server(500) }
        viewModel.seekTo(15.0)
        val failed = viewModel.uiState.awaitState { it.actionError != null }
        assertEquals(context.getString(R.string.errors_requestFailed), failed.actionError)
        assertFalse(failed.positionSeconds == 15.0)
    }

    @Test
    fun `controls are busy gated and server echo is the playback source of truth`() = runTest {
        val gate = CompletableDeferred<Unit>()
        gateway.controlHandler = { _, _ -> gate.await() }
        loadReady()

        viewModel.togglePlayback()
        assertTrue(viewModel.uiState.value.controlPending)
        viewModel.togglePlayback()
        viewModel.seekTo(40.0)
        viewModel.skip(10.0)
        assertEquals(1, gateway.controlRequests.size)
        assertTrue(gateway.controlRequests.single().second is PartyControlAction.Pause)
        assertTrue(viewModel.uiState.value.controlPending)
        assertEquals(0, engine.pauseCalls)
        assertEquals(0, engine.playCalls)

        gate.complete(Unit)
        viewModel.uiState.awaitState { !it.controlPending }
        assertNull(viewModel.uiState.value.actionError)
        assertEquals(0, engine.pauseCalls)
        emitTransport(position = 30.0, playing = false)
        viewModel.uiState.awaitState { engine.pauseCalls == 1 }
        assertEquals(0, engine.playCalls)
    }

    @Test
    fun `control 401 routes session expiry once`() = runTest {
        gateway.controlHandler = { _, _ -> throw MarinerError.Unauthorized() }
        loadReady()

        viewModel.togglePlayback()
        viewModel.uiState.awaitState { session.sessionState.value == null }
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `natural end stops same-session drift and a new session clears ended`() = runTest {
        loadReady()

        engine.emit(PlaybackEngineEvent.Ended)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.PlaybackEnded }
        emitTransport(position = 60.0, playing = true)
        emitTransport(position = 80.0, playing = false)
        runCurrent()
        assertEquals(PartyLivePhase.PlaybackEnded, viewModel.uiState.value.phase)
        assertTrue(engine.seekCalls.isEmpty())
        assertEquals(0, engine.playCalls)
        assertEquals(0, engine.pauseCalls)

        emitTransport(
            sessionId = "party-session-2",
            startSeconds = 0.0,
            position = 10.0,
            playing = true
        )
        viewModel.uiState.awaitState { engine.prepares.size == 2 }
        assertTrue(engine.prepares.last().request.source.url.contains("party-session-2"))
        viewModel.onBackground()
    }

    @Test
    fun `authoritative position beyond known duration marks the session ended`() = runTest {
        loadReady()

        emitTransport(position = 120.0, playing = true)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.PlaybackEnded }
        assertTrue(engine.seekCalls.isEmpty())
        assertFalse(viewModel.uiState.value.isSynced)
        viewModel.onBackground()
    }
}
