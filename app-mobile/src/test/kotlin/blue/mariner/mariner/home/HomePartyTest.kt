package blue.mariner.mariner.home

import android.content.Context
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.party.FakePartyDiscovery
import blue.mariner.mariner.party.PartyDiscoveryState
import blue.mariner.mariner.party.samplePartySummary
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun `header exposes watch together entry and active room spotlight navigates to lobby`() {
        var parties = 0
        var openedParty: String? = null
        val room = samplePartySummary(state = PartyState.Live, seatCount = 3, creatorName = "Alex")
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(HomeContent(hasLibraries = true)),
                        partySpotlight = room
                    ),
                    onSignOut = {},
                    onRetry = {},
                    onRefresh = {},
                    onOpenParties = { parties += 1 },
                    onOpenParty = { openedParty = it }
                )
            }
        }

        composeRule.onNodeWithContentDescription(context.getString(R.string.party_openParties))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, parties)
        composeRule.onNodeWithText(context.getString(R.string.party_activeRoom)).assertIsDisplayed()
        composeRule.onNodeWithText("Arrival").performClick()
        assertEquals("party-1", openedParty)
        composeRule.onNodeWithText(context.getString(R.string.party_live)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_watchingFormat, 3))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.party_startedByFormat, "Alex"))
            .assertIsDisplayed()
    }

    @Test
    fun `spotlight is hidden when no active room is available`() {
        composeRule.setContent {
            MarinerTheme {
                HomeScreen(
                    state = HomeUiState(
                        displayName = "Alex",
                        state = HomeState.Loaded(HomeContent(hasLibraries = true)),
                        partySpotlight = null
                    ),
                    onSignOut = {},
                    onRetry = {},
                    onRefresh = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.party_activeRoom))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.party_watchTogether))
            .assertIsDisplayed()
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
                invalidations = ViewerInvalidationBus()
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
                    invalidations = invalidations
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
