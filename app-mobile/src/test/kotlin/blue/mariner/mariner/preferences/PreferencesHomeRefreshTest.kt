package blue.mariner.mariner.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.account.FakeAccountGateway
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.PreferenceAppliedResponse
import blue.mariner.mariner.core.api.PreferenceValueResponse
import blue.mariner.mariner.core.api.PreferencesResponse
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.home.HomeContentMapper
import blue.mariner.mariner.home.HomeState
import blue.mariner.mariner.home.HomeViewModel
import blue.mariner.mariner.party.FakePartyDiscovery
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PreferencesHomeRefreshTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After
    fun tearDownScope() {
        scope.cancel()
    }

    @Test
    fun `confirmed interface language change refreshes hidden home metadata when visible`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(jsonResponse(200, homeJson("Arrival")))
                server.enqueue(jsonResponse(200, homeJson("Arrivée")))
                server.start()
                val session = FakeSessionGateway()
                session.sessionState.value = testSession(serverUrl = serverAddress(server))
                session.client = MarinerApiClient(
                    baseUrl = serverAddress(server),
                    credentials = AuthCredentialsProvider {
                        AuthCredentials("session-token", "device-token")
                    }
                )
                val accountGateway = FakeAccountGateway()
                accountGateway.preferencesHandler = {
                    PreferencesResponse(
                        listOf(
                            PreferenceValueResponse(
                                key = "interface.language",
                                value = JsonPrimitive("en"),
                                source = "default",
                                kind = "language",
                                section = "interface",
                                hidden = false
                            )
                        )
                    )
                }
                accountGateway.setPreferenceHandler = { key, value ->
                    PreferenceAppliedResponse(key, value, "profile", true)
                }
                val invalidations = ViewerInvalidationBus()
                val repo = PreferencesRepository(
                    accountGateway = accountGateway,
                    sessionGateway = session,
                    errorMessages = MarinerErrorMessages(context),
                    invalidations = invalidations,
                    scope = scope
                )
                repo.onForeground()
                repo.state.awaitState { it.loaded }
                val home = HomeViewModel(
                    sessionGateway = session,
                    context = context,
                    contentMapper = HomeContentMapper(context),
                    errorMessages = MarinerErrorMessages(context),
                    partyDiscovery = FakePartyDiscovery(),
                    partyGateway = blue.mariner.mariner.party.FakePartyGateway(),
                    invalidations = invalidations,
                    downloads = { blue.mariner.mariner.downloads.FakeOfflineDownloadsGateway() }
                )
                home.uiState.awaitState { it.state is HomeState.Loaded }
                home.onVisible()
                home.onForeground()
                home.onHidden()

                repo.submit("interface.language", JsonPrimitive("fr"))
                repo.state.awaitState {
                    !it.savingKeys.contains("interface.language") &&
                        it.preferences.single().value == JsonPrimitive("fr")
                }
                assertEquals(1, server.requestCount)
                assertEquals(
                    1L,
                    invalidations.revision(ViewerInvalidationTarget.Home).value
                )

                home.onVisible()
                home.onForeground()
                val refreshed = home.uiState.awaitState {
                    it.state is HomeState.Loaded &&
                        it.state.content.featured.single().title == "Arrivée"
                }
                assertEquals(2, server.requestCount)
                home.onBackground()
                home.onHidden()
                assertEquals(
                    "Arrivée",
                    (refreshed.state as HomeState.Loaded).content.featured.single().title
                )
            }
        }

    private fun serverAddress(server: MockWebServer): String =
        server.url("/").toString().trimEnd('/')

    private fun jsonResponse(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun homeJson(featuredTitle: String): String =
        """
        {
          "libraries": [{"id":"lib-1","name":"Movies","type":"movie","item_count":1}],
          "featured": [{"kind":"movie","item":{"id":"m1","title":"$featuredTitle","year":2016}}],
          "continue_watching": [],
          "up_next": [],
          "favorites": [],
          "recently_added": []
        }
        """.trimIndent()
}
