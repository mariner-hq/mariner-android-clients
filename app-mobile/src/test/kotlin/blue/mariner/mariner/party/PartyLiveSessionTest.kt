package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PartyLiveSessionTest : PartyLiveViewModelFixture() {
    @Test
    fun `queued leave skips the replacement login and still finishes once`() = runTest {
        var finishes = 0
        val dispatcher = PartyLeaveDispatcher(gateway, session, backgroundScope)
        dispatcher.leave("party-1") { finishes += 1 }
        session.relogin()
        runCurrent()
        assertTrue(gateway.leaveRequests.isEmpty())
        assertEquals(1, finishes)
    }

    @Test
    fun `detached leave cannot expire a same-user login after the player is cleared`() = runTest {
        val late = LatePartyExpiry()
        gateway.leaveHandler = { late.fail() }
        loadPrepared()
        viewModel.leaveAndClose()
        viewModelStore.clear()
        session.relogin()
        late.resume()
        assertEquals(listOf("party-1"), gateway.leaveRequests)
        assertEquals(0, session.unauthorizedCalls)
    }

    @Test
    fun `cancelling leave at expiry finishes once without clearing credentials`() = runTest {
        var finishes = 0
        val owner = session.currentSignOutFence()
        session.beforeMutation = { awaitCancellation() }
        gateway.leaveHandler = { throw MarinerError.Unauthorized() }
        val dispatcher = PartyLeaveDispatcher(gateway, session, backgroundScope)
        dispatcher.leave("party-1") { finishes += 1 }
        runCurrent()
        assertEquals(listOf(owner), session.expiries)
        backgroundScope.cancel()
        runCurrent()
        assertEquals(1, finishes)
        assertEquals(owner, session.currentSignOutFence())
        assertEquals(0, session.unauthorizedCalls)
    }

    @Test
    fun `leave expiry carries the original generation to the mutation lock`() = runTest {
        val owner = session.currentSignOutFence()
        session.beforeMutation = { session.relogin() }
        gateway.leaveHandler = { throw MarinerError.Unauthorized() }
        loadPrepared()
        viewModel.leaveAndClose()
        assertEquals(listOf(owner), session.expiries)
        assertEquals(0, session.unauthorizedCalls)
    }

    @Test
    fun `live control expiry carries the original generation to the mutation lock`() = runTest {
        val owner = session.currentSignOutFence()
        session.beforeMutation = { session.relogin() }
        gateway.controlHandler = { _, _ -> throw MarinerError.Unauthorized() }
        loadReady()
        viewModel.togglePlayback()
        assertEquals(listOf(owner), session.expiries)
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(PartyLiveUiState(), viewModel.uiState.value)
    }

    @Test
    fun `same-user login during player recovery drops the late 401 and releases playback`() =
        runTest {
            val late = LatePartyExpiry()
            loadReady()
            gateway.partyHandler = { late.fail() }
            engine.emit(PlaybackEngineEvent.Failed(statusCode = 404))
            assertEquals(2, gateway.partyRequests.size)
            session.relogin()
            late.resume()
            assertEquals(0, session.unauthorizedCalls)
            assertEquals(PartyLiveUiState(), viewModel.uiState.value)
            assertTrue(engine.releaseCount >= 1)
        }
}
