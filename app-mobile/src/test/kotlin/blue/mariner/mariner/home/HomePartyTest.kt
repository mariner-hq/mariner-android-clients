package blue.mariner.mariner.home

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.playback.party.PartyState
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.downloads.FakeOfflineDownloadsGateway
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.party.FakePartyDiscovery
import blue.mariner.mariner.party.FakePartyGateway
import blue.mariner.mariner.party.ManualPartySleeper
import blue.mariner.mariner.party.PartyDiscoveryState
import blue.mariner.mariner.party.PartyDiscoveryStore
import blue.mariner.mariner.party.PartyTiming
import blue.mariner.mariner.party.samplePartySummary
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
class HomePartyTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    @Config(qualifiers = "w411dp-h891dp-xhdpi")
    fun `Home retains party geometry across returns until confirmed empty`() {
        mockWebServerUse { server, base ->
            server.enqueue(
                jsonResponse(
                    200,
                    """{"libraries":[{"id":"lib-1","name":"Movies","type":"movie","item_count":1}],
                    "featured":[],"continue_watching":[],"up_next":[],"favorites":[],"recently_added":[]}"""
                )
            )
            val account = testSession(serverUrl = base)
            val session = FakeSessionGateway(account)
            session.client = MarinerApiClient(
                baseUrl = base,
                credentials = AuthCredentialsProvider {
                    AuthCredentials("session-token", "device-token")
                }
            )
            val gateway = FakePartyGateway()
            gateway.listHandler = { listOf(samplePartySummary(state = PartyState.Live)) }
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            val errors = MarinerErrorMessages(context)
            val bus = ViewerInvalidationBus()
            val discovery = PartyDiscoveryStore(
                session,
                gateway,
                errors,
                bus,
                ManualPartySleeper(),
                PartyTiming(),
                scope
            )
            val model = HomeViewModel(
                session,
                context,
                HomeContentMapper(context),
                errors,
                discovery,
                gateway,
                bus,
                { FakeOfflineDownloadsGateway() }
            )
            var visible by mutableStateOf(true)
            val party = composeRule.onNodeWithText(context.getString(R.string.party_activeRoom))
            val libraries = composeRule.onNodeWithText(context.getString(R.string.home_libraries))
            try {
                composeRule.setContent {
                    MarinerTheme {
                        if (visible) HomeRoute(viewModel = model)
                    }
                }
                composeRule.waitUntil(5_000) { model.uiState.value.state is HomeState.Loaded }
                party.assertIsDisplayed()
                val before = libraries.fetchSemanticsNode().boundsInRoot
                visible = false
                composeRule.waitForIdle()
                val response = CompletableDeferred<Unit>()
                gateway.listHandler = {
                    response.await()
                    emptyList()
                }
                for (profile in listOf(account, account.copy(displayName = "Updated"))) {
                    session.sessionState.value = profile
                    visible = true
                    composeRule.waitForIdle()
                    assertTrue(discovery.state.value.isRefreshing)
                    assertEquals(before, libraries.fetchSemanticsNode().boundsInRoot)
                    party.assertIsDisplayed()
                    visible = false
                    composeRule.waitForIdle()
                }
                response.complete(Unit)
                visible = true
                party.assertDoesNotExist()
                assertTrue(libraries.fetchSemanticsNode().boundsInRoot.top < before.top)
                assertEquals(1, server.requestCount)
            } finally {
                model.viewModelScope.cancel()
                scope.cancel()
            }
        }
    }

    @Test
    fun `active room spotlight navigates to lobby without Home More sheet`() {
        var openedParty: String? = null
        val room = samplePartySummary(state = PartyState.Live, seatCount = 3, creatorName = "Alex")
        composeRule.setHome(
            state = loadedHome(HomeContent(hasLibraries = true)).copy(
                partySpotlight = room
            ),
            onOpenParty = { openedParty = it }
        )

        composeRule.onNodeWithText(context.getString(R.string.party_watchTogether))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.party_activeRoom)).assertIsDisplayed()
        composeRule.onNodeWithText("Arrival").performClick()
        assertEquals("party-1", openedParty)
        openedParty = null
        composeRule.onNodeWithText(context.getString(R.string.detail_open))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals("party-1", openedParty)
        composeRule.onNodeWithText(context.getString(R.string.party_live)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_watchingFormat, 3))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_startedByFormat, "Alex"))
            .assertIsDisplayed()
    }

    @Test
    fun `spotlight is hidden when no active room is available`() {
        composeRule.setHome(
            state = loadedHome(HomeContent(hasLibraries = true)).copy(
                partySpotlight = null
            )
        )
        composeRule.onNodeWithText(context.getString(R.string.party_activeRoom))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.party_watchTogether))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()
    }

    @Test
    fun `view model exposes discovery spotlight and delegates visibility and foreground`() =
        runTest {
            val discovery = FakePartyDiscovery(
                PartyDiscoveryState(
                    summaries = listOf(samplePartySummary(state = PartyState.Live)),
                    hasLoaded = true
                )
            )
            // No authenticated client is needed; the home error state is fine here.
            val session = FakeSessionGateway(testSession())
            val viewModel = HomeViewModel(
                sessionGateway = session,
                context = context,
                contentMapper = HomeContentMapper(context),
                errorMessages = MarinerErrorMessages(context),
                partyDiscovery = discovery,
                partyGateway = blue.mariner.mariner.party.FakePartyGateway(),
                invalidations = ViewerInvalidationBus(),
                downloads = { FakeOfflineDownloadsGateway() }
            )
            val spotlit = viewModel.uiState.awaitState { it.partySpotlight != null }
            assertEquals("party-1", spotlit.partySpotlight?.id)

            discovery.setState(
                PartyDiscoveryState(
                    summaries = listOf(samplePartySummary(state = PartyState.Live)),
                    hasLoaded = true,
                    errorMessage = "failed"
                )
            )
            val hidden = viewModel.uiState.awaitState { it.partySpotlight == null }
            assertNull(hidden.partySpotlight)

            viewModel.onVisible()
            viewModel.onForeground()
            assertEquals(listOf("home"), discovery.visibleOwners)
            assertEquals(1, discovery.foregroundCalls)
            viewModel.onHidden()
            viewModel.onBackground()
            assertEquals(1, discovery.backgroundCalls)
            assertEquals(emptyList<String>(), discovery.visibleOwners)
        }

    @Test
    fun `party invitation shows title context busy and error and starts once`() {
        var starts = 0
        val invite = HomeTogetherInvite(
            itemId = "movie-1",
            title = "Arrival",
            subtitle = "2016",
            source = HomeTogetherSource.Featured
        )
        composeRule.setHome(
            state = loadedHome(HomeContent(hasLibraries = true)).copy(
                partyInvite = invite,
                partyInviteError = context.getString(R.string.errors_requestFailed)
            ),
            onStartParty = { starts += 1 }
        )
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.home_featured) + ", " + "2016"
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.errors_requestFailed))
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
            )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_startPartyFor, "Arrival")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
            )
            .performClick()
        assertEquals(1, starts)
    }

    @Test
    fun `invite matching leading hides context and keeps action error and busy`() {
        var starts = 0
        val item = HomeCard(
            id = "episode-1",
            title = "Episode One: The Long Crossing",
            subtitle = "Harbor Lights",
            progress = 0.5f,
            destination = HomeCardDestination.Item,
            canStartParty = true
        )
        val invite = HomeTogetherInvite(
            itemId = item.id,
            title = item.title,
            subtitle = item.subtitle,
            source = HomeTogetherSource.ContinueWatching
        )
        val contextText = context.getString(R.string.home_continueWatching) +
            context.getString(R.string.common_listSeparator) + "Harbor Lights"
        var busy by mutableStateOf(false)
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(HomeContent(continueWatching = listOf(item))),
                        partyInvite = invite,
                        partyInviteBusy = busy,
                        partyInviteError = context.getString(R.string.errors_requestFailed)
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onStartParty = { starts += 1 }
                )
            }
        }
        composeRule.onNodeWithText(contextText).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.errors_requestFailed))
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
            )
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_startPartyFor, item.title)
        ).assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, starts)
        busy = true
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_startingPartyFor, item.title)
        ).assertIsNotEnabled()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.StateDescription,
                    context.getString(R.string.party_startingParty)
                )
            )
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
            )
        composeRule.onNodeWithText(contextText).assertDoesNotExist()
    }

    @Test
    fun `busy invitation disables start and active room spotlight wins`() {
        val invite = HomeTogetherInvite(
            itemId = "movie-1",
            title = "Arrival",
            source = HomeTogetherSource.ContinueWatching
        )
        var showRoom by mutableStateOf(false)
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(HomeContent(hasLibraries = true)),
                        partySpotlight = if (showRoom) {
                            samplePartySummary(state = PartyState.Lobby)
                        } else {
                            null
                        },
                        partyInvite = if (showRoom) null else invite,
                        partyInviteBusy = !showRoom
                    ),
                    onRetry = {},
                    onRefresh = {},
                    onStartParty = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_startingPartyFor, "Arrival")
        ).assertIsNotEnabled()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.StateDescription,
                    context.getString(R.string.party_startingParty)
                )
            )
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite
                )
            )
        composeRule.onNodeWithText(context.getString(R.string.party_startingParty))
            .assertIsDisplayed()
        showRoom = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.party_activeRoom))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_startPartyFor, "Arrival")
        ).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.8f)
    fun `arabic rtl large font keeps the home invite card reachable and announced`() {
        var starts = 0
        val invite = HomeTogetherInvite(
            itemId = "movie-1",
            title = "Arrival",
            subtitle = "2016",
            source = HomeTogetherSource.ContinueWatching
        )
        composeRule.setHome(
            state = loadedHome(HomeContent(hasLibraries = true)).copy(
                partyInvite = invite,
                partyInviteError = context.getString(R.string.errors_requestFailed)
            ),
            onStartParty = { starts += 1 }
        )
        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.errors_requestFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.party_startPartyFor, "Arrival")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, starts)
        composeRule.onNodeWithText("Start party").assertDoesNotExist()
    }

    @Test
    fun `starting party from home route navigates to the created lobby`() {
        mockWebServerUse { server, base ->
            server.enqueue(
                jsonResponse(
                    200,
                    """{"libraries":[{"id":"lib-1","name":"Movies","type":"movie","item_count":1}],
                    "featured":[{"kind":"movie","item":{"id":"m1","title":"Arrival"}}],
                    "continue_watching":[],"up_next":[],"favorites":[],"recently_added":[]}"""
                )
            )
            val session = FakeSessionGateway(testSession(serverUrl = base))
            session.client = MarinerApiClient(
                baseUrl = base,
                credentials = AuthCredentialsProvider {
                    AuthCredentials("session-token", "device-token")
                }
            )
            val discovery = FakePartyDiscovery(PartyDiscoveryState(hasLoaded = true))
            val partyGateway = FakePartyGateway()
            partyGateway.createHandler = { itemId ->
                blue.mariner.mariner.party.samplePartyDetail(id = "party-42", itemId = itemId)
            }
            val viewModel = HomeViewModel(
                sessionGateway = session,
                context = context,
                contentMapper = HomeContentMapper(context),
                errorMessages = MarinerErrorMessages(context),
                partyDiscovery = discovery,
                partyGateway = partyGateway,
                invalidations = ViewerInvalidationBus(),
                downloads = { FakeOfflineDownloadsGateway() }
            )
            var openedParty: String? = null
            composeRule.setContent {
                MarinerTheme {
                    HomeRoute(
                        onOpenParty = { openedParty = it },
                        viewModel = viewModel
                    )
                }
            }
            composeRule.waitUntil(5_000) {
                viewModel.uiState.value.partyInvite?.itemId == "m1"
            }
            composeRule.onNodeWithContentDescription(
                context.getString(R.string.party_startPartyFor, "Arrival")
            ).performClick()
            composeRule.waitUntil(5_000) { openedParty != null }
            assertEquals("party-42", openedParty)
            assertNull(viewModel.uiState.value.openPartyId)
            assertEquals("m1", partyGateway.createRequests.single())
        }
    }

    private fun mockWebServerUse(block: (MockWebServer, String) -> Unit) {
        MockWebServer().use { server ->
            server.start()
            block(server, server.url("/").toString().trimEnd('/'))
        }
    }

    @Test
    fun `viewer invalidation refreshes home only when visible and foreground and loaded`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(jsonResponse(200, "{}"))
                server.start()
                val base = server.url("/").toString().trimEnd('/')
                val session = FakeSessionGateway(testSession(serverUrl = base))
                session.client = MarinerApiClient(
                    baseUrl = base,
                    credentials = AuthCredentialsProvider {
                        AuthCredentials("session-token", "device-token")
                    }
                )
                val invalidations = ViewerInvalidationBus()
                val viewModel = HomeViewModel(
                    sessionGateway = session,
                    context = context,
                    contentMapper = HomeContentMapper(context),
                    errorMessages = MarinerErrorMessages(context),
                    partyDiscovery = FakePartyDiscovery(),
                    partyGateway = blue.mariner.mariner.party.FakePartyGateway(),
                    invalidations = invalidations,
                    downloads = { FakeOfflineDownloadsGateway() }
                )
                viewModel.uiState.awaitState { it.state is HomeState.Loaded }
                viewModel.onVisible()
                viewModel.onForeground()
                assertEquals(1, server.requestCount)

                server.enqueue(jsonResponse(200, "{}"))
                invalidations.signal(setOf(ViewerInvalidationTarget.Home))
                viewModel.uiState.awaitState { server.requestCount >= 2 }
                assertEquals(2, server.requestCount)

                viewModel.onHidden()
                invalidations.signal(setOf(ViewerInvalidationTarget.Home))
                viewModel.onVisible()
                viewModel.onBackground()
                invalidations.signal(setOf(ViewerInvalidationTarget.Home))
                assertEquals(2, server.requestCount)
            }
        }

    private fun jsonResponse(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()
}
