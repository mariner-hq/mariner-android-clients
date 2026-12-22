package blue.mariner.mariner.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.party.FakePartyDiscovery
import blue.mariner.mariner.party.FakePartyGateway
import blue.mariner.mariner.party.PartyDiscoveryState
import blue.mariner.mariner.party.samplePartyDetail
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomePartyInviteViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `start party invites only when discovery available and hides under active room`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(jsonResponse(200, homeJson()))
                server.start()
                val session = sessionGateway(server)
                val discovery = FakePartyDiscovery(PartyDiscoveryState(hasLoaded = true))
                val viewModel = createViewModel(session, discovery)
                val invited = viewModel.uiState.awaitState {
                    it.state is HomeState.Loaded && it.partyInvite != null
                }
                assertEquals("m1", invited.partyInvite?.itemId)
                assertEquals("Arrival", invited.partyInvite?.title)
                assertEquals(HomeTogetherSource.Featured, invited.partyInvite?.source)
                assertNull(invited.partySpotlight)

                discovery.setState(
                    PartyDiscoveryState(
                        hasLoaded = true,
                        summaries = listOf(
                            blue.mariner.mariner.party.samplePartySummary(
                                id = "room-1",
                                state = blue.mariner.mariner.core.playback.party.PartyState.Live
                            )
                        )
                    )
                )
                val room = viewModel.uiState.awaitState { it.partySpotlight?.id == "room-1" }
                assertNull(room.partyInvite)
            }
        }

    @Test
    fun `failed or unloaded party discovery hides the invitation`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, homeJson()))
            server.enqueue(jsonResponse(200, homeJson()))
            server.start()
            val failed = FakePartyDiscovery(
                PartyDiscoveryState(hasLoaded = true, errorMessage = "failed")
            )
            val failedViewModel = createViewModel(sessionGateway(server), failed)
            val loaded = failedViewModel.uiState.awaitState { it.state is HomeState.Loaded }
            assertNull(loaded.partyInvite)

            val unloadedViewModel = createViewModel(
                sessionGateway(server),
                FakePartyDiscovery(PartyDiscoveryState())
            )
            val unloaded = unloadedViewModel.uiState.awaitState {
                it.state is HomeState.Loaded
            }
            assertNull(unloaded.partyInvite)
        }
    }

    @Test
    fun `start party creates once applies room and exposes lobby id`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, homeJson()))
            server.start()
            val session = sessionGateway(server)
            val discovery = FakePartyDiscovery(PartyDiscoveryState(hasLoaded = true))
            val partyGateway = FakePartyGateway()
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            partyGateway.createHandler = { itemId ->
                started.complete(Unit)
                gate.await()
                samplePartyDetail(id = "party-7", itemId = itemId)
            }
            val viewModel = createViewModel(session, discovery, partyGateway)
            viewModel.uiState.awaitState { it.partyInvite?.itemId == "m1" }

            viewModel.startParty()
            started.await()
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
    }

    @Test
    fun `start party error stays inline and 401 expiry clears session`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, homeJson()))
            server.enqueue(jsonResponse(200, homeJson()))
            server.start()
            val session = sessionGateway(server)
            val discovery = FakePartyDiscovery(PartyDiscoveryState(hasLoaded = true))
            val partyGateway = FakePartyGateway()
            partyGateway.createHandler = { throw MarinerError.Server(500, "raw server prose") }
            val viewModel = createViewModel(session, discovery, partyGateway)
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
    }

    @Test
    fun `stale start response after account switch does not navigate or apply`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, homeJson()))
            server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Other")))
            server.start()
            val session = sessionGateway(server)
            val discovery = FakePartyDiscovery(PartyDiscoveryState(hasLoaded = true))
            val partyGateway = FakePartyGateway()
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            partyGateway.createHandler = { itemId ->
                started.complete(Unit)
                gate.await()
                samplePartyDetail(id = "stale-party", itemId = itemId)
            }
            val viewModel = createViewModel(session, discovery, partyGateway)
            viewModel.uiState.awaitState { it.partyInvite?.itemId == "m1" }
            viewModel.startParty()
            started.await()
            session.sessionState.value = testSession(userId = "user-2", username = "other")
            viewModel.uiState.awaitState { it.state is HomeState.Loaded }
            gate.complete(Unit)
            assertNull(viewModel.uiState.value.openPartyId)
            assertTrue(discovery.applied.isEmpty())
            assertEquals(1, partyGateway.createRequests.size)
        }
    }

    @Test
    fun `invite error clears on home reload and when the invite item changes`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, homeJson()))
            server.enqueue(jsonResponse(200, homeJson()))
            server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Other", featuredId = "m2")))
            server.start()
            val session = sessionGateway(server)
            val discovery = FakePartyDiscovery(PartyDiscoveryState(hasLoaded = true))
            val partyGateway = FakePartyGateway()
            partyGateway.createHandler = { throw MarinerError.Server(500, "raw server prose") }
            val viewModel = createViewModel(session, discovery, partyGateway)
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
    }

    @Test
    fun `busy resets and stale start is fenced when the invite disappears`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, homeJson()))
            server.start()
            val session = sessionGateway(server)
            val discovery = FakePartyDiscovery(PartyDiscoveryState(hasLoaded = true))
            val partyGateway = FakePartyGateway()
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            partyGateway.createHandler = { itemId ->
                started.complete(Unit)
                gate.await()
                samplePartyDetail(id = "stale-party", itemId = itemId)
            }
            val viewModel = createViewModel(session, discovery, partyGateway)
            viewModel.uiState.awaitState { it.partyInvite?.itemId == "m1" }
            viewModel.startParty()
            started.await()
            assertTrue(viewModel.uiState.value.partyInviteBusy)

            discovery.setState(
                PartyDiscoveryState(
                    hasLoaded = true,
                    summaries = listOf(
                        blue.mariner.mariner.party.samplePartySummary(
                            id = "room-1",
                            state = blue.mariner.mariner.core.playback.party.PartyState.Live
                        )
                    )
                )
            )
            val hidden = viewModel.uiState.awaitState {
                it.partyInvite == null && !it.partyInviteBusy
            }
            assertNull(hidden.partyInviteError)
            gate.complete(Unit)
            viewModel.uiState.awaitState { it.state is HomeState.Loaded }
            assertNull(viewModel.uiState.value.openPartyId)
            assertTrue(discovery.applied.isEmpty())
        }
    }

    private fun createViewModel(
        session: FakeSessionGateway,
        discovery: FakePartyDiscovery,
        partyGateway: FakePartyGateway = FakePartyGateway()
    ): HomeViewModel = HomeViewModel(
        sessionGateway = session,
        context = context,
        contentMapper = HomeContentMapper(context),
        errorMessages = MarinerErrorMessages(context),
        partyDiscovery = discovery,
        partyGateway = partyGateway,
        invalidations = ViewerInvalidationBus()
    )

    private fun sessionGateway(server: MockWebServer): FakeSessionGateway {
        val base = server.url("/").toString().trimEnd('/')
        val gateway = FakeSessionGateway(testSession(serverUrl = base))
        gateway.client = MarinerApiClient(
            baseUrl = base,
            credentials = AuthCredentialsProvider {
                AuthCredentials("session-token", "device-token")
            }
        )
        return gateway
    }

    private fun jsonResponse(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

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
