package blue.mariner.mariner.party

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.playback.PlaybackEngineEvent
import blue.mariner.mariner.playback.awaitCondition
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PartyLiveLifecycleTest : PartyLiveViewModelFixture() {
    @Test
    fun `late recovery 401 cannot expire a replacement guest account`() = runTest {
        loadReady()
        val recovery = CompletableDeferred<Unit>()
        gateway.partyHandler = {
            withContext(NonCancellable) {
                recovery.await()
                throw MarinerError.Unauthorized()
            }
        }
        engine.emit(PlaybackEngineEvent.Failed(statusCode = 404))
        awaitCondition { gateway.partyRequests.size == 2 }
        val guest = testSession(userId = "guest")
        session.sessionState.value = guest
        viewModel.uiState.awaitState { it.detail == null }
        gateway.partyHandler = {
            samplePartyDetail(
                state = PartyState.Live,
                seats = listOf(samplePartySeat(), samplePartySeat(userId = "guest"))
            )
        }
        viewModel.load("party-1")
        awaitCondition { engine.prepares.size == 2 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }
        recovery.complete(Unit)
        runCurrent()

        assertEquals(0, session.unauthorizedCalls)
        assertEquals(guest, session.sessionState.value)
        assertEquals("guest", viewModel.uiState.value.viewerId)
        assertEquals(PartyLivePhase.Ready, viewModel.uiState.value.phase)
        assertTrue(engine.playing)
    }

    @Test
    fun `background pauses local player keeps membership and foreground resyncs transport`() =
        runTest {
            loadReady()

            viewModel.onBackground()
            assertEquals(1, engine.pauseCalls)
            assertTrue(gateway.leaveRequests.isEmpty())

            val requestsBefore = gateway.partyRequests.size
            gateway.partyHandler = {
                samplePartyDetail(
                    state = PartyState.Live,
                    transport = samplePartyTransport(positionSeconds = 40.0, playing = true)
                )
            }
            viewModel.onForeground()
            viewModel.uiState.awaitState { gateway.partyRequests.size > requestsBefore }
            viewModel.uiState.awaitState { engine.playCalls >= 1 }
            assertTrue(gateway.leaveRequests.isEmpty())
        }

    @Test
    fun `foreground refetch detects lost membership`() = runTest {
        loadReady()

        viewModel.onBackground()
        gateway.partyHandler = {
            samplePartyDetail(
                state = PartyState.Live,
                seats = listOf(samplePartySeat(userId = "user-2", name = "Bob"))
            )
        }
        viewModel.onForeground()
        val failed = viewModel.uiState.awaitState { it.phase is PartyLivePhase.Failed }
        assertEquals(
            context.getString(R.string.party_notAMember),
            (failed.phase as PartyLivePhase.Failed).message
        )
    }

    @Test
    fun `foreground without transport ends the room`() = runTest {
        loadReady()
        viewModel.onBackground()
        gateway.partyHandler = { samplePartyDetail(state = PartyState.Live, transport = null) }
        viewModel.onForeground()
        viewModel.uiState.awaitState { it.phase is PartyLivePhase.Ended }
    }

    @Test
    fun `background during initial load fences room stream and subtitles and foreground reloads`() =
        runTest {
            val firstStarted = CompletableDeferred<Unit>()
            val firstGate = CompletableDeferred<Unit>()
            var partyCalls = 0
            gateway.partyHandler = {
                partyCalls += 1
                if (partyCalls == 1) {
                    firstStarted.complete(Unit)
                    firstGate.await()
                }
                samplePartyDetail(state = PartyState.Live)
            }
            viewModel.load("party-1")
            firstStarted.await()
            viewModel.onBackground()
            firstGate.complete(Unit)
            runCurrent()
            assertEquals(0, gateway.partyEventLastIds.size)
            assertTrue(gateway.subtitleRequests.isEmpty())
            assertTrue(engine.prepares.isEmpty())
            assertTrue(viewModel.uiState.value.chat.messages.isEmpty())

            viewModel.onForeground()
            viewModel.uiState.awaitState { engine.prepares.size == 1 }
            assertEquals(2, partyCalls)
            assertEquals(1, gateway.partyEventLastIds.size)
            assertEquals(1, gateway.subtitleRequests.size)
            viewModel.onBackground()
        }

    @Test
    fun `background during re-mint pauses old player and foreground reattaches`() = runTest {
        val newStatusStarted = CompletableDeferred<Unit>()
        val newStatusGate = CompletableDeferred<Unit>()
        gateway.hlsStatusHandler = { url ->
            if (url.contains("party-session-2")) {
                newStatusStarted.complete(Unit)
                newStatusGate.await()
            }
            200
        }
        loadReady()
        assertTrue(engine.playing)

        emitTransport(
            sessionId = "party-session-2",
            startSeconds = 20.0,
            position = 35.0,
            playing = true
        )
        newStatusStarted.await()
        assertTrue(engine.pauseCalls >= 1)
        assertFalse(engine.playing)
        engine.emit(PlaybackEngineEvent.Ended)
        runCurrent()
        assertEquals(PartyLivePhase.Loading, viewModel.uiState.value.phase)

        viewModel.onBackground()
        assertFalse(engine.playing)
        newStatusGate.complete(Unit)
        runCurrent()
        assertEquals(1, engine.prepares.size)
        gateway.partyHandler = {
            samplePartyDetail(
                state = PartyState.Live,
                transport = samplePartyTransport(
                    positionSeconds = 35.0,
                    session = samplePartySession("party-session-2", startSeconds = 20.0)
                )
            )
        }

        viewModel.onForeground()
        viewModel.uiState.awaitState { engine.prepares.size == 2 }
        assertEquals(2, engine.prepares.size)
        assertTrue(engine.prepares.last().request.source.url.contains("party-session-2"))
        viewModel.onBackground()
    }

    @Test
    fun `engine ready while backgrounded reconciles playback on foreground`() = runTest {
        loadPrepared()
        assertTrue(engine.playing)

        viewModel.onBackground()
        assertFalse(engine.playing)
        engine.emit(PlaybackEngineEvent.Ready)

        viewModel.onForeground()
        viewModel.uiState.awaitState { engine.playCalls >= 1 }
        val ready = viewModel.uiState.awaitState { it.phase == PartyLivePhase.Ready }
        assertTrue(ready.isPlaying)
        assertTrue(engine.playing)
        viewModel.onBackground()
    }

    @Test
    fun `engine ended while backgrounded stays ended across foreground and ignores heartbeats`() =
        runTest {
            loadReady()

            viewModel.onBackground()
            engine.emit(PlaybackEngineEvent.Ended)
            val ended = viewModel.uiState.awaitState { it.phase == PartyLivePhase.PlaybackEnded }
            assertFalse(ended.isPlaying)
            assertFalse(ended.isSynced)

            viewModel.onForeground()
            viewModel.uiState.awaitState { gateway.partyRequests.size >= 2 }
            runCurrent()
            emitTransport(position = 60.0, playing = true)
            viewModel.uiState.awaitState { it.phase == PartyLivePhase.PlaybackEnded }
            assertTrue(engine.seekCalls.isEmpty())
            assertEquals(0, engine.playCalls)
            assertEquals(PartyLivePhase.PlaybackEnded, viewModel.uiState.value.phase)
            viewModel.onBackground()
        }
}
