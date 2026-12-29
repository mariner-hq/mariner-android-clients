package blue.mariner.mariner.home

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.party.PartyDiscoveryState
import blue.mariner.mariner.party.samplePartyDetail
import blue.mariner.mariner.party.samplePartySummary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class HomePartyInviteViewModelTest : HomeViewModelFixture() {
    @Before
    fun prepareInvite() {
        server.enqueue(jsonResponse(200, homeJson()))
        discovery.setState(PartyDiscoveryState(hasLoaded = true))
    }

    @Test
    fun `same-user login rejects late party expiry and clears pending navigation`() = runTest {
        server.enqueue(jsonResponse(200, homeJson("Replacement", "m2")))
        val gate = CompletableDeferred<Unit>()
        partyGateway.createHandler = {
            withContext(NonCancellable) { gate.await() }
            throw MarinerError.Unauthorized()
        }
        viewModel.uiState.awaitState { it.partyInvite?.itemId == "m1" }
        viewModel.startParty()
        assertTrue(viewModel.uiState.value.partyInviteBusy)
        session.relogin()
        gate.complete(Unit)
        assertEquals(0, session.unauthorizedCalls)
        val next = viewModel.uiState.awaitState { it.partyInvite?.itemId == "m2" }
        assertFalse(next.partyInviteBusy)
        assertNull(next.openPartyId)
        assertTrue(discovery.applied.isEmpty())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `start party invites only when discovery available and hides under active room`() =
        runTest {
            val invited = viewModel.uiState.awaitState {
                it.state is HomeState.Loaded && it.partyInvite != null
            }
            assertEquals("m1", invited.partyInvite?.itemId)
            assertEquals("Arrival", invited.partyInvite?.title)
            assertEquals(HomeTogetherSource.Featured, invited.partyInvite?.source)
            assertNull(invited.partySpotlight)

            showActiveRoom()
            val room = viewModel.uiState.awaitState { it.partySpotlight?.id == "room-1" }
            assertNull(room.partyInvite)
        }

    @Test
    fun `failed party discovery hides the invitation`() = runTest {
        discovery.setState(PartyDiscoveryState(hasLoaded = true, errorMessage = "failed"))
        val loaded = viewModel.uiState.awaitState { it.state is HomeState.Loaded }
        assertNull(loaded.partyInvite)
    }

    @Test
    fun `unloaded party discovery hides the invitation`() = runTest {
        discovery.setState(PartyDiscoveryState())
        val loaded = viewModel.uiState.awaitState { it.state is HomeState.Loaded }
        assertNull(loaded.partyInvite)
    }

    @Test
    fun `start party creates once applies room and exposes lobby id`() = runTest {
        val gate = startPendingParty()
        assertTrue(viewModel.uiState.value.partyInviteBusy)
        viewModel.startParty()
        assertEquals(1, partyGateway.createRequests.size)
        assertEquals("m1", partyGateway.createRequests.single())
        gate.complete(Unit)
        val done = viewModel.uiState.awaitState { it.openPartyId == "party-7" }
        assertFalse(done.partyInviteBusy)
        assertNull(done.partyInviteError)
        assertEquals("party-7", discovery.applied.single().id)
        viewModel.consumeOpenParty()
        assertNull(viewModel.uiState.value.openPartyId)
    }

    @Test
    fun `start party error stays inline and 401 expiry clears session`() = runTest {
        partyGateway.createHandler = { throw MarinerError.Server(500, "raw server prose") }
        viewModel.uiState.awaitState { it.partyInvite?.itemId == "m1" }
        viewModel.startParty()
        val failed = viewModel.uiState.awaitState { it.partyInviteError != null }
        assertEquals(context.getString(R.string.errors_requestFailed), failed.partyInviteError)
        assertFalse(failed.partyInviteError.orEmpty().contains("raw"))
        assertFalse(failed.partyInviteBusy)
        assertNull(failed.openPartyId)

        partyGateway.createHandler = { throw MarinerError.Unauthorized() }
        viewModel.startParty()
        val expired = viewModel.uiState.awaitState {
            !it.partyInviteBusy && session.unauthorizedCalls == 1
        }
        assertFalse(expired.partyInviteBusy)
        assertEquals(1, session.unauthorizedCalls)
        assertNull(session.session.value)
    }

    @Test
    fun `stale start response after account switch does not navigate or apply`() = runTest {
        server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Other")))
        val gate = startPendingParty()
        switchAccount()
        viewModel.uiState.awaitState { it.state is HomeState.Loaded }
        gate.complete(Unit)
        assertNull(viewModel.uiState.value.openPartyId)
        assertTrue(discovery.applied.isEmpty())
        assertEquals(1, partyGateway.createRequests.size)
    }

    @Test
    fun `invite error clears on home reload and when the invite item changes`() = runTest {
        server.enqueue(jsonResponse(200, homeJson()))
        server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Other", featuredId = "m2")))
        partyGateway.createHandler = { throw MarinerError.Server(500, "raw server prose") }
        viewModel.uiState.awaitState { it.partyInvite?.itemId == "m1" }

        viewModel.startParty()
        val failed = viewModel.uiState.awaitState { it.partyInviteError != null }
        assertEquals(context.getString(R.string.errors_requestFailed), failed.partyInviteError)

        viewModel.refresh()
        val reloaded = viewModel.uiState.awaitState {
            val loaded = it.state as? HomeState.Loaded
            loaded != null && !loaded.isRefreshing && it.partyInviteError == null
        }
        assertEquals("m1", reloaded.partyInvite?.itemId)

        viewModel.startParty()
        viewModel.uiState.awaitState { it.partyInviteError != null }
        viewModel.refresh()
        val changed = viewModel.uiState.awaitState {
            it.partyInvite?.itemId == "m2" && it.partyInviteError == null
        }
        assertEquals("Other", changed.partyInvite?.title)
        assertFalse(changed.partyInviteBusy)
    }

    @Test
    fun `busy resets and stale start is fenced when the invite disappears`() = runTest {
        val gate = startPendingParty()
        assertTrue(viewModel.uiState.value.partyInviteBusy)

        showActiveRoom()
        val hidden = viewModel.uiState.awaitState {
            it.partyInvite == null && !it.partyInviteBusy
        }
        assertNull(hidden.partyInviteError)
        gate.complete(Unit)
        viewModel.uiState.awaitState { it.state is HomeState.Loaded }
        assertNull(viewModel.uiState.value.openPartyId)
        assertTrue(discovery.applied.isEmpty())
    }

    private suspend fun startPendingParty(): CompletableDeferred<Unit> {
        val gate = CompletableDeferred<Unit>()
        partyGateway.createHandler = { itemId ->
            withContext(NonCancellable) { gate.await() }
            samplePartyDetail(id = "party-7", itemId = itemId)
        }
        viewModel.uiState.awaitState { it.partyInvite?.itemId == "m1" }
        viewModel.startParty()
        assertEquals(1, partyGateway.createRequests.size)
        return gate
    }

    private fun showActiveRoom() {
        val room = samplePartySummary(id = "room-1", state = PartyState.Live)
        discovery.setState(PartyDiscoveryState(hasLoaded = true, summaries = listOf(room)))
    }

    private fun homeJson(featuredTitle: String = "Arrival", featuredId: String = "m1"): String =
        """
        {
          "libraries": [{"id":"lib-1","name":"Movies","type":"movie","item_count":1}],
          "featured": [{"kind":"movie","item":{"id":"$featuredId","title":"$featuredTitle","year":2016}}],
          "continue_watching": [],
          "up_next": [],
          "favorites": [],
          "recently_added": []
        }
        """.trimIndent()
}
