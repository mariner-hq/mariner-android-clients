package blue.mariner.mariner.tv

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.InMemorySessionPersistence
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionStore
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvSearchResultState
import blue.mariner.mariner.tv.discovery.TvSearchUiState
import blue.mariner.mariner.tv.discovery.TvSearchViewModel
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.navigation.TvDestination
import blue.mariner.mariner.tv.navigation.TvNavigationState
import blue.mariner.mariner.tv.navigation.TvNavigationViewModel
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.SessionStoreGateway
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvDiscoverySessionTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `restoring identical session data resets stacks and rejects dispatched search expiry`() =
        runTest {
            MockWebServer().use { server ->
                // Offline validation leaves both restored session values exactly equal.
                repeat(2) { server.enqueue(MockResponse.Builder().code(503).build()) }
                server.start()
                val address = server.url("/").toString().trimEnd('/')
                val persistence = InMemorySessionPersistence(testTvSession(serverUrl = address))
                val store = SessionStore(persistence, InMemoryServerAddressPreferences())
                val live = SessionStoreGateway(store)
                live.restore()
                val initial = checkNotNull(live.currentSignOutFence())
                val dispatched = CompletableDeferred<SessionSignOutFence>()
                val release = CompletableDeferred<Unit>()
                val accepted = CompletableDeferred<Boolean>()
                val session = object : SessionGateway by live {
                    override suspend fun handleUnauthorized(fence: SessionSignOutFence): Boolean {
                        dispatched.complete(fence)
                        release.await()
                        return live.handleUnauthorized(fence).also { accepted.complete(it) }
                    }
                }
                val navigation = TvNavigationViewModel(session, SavedStateHandle())
                navigation.navigate(TvDestination.Search)
                navigation.navigate(TvDestination.ItemDetail("item-1"))
                val stack = navigation.uiState.value
                val context: Context = ApplicationProvider.getApplicationContext()
                val gateway = FakeTvGateway()
                gateway.searchHandler = { _, _, _, _ -> sampleTvSearchResponse() }
                val search = TvSearchViewModel(
                    gateway,
                    session,
                    TvDiscoveryMapper(context),
                    TvErrorMessages(context),
                    context
                )
                search.onSuggestionClick("Arrival")
                val results = search.uiState.value
                assertTrue(results.result is TvSearchResultState.Success)
                val profile = UserProfile("profile-1", "Updated", "standard")
                assertTrue(live.applyProfile(profile, profile.id))
                testScheduler.advanceUntilIdle()
                assertEquals(initial, live.currentSignOutFence())
                assertEquals(stack, navigation.uiState.value)
                assertEquals(results, search.uiState.value)

                gateway.searchHandler = { _, _, _, _ -> throw MarinerError.Unauthorized() }
                search.submit()
                assertEquals(initial, dispatched.await())
                gateway.searchHandler = { _, _, _, _ -> sampleTvSearchResponse() }
                search.onSuggestionClick("Arrival")
                assertEquals(results, search.uiState.value)
                val before = checkNotNull(live.session.value)
                live.restore()
                testScheduler.advanceUntilIdle()
                assertEquals(before, live.session.value)
                assertNotEquals(initial, live.currentSignOutFence())
                assertEquals(TvNavigationState(sessionEpoch = 1), navigation.uiState.value)
                assertEquals(TvSearchUiState(), search.uiState.value)

                release.complete(Unit)
                assertFalse(accepted.await())
                assertEquals(before, live.session.value)
                assertEquals(before, persistence.read())
                assertNull(live.notice.value)
            }
        }
}
