package blue.mariner.mariner.party

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SseStreamEvent
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.playback.awaitCondition
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PartyLiveRecoveryTest : PartyLiveViewModelFixture() {
    @Test
    fun `control conflict during reconnect recovers a missed pause`() =
        checkControlRecovery(MarinerError.Server(409))

    @Test
    fun `network failure during reconnect recovers a missed pause`() =
        checkControlRecovery(MarinerError.Network(java.io.IOException("offline")))

    private fun checkControlRecovery(error: MarinerError) = runTest {
        val backoff = ManualPartySleeper()
        sleeper = backoff
        loadReady()
        val stale = CompletableDeferred<PartyDetail>()
        var reads = 0
        gateway.partyHandler = {
            when (++reads) {
                1 -> withContext(NonCancellable) { stale.await() }
                2 -> throw MarinerError.Server(503)
                else -> samplePartyDetail(
                    state = PartyState.Live,
                    transport = samplePartyTransport(false)
                )
            }
        }
        gateway.controlHandler = { _, _ -> throw error }
        stream.emit(SseStreamEvent.Connected(false))
        testScheduler.runCurrent()
        assertEquals(1, reads)
        viewModel.togglePlayback()
        stale.complete(samplePartyDetail(state = PartyState.Live))
        testScheduler.runCurrent()
        assertEquals(2, reads)
        assertTrue(engine.playing)
        assertEquals(1000L, backoff.requests.receive())
        backoff.release()
        testScheduler.runCurrent()
        assertEquals(3, reads)
        assertEquals(false, viewModel.uiState.value.detail?.transport?.playing)
        assertEquals(1, engine.pauseCalls)
        assertEquals(1, gateway.controlRequests.size)
        assertEquals(1, gateway.partyEventLastIds.size)
    }

    @Test
    fun `late control failure cannot restart recovery after room ends`() = runTest {
        loadReady()
        stream.emit(SseStreamEvent.Connected(false))
        testScheduler.runCurrent()
        assertEquals(2, gateway.partyRequests.size)
        val control = CompletableDeferred<Unit>()
        gateway.controlHandler = { _, _ -> control.await() }
        viewModel.togglePlayback()
        testScheduler.runCurrent()
        assertTrue(viewModel.uiState.value.controlPending)
        emitStreamFailure()
        control.completeExceptionally(MarinerError.Server(409))
        testScheduler.runCurrent()
        assertEquals(2, gateway.partyRequests.size)
        assertTrue(viewModel.uiState.value.phase is PartyLivePhase.Ended)
    }

    @Test
    fun `quiet room retries failed open snapshot and pauses without reconnecting`() = runTest {
        loadReady()
        var reads = 0
        gateway.partyHandler = {
            if (++reads == 1) throw MarinerError.Server(503)
            samplePartyDetail(state = PartyState.Live, transport = samplePartyTransport(false))
        }
        stream.emit(SseStreamEvent.Connected(false))
        testScheduler.runCurrent()
        assertEquals(false, viewModel.uiState.value.detail?.transport?.playing)
        assertEquals(1, engine.pauseCalls)
        assertEquals(2, reads)
        assertEquals(1, gateway.partyEventLastIds.size)
    }

    @Test
    fun `open snapshot cannot revoke membership or resume after newer pause`() = runTest {
        loadReady()
        val response = CompletableDeferred<PartyDetail>()
        gateway.partyHandler = { response.await() }
        stream.emit(SseStreamEvent.Connected(false))
        testScheduler.runCurrent()
        assertEquals(2, gateway.partyRequests.size)
        emitTransport(position = 45.0, playing = false)
        testScheduler.runCurrent()
        response.complete(liveRoomWithoutViewer())
        testScheduler.runCurrent()
        assertEquals(PartyLivePhase.Ready, viewModel.uiState.value.phase)
        assertEquals(false, viewModel.uiState.value.detail?.transport?.playing)
    }

    @Test
    fun `background cancels open recovery even when the response arrives late`() = runTest {
        loadReady()
        val response = CompletableDeferred<PartyDetail>()
        gateway.partyHandler = { withContext(NonCancellable) { response.await() } }
        stream.emit(SseStreamEvent.Connected(false))
        testScheduler.runCurrent()
        assertEquals(2, gateway.partyRequests.size)
        viewModel.onBackground()
        response.complete(liveRoomWithoutViewer())
        testScheduler.runCurrent()
        assertEquals(PartyLivePhase.Ready, viewModel.uiState.value.phase)
        assertTrue(viewModel.viewerIsMember())
    }

    @Test
    fun `background cancels a pending open retry`() = runTest {
        val backoff = ManualPartySleeper()
        sleeper = backoff
        loadReady()
        gateway.partyHandler = { throw MarinerError.Server(503) }
        stream.emit(SseStreamEvent.Connected(false))
        assertEquals(1000L, backoff.requests.receive())
        viewModel.onBackground()
        backoff.release()
        testScheduler.runCurrent()
        assertEquals(2, gateway.partyRequests.size)
    }

    @Test
    fun `exhausted open recovery offers manual retry without polling`() = runTest {
        loadReady()
        val delays = (sleeper as FakePartySleeper).sleeps
        delays.clear()
        gateway.partyHandler = { throw MarinerError.Server(503) }
        stream.emit(SseStreamEvent.Connected(false))
        testScheduler.runCurrent()
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L), delays)
        assertEquals(6, gateway.partyRequests.size)
        assertTrue((viewModel.uiState.value.phase as PartyLivePhase.Failed).canRetry)
        gateway.partyHandler = { samplePartyDetail(state = PartyState.Live) }
        viewModel.retry()
        testScheduler.runCurrent()
        assertEquals(2, gateway.partyEventLastIds.size)
        emitReadyAndAwaitPlayback()
    }

    @Test
    fun `room ended event shows stream failure`() = runTest {
        loadReady()
        val endedState = emitStreamFailure()
        assertEquals(
            PartyEndReason.StreamFailed,
            (endedState.phase as PartyLivePhase.Ended).reason
        )
    }

    @Test
    fun `room update without viewer seat reports access lost`() = runTest {
        loadReady()
        stream.tryEmit(
            roomFrame(
                "party.updated",
                """{"event":"party.updated","state":"live","seats":[
                    {"user_id":"user-2","display_name":"Bob","ready":false,"connected":true}
                ],"transport":null}"""
            )
        )
        val lostState = viewModel.uiState.awaitState { it.phase is PartyLivePhase.Failed }
        assertEquals(
            context.getString(R.string.party_notAMember),
            (lostState.phase as PartyLivePhase.Failed).message
        )
    }

    @Test
    fun `room removed during stream reconnect ends playback`() = runTest {
        onRefetch { throw MarinerError.Server(404) }
        gateway.partyEventsHandler = { flow { throw MarinerError.Server(404) } }
        viewModel.load("party-1")
        val removedState = viewModel.uiState.awaitState { it.phase is PartyLivePhase.Ended }
        assertEquals(
            PartyEndReason.ItemCompleted,
            (removedState.phase as PartyLivePhase.Ended).reason
        )
    }

    @Test
    fun `engine failure shows a localized error`() = runTest {
        loadReady()
        engine.emit(PlaybackEngineEvent.Failed(statusCode = 500))
        val failed = viewModel.uiState.awaitState { it.phase is PartyLivePhase.Failed }
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            (failed.phase as PartyLivePhase.Failed).message
        )
    }

    @Test
    fun `engine ended does not auto play another item`() = runTest {
        loadReady()
        engine.emit(PlaybackEngineEvent.Ended)
        val ended = viewModel.uiState.awaitState { it.phase is PartyLivePhase.PlaybackEnded }
        assertEquals(1, engine.prepares.size)
        assertEquals(PartyLivePhase.PlaybackEnded, ended.phase)
    }

    @Test
    fun `unauthorized engine failure expires the session`() = runTest {
        loadReady()
        engine.emit(PlaybackEngineEvent.Failed(unauthorized = true))
        viewModel.uiState.awaitState { session.sessionState.value == null }
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `engine 404 while live resyncs re-mints and reattaches the fresh transport session`() =
        runTest {
            val initial = samplePartyDetail(
                state = PartyState.Live,
                transport = samplePartyTransport(session = samplePartySession("s-1"))
            )
            onRefetch(initial) {
                samplePartyDetail(
                    state = PartyState.Live,
                    transport = samplePartyTransport(
                        positionSeconds = 30.0,
                        session = samplePartySession("s-2", startSeconds = 20.0)
                    )
                )
            }
            loadReady()
            val streamStarts = gateway.partyEventLastIds.size

            engine.emit(PlaybackEngineEvent.Failed(statusCode = 404))
            viewModel.uiState.awaitState { engine.prepares.size == 2 }
            assertEquals(streamStarts, gateway.partyEventLastIds.size)
            assertTrue(
                engine.prepares.last().request.source.url.contains("s-2/master.m3u8")
            )
            val ready = emitReadyAndAwaitPlayback()
            assertEquals("s-2", ready.detail?.transport?.session?.sessionId)
            assertTrue(gateway.leaveRequests.isEmpty())
            viewModel.onBackground()
        }

    @Test
    fun `engine 404 with gone detail resync ends the party`() = runTest {
        onRefetch { throw MarinerError.Server(404, code = "not_found") }
        loadReady()

        engine.emit(PlaybackEngineEvent.Failed(statusCode = 404))
        val ended = viewModel.uiState.awaitState { it.phase is PartyLivePhase.Ended }
        assertEquals(
            PartyEndReason.ItemCompleted,
            (ended.phase as PartyLivePhase.Ended).reason
        )
        viewModel.onBackground()
    }

    @Test
    fun `non-404 playback failure offers retry and retry reloads and plays again`() = runTest {
        loadReady()

        engine.emit(PlaybackEngineEvent.Failed(statusCode = 500))
        val failed = viewModel.uiState.awaitState { it.phase is PartyLivePhase.Failed }
        val phase = failed.phase as PartyLivePhase.Failed
        assertTrue(phase.canRetry)
        assertEquals(context.getString(R.string.errors_requestFailed), phase.message)

        viewModel.retry()
        viewModel.uiState.awaitState { engine.prepares.size == 2 }
        emitReadyAndAwaitPlayback()
        assertEquals(2, engine.prepares.size)
        viewModel.onBackground()
    }

    @Test
    fun `new transport wins over a late recovery snapshot without transport`() = runTest {
        loadReady()

        val recovery = CompletableDeferred<Unit>()
        gateway.partyHandler = {
            recovery.await()
            samplePartyDetail(state = PartyState.Live, transport = null)
        }
        engine.emit(PlaybackEngineEvent.Failed(statusCode = 404))
        awaitCondition { gateway.partyRequests.size == 2 }
        emitTransport(position = 45.0, playing = true, sessionId = "new")
        awaitCondition { engine.prepares.size == 2 }
        emitReadyAndAwaitPlayback()
        recovery.complete(Unit)
        testScheduler.runCurrent()

        assertEquals(PartyLivePhase.Ready, viewModel.uiState.value.phase)
        assertEquals("new", viewModel.uiState.value.detail?.transport?.session?.sessionId)
        assertTrue(engine.playing)
    }

    private fun onRefetch(
        initial: PartyDetail = samplePartyDetail(state = PartyState.Live),
        response: () -> PartyDetail
    ) {
        var calls = 0
        gateway.partyHandler = { if (++calls == 1) initial else response() }
    }
}
