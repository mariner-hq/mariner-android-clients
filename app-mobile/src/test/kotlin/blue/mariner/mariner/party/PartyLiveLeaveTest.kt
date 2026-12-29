package blue.mariner.mariner.party

import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.playback.PlaybackEngineEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PartyLiveLeaveTest : PartyLiveViewModelFixture() {
    @Test
    fun `leave dispatches once and tears down playback`() = runTest {
        loadReady()

        viewModel.leaveAndClose()
        val closed = viewModel.uiState.awaitState { it.isClosed }
        assertTrue(closed.isClosed)
        assertEquals(listOf("party-1"), gateway.leaveRequests)
        assertTrue(engine.releaseCount >= 1)
    }

    @Test
    fun `close without a terminal reason does not leave`() = runTest {
        loadPrepared()
        viewModel.closeAfterEnd()
        viewModel.uiState.awaitState { it.isClosed }
        assertTrue(gateway.leaveRequests.isEmpty())
    }

    @Test
    fun `leave survives ViewModelStore clear while request is pending`() = runTest {
        val leaveGate = CompletableDeferred<Unit>()
        val leaveFinished = CompletableDeferred<Unit>()
        gateway.leaveHandler = {
            leaveGate.await()
            leaveFinished.complete(Unit)
        }
        loadPrepared()

        viewModel.leaveAndClose()
        val closed = viewModel.uiState.awaitState { it.isClosed }
        assertTrue(closed.isClosed)
        assertEquals(listOf("party-1"), gateway.leaveRequests)
        assertFalse(leaveFinished.isCompleted)

        viewModelStore.clear()
        leaveGate.complete(Unit)
        leaveFinished.await()
        assertTrue(leaveFinished.isCompleted)
    }

    @Test
    fun `background keeps membership and retryable failure leaves on close`() = runTest {
        loadReady()

        viewModel.onBackground()
        assertTrue(gateway.leaveRequests.isEmpty())
        viewModel.onForeground()
        viewModel.uiState.awaitState { engine.playCalls >= 1 }
        engine.emit(PlaybackEngineEvent.Failed(statusCode = 500))
        viewModel.uiState.awaitState { it.phase is PartyLivePhase.Failed }
        viewModel.closeAfterEnd()
        viewModel.uiState.awaitState { it.isClosed }
        assertEquals(listOf("party-1"), gateway.leaveRequests)
    }

    @Test
    fun `closing a room ended by the server does not leave`() = runTest {
        loadReady()
        stream.tryEmit(
            roomFrame("party.ended", """{"event":"party.ended","reason":"stream_failed"}""")
        )
        viewModel.uiState.awaitState { it.phase is PartyLivePhase.Ended }
        viewModel.closeAfterEnd()
        viewModel.uiState.awaitState { it.isClosed }
        assertTrue(gateway.leaveRequests.isEmpty())
    }
}
