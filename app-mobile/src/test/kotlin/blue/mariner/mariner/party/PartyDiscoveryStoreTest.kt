package blue.mariner.mariner.party

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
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
class PartyDiscoveryStoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val errorMessages = MarinerErrorMessages(context)

    private val viewer = FakeSessionGateway(testSession())
    private val gateway = FakePartyGateway()
    private val invalidations = ViewerInvalidationBus()

    @Test
    fun `selects live room over lobby and rejects unknown or blank rows`() {
        val live = samplePartySummary(id = "live-1", state = PartyState.Live)
        val lobby = samplePartySummary(id = "lobby-1", state = PartyState.Lobby)
        val unknown = samplePartySummary(id = "", state = PartyState.Live)
        assertEquals(live, PartyDiscoverySelection.activeRoom(listOf(lobby, live, unknown)))
        assertEquals(lobby, PartyDiscoverySelection.activeRoom(listOf(lobby)))
        assertNull(PartyDiscoverySelection.activeRoom(listOf(unknown)))
        assertNull(PartyDiscoverySelection.activeRoom(emptyList()))
        assertEquals(
            live,
            PartyDiscoverySelection.partyForItem("item-1", listOf(live, lobby))
        )
        assertNull(PartyDiscoverySelection.partyForItem("item", listOf(lobby)))
    }

    @Test
    fun `failed or unloaded snapshots never expose a stale active room`() {
        val summary = samplePartySummary(state = PartyState.Live)
        assertNull(
            PartyDiscoveryState(summaries = listOf(summary), hasLoaded = false).activeRoom
        )
        assertNull(
            PartyDiscoveryState(
                summaries = listOf(summary),
                hasLoaded = true,
                errorMessage = "failed"
            ).activeRoom
        )
        assertNull(
            PartyDiscoveryState(
                summaries = listOf(summary),
                hasLoaded = true,
                authExpired = true
            ).activeRoom
        )
        val loaded = PartyDiscoveryState(summaries = listOf(summary), hasLoaded = true)
        assertEquals(summary, loaded.activeRoom)
        assertEquals(summary, loaded.partyForItem("item-1"))
    }

    @Test
    fun `joins concurrent refreshes into one request and fences account switches`() = runTest {
        val refresh = RefreshGate()
        gateway.listHandler = {
            refresh.pause()
            listOf(samplePartySummary())
        }
        val store = createStore()
        runCurrent()

        val first = launch { store.refresh() }
        runCurrent()
        assertTrue(refresh.started.isCompleted)
        val second = launch { store.refresh() }
        runCurrent()
        assertEquals(1, gateway.listRequests.size)
        refresh.release()
        runCurrent()
        first.join()
        second.join()
        assertTrue(store.state.value.hasLoaded)
        assertEquals(listOf("party-1"), store.state.value.summaries.map { it.id })
        assertEquals(1, gateway.listRequests.size)
    }

    @Test
    fun `sign-out and account switch cancel work and ignore late responses`() = runTest {
        val refresh = RefreshGate()
        gateway.listHandler = {
            refresh.pause()
            listOf(samplePartySummary(id = "old-room", title = "Old"))
        }
        val store = createStore()
        runCurrent()
        val job = launch { store.refresh() }
        runCurrent()
        refresh.started.await()

        viewer.sessionState.value = testSession(userId = "user-2", username = "other")
        runCurrent()
        refresh.release()
        runCurrent()
        job.join()

        assertFalse(store.state.value.hasLoaded)
        assertTrue(store.state.value.summaries.isEmpty())

        gateway.listHandler = { listOf(samplePartySummary(id = "new-room", title = "New")) }
        store.refresh()
        assertTrue(store.state.value.hasLoaded)
        assertEquals(listOf("new-room"), store.state.value.summaries.map { it.id })

        viewer.sessionState.value = null
        runCurrent()
        assertFalse(store.state.value.hasLoaded)
        assertTrue(store.state.value.summaries.isEmpty())
    }

    @Test
    fun `party auth expiry is separate and routed once`() = runTest {
        val session = NonClearingSessionGateway(testSession())
        gateway.listHandler = { throw MarinerError.Unauthorized() }
        val store = createStore(session)
        runCurrent()

        store.refresh()
        val state = store.state.value
        assertTrue(state.authExpired)
        assertEquals(context.getString(R.string.login_sessionExpired), state.errorMessage)
        assertEquals(1, session.unauthorizedCalls)

        store.refresh()
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `hiding Home cancels polling but a shared refresh survives a profile update`() = runTest {
        val gate = RefreshGate()
        val room = samplePartySummary()
        val store = createStore(sleeper = ManualPartySleeper())
        gateway.listHandler = { listOf(room) }
        store.refresh()
        gateway.listHandler = {
            gate.pause()
            emptyList()
        }
        store.onVisible("home")
        store.onForeground()
        runCurrent()
        gate.started.await()
        store.onHidden("home")
        store.onBackground()
        val account = requireNotNull(viewer.session.value)
        viewer.sessionState.value = account.copy(displayName = "Updated")
        runCurrent()
        assertEquals(room, store.state.value.activeRoom)
        assertTrue(store.state.value.isRefreshing)
        store.onVisible("home")
        store.onForeground()
        runCurrent()
        assertEquals(2, gateway.listRequests.size)
        gate.release()
        runCurrent()
        assertTrue(store.state.value.isAvailable)
        assertNull(store.state.value.activeRoom)
    }

    @Test
    fun `cancelled list request ends loading and retains the last confirmed room`() = runTest {
        val store = createStore()
        val room = samplePartySummary()
        gateway.listHandler = { listOf(room) }
        store.refresh()
        gateway.listHandler = { throw CancellationException() }
        store.refresh()
        assertFalse(store.state.value.isRefreshing)
        assertEquals(room, store.state.value.activeRoom)
        gateway.listHandler = { emptyList() }
        store.refresh()
        assertNull(store.state.value.activeRoom)
    }

    @Test
    fun `polls only while visible and foreground with active and idle intervals`() = runTest {
        gateway.listHandler = { listOf(samplePartySummary()) }
        val sleeper = ManualPartySleeper()
        val store = createStore(sleeper = sleeper)
        runCurrent()

        store.onVisible("home")
        runCurrent()
        assertEquals(0, gateway.listRequests.size)
        store.onForeground()
        runCurrent()
        assertEquals(1, gateway.listRequests.size)
        assertEquals(5_000L, sleeper.requests.tryReceive().getOrNull())

        store.onHidden("home")
        runCurrent()
        sleeper.release()
        runCurrent()
        assertEquals(1, gateway.listRequests.size)

        gateway.listHandler = { emptyList() }
        store.onVisible("home")
        runCurrent()
        assertEquals(2, gateway.listRequests.size)
        assertEquals(30_000L, sleeper.requests.tryReceive().getOrNull())

        store.onBackground()
        runCurrent()
        store.onHidden("home")
        runCurrent()
        sleeper.release()
        runCurrent()
        assertEquals(2, gateway.listRequests.size)
    }

    @Test
    fun `viewer hints refresh only a loaded snapshot and foreground refreshes when active`() =
        runTest {
            gateway.listHandler = { listOf(samplePartySummary()) }
            val sleeper = ManualPartySleeper()
            val store = createStore(sleeper = sleeper)
            runCurrent()

            invalidations.signal(setOf(ViewerInvalidationTarget.Parties))
            runCurrent()
            assertEquals(0, gateway.listRequests.size)

            store.refresh()
            assertEquals(1, gateway.listRequests.size)
            invalidations.signal(setOf(ViewerInvalidationTarget.Parties))
            runCurrent()
            assertEquals(2, gateway.listRequests.size)

            store.onVisible("parties")
            store.onForeground()
            runCurrent()
            assertEquals(3, gateway.listRequests.size)
            store.onHidden("parties")
            store.onBackground()
            runCurrent()
            sleeper.release()
            runCurrent()
        }

    @Test
    fun `hints during an active refresh collapse into one trailing refresh`() = runTest {
        val firstRefresh = RefreshGate()
        var calls = 0
        gateway.listHandler = {
            calls += 1
            listOf(samplePartySummary())
        }
        val store = createStore()
        runCurrent()
        store.refresh()
        assertEquals(1, calls)
        assertTrue(store.state.value.hasLoaded)

        gateway.listHandler = {
            calls += 1
            if (calls == 2) firstRefresh.pause()
            listOf(samplePartySummary())
        }
        val refreshJob = launch { store.refresh() }
        runCurrent()
        firstRefresh.started.await()

        repeat(3) { invalidations.signal(setOf(ViewerInvalidationTarget.Parties)) }
        runCurrent()
        assertEquals(2, calls)

        firstRefresh.release()
        runCurrent()
        refreshJob.join()
        assertEquals(3, calls)
        runCurrent()
        assertEquals(3, calls)
    }

    @Test
    fun `same-user login releases refresh waiters and rejects a late discovery 401`() = runTest {
        val session = PartySessionFixture()
        val late = LatePartyExpiry()
        gateway.listHandler = { late.fail() }
        val store = createStore(session)
        val first = launch { store.refresh() }
        val second = launch { store.refresh() }
        runCurrent()
        assertEquals(1, gateway.listRequests.size)
        session.relogin()
        runCurrent()
        val released = first.isCompleted && second.isCompleted
        late.resume()
        runCurrent()
        assertEquals(0, session.unauthorizedCalls)
        assertTrue(released)
        assertEquals(PartyDiscoveryState(), store.state.value)
        gateway.listHandler = { listOf(samplePartySummary(id = "fresh")) }
        store.refresh()
        assertEquals("fresh", store.state.value.activeRoom?.id)
    }

    @Test
    fun `discovery expiry carries its original generation to the mutation lock`() = runTest {
        val session = PartySessionFixture()
        val owner = session.currentSignOutFence()
        session.beforeMutation = { session.relogin() }
        gateway.listHandler = { throw MarinerError.Unauthorized() }
        val store = createStore(session)
        store.refresh()
        runCurrent()
        assertEquals(listOf(owner), session.expiries)
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(PartyDiscoveryState(), store.state.value)
    }

    private class RefreshGate {
        val started = CompletableDeferred<Unit>()
        private val resume = CompletableDeferred<Unit>()

        suspend fun pause() {
            started.complete(Unit)
            resume.await()
        }

        fun release() = resume.complete(Unit)
    }

    private fun TestScope.createStore(
        session: SessionGateway = viewer,
        sleeper: PartySleeper = FakePartySleeper()
    ): PartyDiscoveryStore = PartyDiscoveryStore(
        sessionGateway = session,
        partyGateway = gateway,
        errorMessages = errorMessages,
        invalidations = invalidations,
        sleeper = sleeper,
        timing = PartyTiming(),
        scope = backgroundScope
    )
}

private class NonClearingSessionGateway(initial: Session) : SessionGateway {
    val sessionState = MutableStateFlow<Session?>(initial)
    val noticeState = MutableStateFlow<SessionNotice?>(null)
    override val session: StateFlow<Session?> = sessionState
    override val notice: StateFlow<SessionNotice?> = noticeState
    var unauthorizedCalls = 0
    var client: MarinerApiClient? = null

    override fun authenticatedClient(): MarinerApiClient? = client
    override suspend fun restore() = Unit
    override suspend fun signIn(serverAddress: String, username: String, password: String) = Unit
    override suspend fun signOut() {
        sessionState.value = null
    }

    override suspend fun handleUnauthorized() {
        unauthorizedCalls += 1
        noticeState.value = SessionNotice.SessionExpired
    }

    override suspend fun applyProfile(profile: UserProfile, expectedProfileId: String): Boolean =
        false
}
