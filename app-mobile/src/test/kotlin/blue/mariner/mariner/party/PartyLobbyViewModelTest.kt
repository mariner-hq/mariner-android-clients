package blue.mariner.mariner.party

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SseStreamEvent
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PartyLobbyViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `failure without snapshot stays retryable and retry loads detail`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val sleeper = ManualPartySleeper()
        var calls = 0
        gateway.partyHandler = { id ->
            calls += 1
            if (calls == 1) throw MarinerError.Server(500)
            guestDetail(id = id, state = PartyState.Lobby)
        }
        val viewModel = createViewModel(session, gateway, sleeper = sleeper)
        viewModel.load("party-1")
        val failed = viewModel.uiState.awaitState {
            it.presentation == PartyLobbyPresentation.Failed
        }
        assertEquals(context.getString(R.string.errors_requestFailed), failed.errorMessage)
        assertEquals(PartyLobbyPresentation.Failed, failed.presentation)

        viewModel.retry()
        val loaded = viewModel.uiState.awaitState {
            it.presentation == PartyLobbyPresentation.Lobby
        }
        assertNotNull(loaded.detail)
        assertFalse(loaded.ended)
        assertEquals(PartyLobbyPresentation.Lobby, loaded.presentation)
        viewModel.onBackground()
    }

    @Test
    fun `initial 404 is confirmed ended while 401 routes expiry once`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        gateway.partyHandler = { throw MarinerError.Server(404) }
        val gone = createViewModel(session, gateway)
        gone.load("party-1")
        val ended = gone.uiState.awaitState { it.presentation == PartyLobbyPresentation.Ended }
        assertTrue(ended.ended)
        assertEquals(PartyEndReason.ItemCompleted, ended.endedReason)

        val session2 = FakeSessionGateway(testSession())
        val gateway2 = FakePartyGateway()
        gateway2.partyHandler = { throw MarinerError.Unauthorized() }
        val expired = createViewModel(session2, gateway2)
        expired.load("party-1")
        expired.uiState.awaitState { session2.sessionState.value == null }
        assertEquals(1, session2.unauthorizedCalls)
        assertEquals(SessionNotice.SessionExpired, session2.noticeState.value)
    }

    @Test
    fun `guest lobby joins directly and stays in lobby when result is still lobby`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val sleeper = ManualPartySleeper()
        gateway.partyHandler = { guestDetail(id = it, state = PartyState.Lobby) }
        gateway.partyEventsHandler = { suspendedStream() }
        gateway.joinHandler = { id ->
            samplePartyDetail(
                id = id,
                state = PartyState.Lobby,
                createdBy = samplePartyMember(userId = "user-2", name = "Bob"),
                seats = listOf(
                    samplePartySeat(userId = "user-2", name = "Bob"),
                    samplePartySeat(userId = "user-1", name = "Alex")
                )
            )
        }
        val viewModel = createViewModel(session, gateway, sleeper = sleeper)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { it.presentation == PartyLobbyPresentation.Lobby }
        assertFalse(viewModel.uiState.value.isMember)

        viewModel.requestJoin()
        val joined = viewModel.uiState.awaitState { it.isMember && !it.isBusy }
        assertFalse(joined.openLiveRequested)
        assertEquals(listOf("party-1"), gateway.joinRequests)
        assertFalse(joined.showJoinLiveConfirm)
        viewModel.onBackground()
    }

    @Test
    fun `live join error stays open and busy blocks dismissal then opens live`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val sleeper = ManualPartySleeper()
        gateway.partyHandler = { guestDetail(id = it, state = PartyState.Live) }
        val gate = CompletableDeferred<Unit>()
        gateway.joinHandler = { id ->
            gate.await()
            samplePartyDetail(
                id = id,
                state = PartyState.Live,
                createdBy = samplePartyMember(userId = "user-2", name = "Bob"),
                seats = listOf(
                    samplePartySeat(userId = "user-2", name = "Bob"),
                    samplePartySeat(userId = "user-1", name = "Alex")
                )
            )
        }
        val viewModel = createViewModel(session, gateway, sleeper = sleeper)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { it.detail != null }
        viewModel.requestJoin()
        assertTrue(viewModel.uiState.value.showJoinLiveConfirm)

        viewModel.confirmJoinLive()
        assertTrue(viewModel.uiState.value.isBusy)
        viewModel.dismissJoinLiveConfirm()
        assertTrue(viewModel.uiState.value.showJoinLiveConfirm)
        gate.complete(Unit)
        val joined = viewModel.uiState.awaitState { it.openLiveRequested }
        assertFalse(joined.showJoinLiveConfirm)
        assertTrue(joined.isMember)
        assertEquals(1, gateway.joinRequests.size)
        viewModel.onBackground()
    }

    @Test
    fun `live join failure keeps confirmation open with typed error`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val sleeper = ManualPartySleeper()
        gateway.partyHandler = { guestDetail(id = it, state = PartyState.Live) }
        gateway.joinHandler = { throw MarinerError.Server(409, code = "conflict") }
        val viewModel = createViewModel(session, gateway, sleeper = sleeper)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { it.detail != null }
        viewModel.requestJoin()
        viewModel.confirmJoinLive()
        val failed = viewModel.uiState.awaitState { it.actionError != null && !it.isBusy }
        assertTrue(failed.showJoinLiveConfirm)
        assertEquals(context.getString(R.string.party_conflict), failed.actionError)
        viewModel.dismissJoinLiveConfirm()
        assertFalse(viewModel.uiState.value.showJoinLiveConfirm)
        viewModel.onBackground()
    }

    @Test
    fun `ready gate controls start and transitions to live for members`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val sleeper = ManualPartySleeper()
        val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 8)
        gateway.partyEventsHandler = { stream }
        gateway.partyHandler = {
            samplePartyDetail(
                state = PartyState.Lobby,
                seats = listOf(
                    samplePartySeat(userId = "user-1", ready = false),
                    samplePartySeat(userId = "user-2", name = "Bob", ready = false)
                )
            )
        }
        gateway.readyHandler = { id, ready ->
            samplePartyDetail(
                id = id,
                state = PartyState.Lobby,
                seats = listOf(
                    samplePartySeat(userId = "user-1", ready = ready),
                    samplePartySeat(userId = "user-2", name = "Bob", ready = false)
                )
            )
        }
        gateway.startHandler = {
            samplePartyDetail(
                state = PartyState.Live,
                seats = listOf(
                    samplePartySeat(userId = "user-1", ready = true),
                    samplePartySeat(userId = "user-2", name = "Bob", ready = true)
                ),
                transport = samplePartyTransport()
            )
        }
        val viewModel = createViewModel(session, gateway, sleeper = sleeper)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { it.detail != null }

        viewModel.start()
        assertTrue(gateway.startRequests.isEmpty())

        viewModel.toggleReady()
        val ready = viewModel.uiState.awaitState {
            it.detail?.seatFor("user-1")?.ready == true && !it.isBusy
        }
        assertEquals(listOf("party-1" to true), gateway.readyRequests)
        viewModel.start()
        assertTrue(gateway.startRequests.isEmpty())

        stream.tryEmit(SseStreamEvent.Connected(reconnected = false))
        stream.tryEmit(
            roomFrame(
                "party.updated",
                """{"event":"party.updated","state":"lobby","seats":[
                    {"user_id":"user-1","display_name":"Alex","ready":true,"connected":true},
                    {"user_id":"user-2","display_name":"Bob","ready":true,"connected":true}
                ],"transport":null}"""
            )
        )
        viewModel.uiState.awaitState { it.detail?.seats?.all { seat -> seat.ready } == true }

        viewModel.start()
        val live = viewModel.uiState.awaitState { it.openLiveRequested }
        assertEquals(listOf("party-1"), gateway.startRequests)
        assertTrue(live.detail?.isLive == true)
        assertEquals(null, ready.actionError)
        viewModel.onBackground()
    }

    @Test
    fun `member lobby streams without polling while live hub polls without arming sse`() = runTest {
        val session = FakeSessionGateway(testSession())
        val lobbyGateway = FakePartyGateway()
        val lobbySleeper = ManualPartySleeper()
        val lobbyStream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 8)
        lobbyGateway.partyEventsHandler = { lobbyStream }
        lobbyGateway.partyHandler =
            { id -> samplePartyDetail(id = id, state = PartyState.Lobby) }
        val lobbyViewModel = createViewModel(session, lobbyGateway, sleeper = lobbySleeper)
        lobbyViewModel.load("party-1")
        lobbyViewModel.uiState.awaitState { it.isStreaming }
        assertTrue(lobbySleeper.requests.tryReceive().isFailure)

        lobbyStream.tryEmit(SseStreamEvent.Connected(reconnected = false))
        lobbyStream.tryEmit(
            roomFrame(
                "party.ended",
                """{"event":"party.ended","reason":"stream_failed"}"""
            )
        )
        val ended = lobbyViewModel.uiState.awaitState { it.ended }
        assertEquals(PartyEndReason.StreamFailed, ended.endedReason)
        lobbyViewModel.onBackground()

        val liveGateway = FakePartyGateway()
        var streamCalls = 0
        val liveSleeper = ManualPartySleeper()
        liveGateway.partyEventsHandler = {
            streamCalls += 1
            suspendedStream()
        }
        liveGateway.partyHandler = { id -> samplePartyDetail(id = id, state = PartyState.Live) }
        val liveViewModel = createViewModel(session, liveGateway, sleeper = liveSleeper)
        liveViewModel.load("party-1")
        liveViewModel.uiState.awaitState { it.detail?.isLive == true }
        assertEquals(0, streamCalls)
        assertEquals(2_000L, liveSleeper.requests.tryReceive().getOrNull())
        liveSleeper.release()
        liveViewModel.uiState.awaitState { liveGateway.partyRequests.size >= 2 }
        assertTrue(liveViewModel.uiState.value.isMember)
        liveViewModel.onBackground()
    }

    @Test
    fun `full lobby blocks join with typed full error without calling gateway`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val sleeper = ManualPartySleeper()
        val seats = (2..9).map { index ->
            samplePartySeat(userId = "user-$index", name = "User $index")
        }
        gateway.partyHandler = { guestDetailWithSeats(it, seats) }
        val viewModel = createViewModel(session, gateway, sleeper = sleeper)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { it.detail != null }
        viewModel.requestJoin()
        val failed = viewModel.uiState.awaitState { it.actionError != null }
        assertEquals(context.getString(R.string.party_full), failed.actionError)
        assertTrue(gateway.joinRequests.isEmpty())
        viewModel.onBackground()
    }

    @Test
    fun `party invalidation hint refreshes a visible non-streaming lobby`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val sleeper = ManualPartySleeper()
        val invalidations = ViewerInvalidationBus()
        gateway.partyHandler = { id -> samplePartyDetail(id = id, state = PartyState.Live) }
        val viewModel = createViewModel(
            session,
            gateway,
            sleeper = sleeper,
            invalidations = invalidations
        )
        viewModel.load("party-1")
        viewModel.uiState.awaitState { it.detail?.isLive == true }
        val before = gateway.partyRequests.size
        invalidations.signal(setOf(ViewerInvalidationTarget.Parties))
        viewModel.uiState.awaitState { gateway.partyRequests.size > before }
        viewModel.onBackground()
    }

    @Test
    fun `non-member lobby polls every two seconds`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val sleeper = ManualPartySleeper()
        gateway.partyHandler = { guestDetail(id = it, state = PartyState.Lobby) }
        val viewModel = createViewModel(session, gateway, sleeper = sleeper)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { it.presentation == PartyLobbyPresentation.Lobby }
        assertEquals(2_000L, sleeper.requests.tryReceive().getOrNull())
        sleeper.release()
        viewModel.uiState.awaitState { gateway.partyRequests.size >= 2 }
        viewModel.onBackground()
    }

    @Test
    fun `membership loss from stream shows notice stops stream and resumes polling`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val sleeper = ManualPartySleeper()
        val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 8)
        gateway.partyEventsHandler = { stream }
        gateway.partyHandler = { id ->
            samplePartyDetail(
                id = id,
                state = PartyState.Lobby,
                seats = listOf(samplePartySeat(userId = "user-1", ready = false))
            )
        }
        val viewModel = createViewModel(session, gateway, sleeper = sleeper)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { it.isStreaming }
        stream.tryEmit(SseStreamEvent.Connected(reconnected = false))
        stream.tryEmit(
            roomFrame(
                "party.updated",
                """{"event":"party.updated","state":"lobby","seats":[
                    {"user_id":"user-2","display_name":"Bob","ready":false,"connected":true}
                ],"transport":null}"""
            )
        )
        val lost = viewModel.uiState.awaitState { it.membershipLost }
        assertFalse(lost.isMember)
        assertEquals("user-2", lost.detail?.seats?.single()?.userId)
        assertEquals(2_000L, sleeper.requests.tryReceive().getOrNull())
        viewModel.onBackground()
    }

    @Test
    fun `leave stops stream clears state and requests exit while 401 routes expiry`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val sleeper = ManualPartySleeper()
        gateway.partyEventsHandler = { suspendedStream() }
        gateway.partyHandler = { id -> samplePartyDetail(id = id, state = PartyState.Lobby) }
        val viewModel = createViewModel(session, gateway, sleeper = sleeper)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { it.isStreaming }

        viewModel.leave()
        val exited = viewModel.uiState.awaitState { it.exitRequested }
        assertEquals(listOf("party-1"), gateway.leaveRequests)
        assertEquals(null, exited.detail)
        assertFalse(exited.isStreaming)

        val expiredSession = FakeSessionGateway(testSession())
        val expiredGateway = FakePartyGateway()
        expiredGateway.partyEventsHandler = { suspendedStream() }
        expiredGateway.partyHandler = { id -> samplePartyDetail(id = id, state = PartyState.Lobby) }
        expiredGateway.leaveHandler = { throw MarinerError.Unauthorized() }
        val expired =
            createViewModel(expiredSession, expiredGateway, sleeper = ManualPartySleeper())
        expired.load("party-1")
        expired.uiState.awaitState { it.isStreaming }
        expired.leave()
        expired.uiState.awaitState { !it.isBusy }
        assertEquals(1, expiredSession.unauthorizedCalls)
    }

    @Test
    fun `background stops stream and foreground refetches without leaving membership`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val sleeper = ManualPartySleeper()
        var streamCalls = 0
        gateway.partyEventsHandler = {
            streamCalls += 1
            suspendedStream()
        }
        gateway.partyHandler = { id -> samplePartyDetail(id = id, state = PartyState.Lobby) }
        val viewModel = createViewModel(session, gateway, sleeper = sleeper)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { it.isStreaming }
        assertEquals(1, streamCalls)

        viewModel.onBackground()
        assertEquals(1, streamCalls)
        assertTrue(gateway.leaveRequests.isEmpty())
        assertTrue(viewModel.uiState.value.isMember)

        val requestsBefore = gateway.partyRequests.size
        viewModel.onForeground()
        viewModel.uiState.awaitState { gateway.partyRequests.size > requestsBefore }
        viewModel.uiState.awaitState { it.isStreaming }
        assertEquals(2, streamCalls)
        assertTrue(gateway.leaveRequests.isEmpty())
        viewModel.onBackground()
    }

    @Test
    fun `confirm live join shows localized error when room fills before confirm`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val sleeper = ManualPartySleeper()
        gateway.partyHandler = { guestDetail(id = it, state = PartyState.Live) }
        val viewModel = createViewModel(session, gateway, sleeper = sleeper)
        viewModel.load("party-1")
        viewModel.uiState.awaitState { it.detail != null }
        viewModel.requestJoin()
        assertTrue(viewModel.uiState.value.showJoinLiveConfirm)

        val fullSeats = (2..9).map { index ->
            samplePartySeat(userId = "user-$index", name = "User $index")
        }
        gateway.partyHandler = { guestDetailWithSeats(it, fullSeats, state = PartyState.Live) }
        viewModel.onForeground()
        viewModel.uiState.awaitState { it.detail?.seats?.size == 8 }
        assertEquals(0, gateway.joinRequests.size)

        viewModel.confirmJoinLive()
        val failed = viewModel.uiState.awaitState { it.actionError != null && !it.isBusy }
        assertEquals(context.getString(R.string.party_full), failed.actionError)
        assertTrue(failed.showJoinLiveConfirm)
        assertTrue(gateway.joinRequests.isEmpty())
        viewModel.onBackground()
    }

    @Test
    fun `stale foreground detail cannot regress a live room after party live event`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 8)
        gateway.partyEventsHandler = { stream }
        gateway.partyHandler = { samplePartyDetail(state = PartyState.Lobby) }
        val viewModel = createViewModel(session, gateway, sleeper = ManualPartySleeper())
        viewModel.load("party-1")
        viewModel.uiState.awaitState { it.isStreaming }
        stream.tryEmit(SseStreamEvent.Connected(reconnected = false))

        val staleGate = CompletableDeferred<Unit>()
        val requestCountBefore = gateway.partyRequests.size
        gateway.partyHandler = {
            staleGate.await()
            samplePartyDetail(state = PartyState.Lobby)
        }
        viewModel.onForeground()
        viewModel.uiState.awaitState { gateway.partyRequests.size > requestCountBefore }

        stream.tryEmit(
            roomFrame(
                "party.live",
                """{"event":"party.live","transport":{"playing":true,
                    "position_seconds":30.0,"paused_by":null,
                    "session":{"session_id":"session-live","session_start_seconds":10.0,
                    "tier_names":["720p"],"subtitle_track_id":null}}}"""
            )
        )
        viewModel.uiState.awaitState { it.detail?.isLive == true }
        staleGate.complete(Unit)
        runCurrent()
        val state = viewModel.uiState.value
        assertEquals(PartyState.Live, state.detail?.state)
        assertEquals("session-live", state.detail?.transport?.session?.sessionId)
        assertFalse(state.ended)
        viewModel.onBackground()
    }

    @Test
    fun `stale action detail after newer seat and transport event is ignored`() = runTest {
        val session = FakeSessionGateway(testSession())
        val gateway = FakePartyGateway()
        val stream = MutableSharedFlow<SseStreamEvent>(extraBufferCapacity = 8)
        gateway.partyEventsHandler = { stream }
        gateway.partyHandler = { samplePartyDetail(state = PartyState.Lobby) }
        val viewModel = createViewModel(session, gateway, sleeper = ManualPartySleeper())
        viewModel.load("party-1")
        viewModel.uiState.awaitState { it.isStreaming }
        stream.tryEmit(SseStreamEvent.Connected(reconnected = false))

        val readyGate = CompletableDeferred<Unit>()
        gateway.readyHandler = { _, _ ->
            readyGate.await()
            samplePartyDetail(
                state = PartyState.Lobby,
                seats = listOf(samplePartySeat(userId = "user-1", ready = false))
            )
        }
        viewModel.toggleReady()
        viewModel.uiState.awaitState { gateway.readyRequests.size == 1 }
        stream.tryEmit(
            roomFrame(
                "party.updated",
                """{"event":"party.updated","state":"live","seats":[
                    {"user_id":"user-1","display_name":"Alex","ready":true,"connected":true}
                ],"transport":{"playing":true,"position_seconds":44.0,"paused_by":null,
                    "session":{"session_id":"newer-session","session_start_seconds":5.0,
                    "tier_names":["720p"],"subtitle_track_id":null}}}"""
            )
        )
        viewModel.uiState.awaitState {
            it.detail?.transport?.session?.sessionId == "newer-session"
        }
        readyGate.complete(Unit)
        runCurrent()
        val state = viewModel.uiState.value
        assertEquals(PartyState.Live, state.detail?.state)
        assertEquals("newer-session", state.detail?.transport?.session?.sessionId)
        assertEquals(true, state.detail?.seatFor("user-1")?.ready)
        viewModel.onBackground()
    }

    private fun guestDetailWithSeats(
        id: String,
        seats: List<blue.mariner.mariner.core.playback.party.PartySeat>,
        state: PartyState = PartyState.Lobby
    ) = samplePartyDetail(
        id = id,
        state = state,
        createdBy = samplePartyMember(userId = "user-9", name = "Host"),
        seats = seats,
        transport = if (state == PartyState.Live) samplePartyTransport() else null
    )

    private fun guestDetail(id: String, state: PartyState) = samplePartyDetail(
        id = id,
        state = state,
        createdBy = samplePartyMember(userId = "user-2", name = "Bob"),
        seats = listOf(samplePartySeat(userId = "user-2", name = "Bob")),
        transport = if (state == PartyState.Live) samplePartyTransport() else null
    )

    private fun suspendedStream() = flow<SseStreamEvent> {
        emit(SseStreamEvent.Connected(reconnected = false))
        awaitCancellation()
    }

    @Test
    fun `same-user login drops the old lobby action without expiring the new login`() = runTest {
        val session = PartySessionFixture()
        val gateway = FakePartyGateway()
        val late = LatePartyExpiry()
        gateway.leaveHandler = { late.fail() }
        val model = createViewModel(session, gateway, ManualPartySleeper())
        model.load("old")
        model.leave()
        assertEquals(listOf("old"), gateway.leaveRequests)
        session.relogin()
        late.resume()
        assertEquals(0, session.unauthorizedCalls)
        assertEquals("", model.uiState.value.partyId)
        assertNull(model.uiState.value.detail)
        assertFalse(model.uiState.value.isBusy)
        model.onBackground()
    }

    @Test
    fun `lobby expiry carries the original generation to the mutation lock`() = runTest {
        val session = PartySessionFixture()
        val owner = session.currentSignOutFence()
        session.beforeMutation = { session.relogin() }
        val gateway = FakePartyGateway()
        gateway.partyHandler = { throw MarinerError.Unauthorized() }
        val model = createViewModel(session, gateway)
        model.load("old")
        assertEquals(listOf(owner), session.expiries)
        assertEquals(0, session.unauthorizedCalls)
        assertEquals("", model.uiState.value.partyId)
    }

    private fun createViewModel(
        session: SessionGateway,
        gateway: FakePartyGateway,
        sleeper: PartySleeper = FakePartySleeper(),
        invalidations: ViewerInvalidationBus = ViewerInvalidationBus()
    ): PartyLobbyViewModel {
        val viewModel = PartyLobbyViewModel(
            sessionGateway = session,
            partyGateway = gateway,
            partyDiscovery = FakePartyDiscovery(),
            errorMessages = MarinerErrorMessages(context),
            sleeper = sleeper,
            timing = PartyTiming(),
            invalidations = invalidations,
            context = context
        )
        viewModel.onForeground()
        return viewModel
    }
}
