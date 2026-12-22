package blue.mariner.mariner.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `loads home once for signed in session and maps sections and progress`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, homeJson()))
            server.start()
            val gateway = authenticatedGateway(server)
            val viewModel = createViewModel(gateway)

            val state = viewModel.awaitState { it is HomeState.Loaded }
            val loaded = state.state as HomeState.Loaded
            assertEquals("Alex", state.displayName)
            assertTrue(loaded.content.hasLibraries)
            assertEquals(listOf("Arrival"), loaded.content.featured.map { it.title })
            assertEquals(listOf("2016"), loaded.content.featured.map { it.subtitle })
            assertEquals(listOf("Dune"), loaded.content.continueWatching.map { it.title })
            val continueWatching = loaded.content.continueWatching.single()
            assertEquals(0.5f, continueWatching.progress)
            assertEquals(2, continueWatching.seasonNumber)
            assertEquals(3, continueWatching.episodeNumber)
            assertEquals(listOf("Next"), loaded.content.upNext.map { it.title })
            assertEquals(listOf("Arrival"), loaded.content.favorites.map { it.title })
            val row = loaded.content.recentlyAdded.single()
            assertEquals("Movies", row.title)
            assertEquals(context.getString(R.string.home_libraryTypeMovie), row.typeLabel)
            assertEquals(listOf("New Film"), row.entries.map { it.title })

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/home", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `initial failure exposes error and retry loads content`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(500, """{"code":"internal_error","message":"server busy"}""")
            )
            server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Retried")))
            server.start()
            val gateway = authenticatedGateway(server)
            val viewModel = createViewModel(gateway)

            val errorState = viewModel.awaitState { it is HomeState.Error }
            val error = errorState.state as HomeState.Error
            assertEquals(context.getString(R.string.errors_requestFailed), error.message)
            assertFalse(error.message.contains("server busy"))

            viewModel.retry()

            val loaded = viewModel.awaitState {
                it is HomeState.Loaded && it.content.featured.single().title == "Retried"
            }
            assertTrue(loaded.state is HomeState.Loaded)
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `rate limited home response maps to a localized message without server prose`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(429, """{"code":"rate_limited","message":"slow down"}""")
            )
            server.start()
            val gateway = authenticatedGateway(server)
            val viewModel = createViewModel(gateway)

            val errorState = viewModel.awaitState { it is HomeState.Error }
            val message = (errorState.state as HomeState.Error).message
            assertEquals(context.getString(R.string.errors_rateLimited), message)
            assertFalse(message.contains("slow down"))
        }
    }

    @Test
    fun `refresh failure preserves loaded content and retry refreshes it`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Arrival")))
            server.start()
            val gateway = authenticatedGateway(server)
            val viewModel = createViewModel(gateway)
            val initial = viewModel.awaitState { it is HomeState.Loaded }.state as HomeState.Loaded

            server.enqueue(
                jsonResponse(500, """{"code":"internal_error","message":"server busy"}""")
            )
            viewModel.refresh()

            val failed = viewModel.awaitState {
                it is HomeState.Loaded && !it.isRefreshing && it.refreshError != null
            }.state as HomeState.Loaded
            assertEquals(initial.content, failed.content)
            assertEquals(context.getString(R.string.home_refreshFailed), failed.refreshError)
            assertFalse(failed.isRefreshing)

            server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Updated")))
            viewModel.refresh()

            val updated = viewModel.awaitState {
                it is HomeState.Loaded &&
                    it.refreshError == null &&
                    it.content.featured.single().title == "Updated"
            }.state as HomeState.Loaded
            assertEquals(listOf("Updated"), updated.content.featured.map { it.title })
            assertEquals(3, server.requestCount)
        }
    }

    @Test
    fun `refresh exposes in flight state until the new content arrives`() = runTest {
        MockWebServer().use { server ->
            val secondStarted = CountDownLatch(1)
            val releaseSecond = CountDownLatch(1)
            val requests = AtomicInteger(0)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return if (requests.incrementAndGet() == 1) {
                        jsonResponse(200, homeJson(featuredTitle = "Initial"))
                    } else {
                        secondStarted.countDown()
                        if (!releaseSecond.await(5, TimeUnit.SECONDS)) {
                            return MockResponse.Builder().code(500).build()
                        }
                        jsonResponse(200, homeJson(featuredTitle = "Updated"))
                    }
                }
            }
            server.start()
            val gateway = authenticatedGateway(server)
            val viewModel = createViewModel(gateway)
            viewModel.awaitState { it is HomeState.Loaded }

            viewModel.refresh()

            val refreshing = viewModel.uiState.value.state as HomeState.Loaded
            assertTrue(refreshing.isRefreshing)
            assertEquals(listOf("Initial"), refreshing.content.featured.map { it.title })
            assertTrue(
                withContext(Dispatchers.Default) {
                    secondStarted.await(5, TimeUnit.SECONDS)
                }
            )
            releaseSecond.countDown()

            val updated = viewModel.awaitState {
                it is HomeState.Loaded &&
                    !it.isRefreshing &&
                    it.content.featured.single().title == "Updated"
            }.state as HomeState.Loaded
            assertEquals(listOf("Updated"), updated.content.featured.map { it.title })
        }
    }

    @Test
    fun `stale response is ignored when a newer refresh completes first`() = runTest {
        MockWebServer().use { server ->
            val firstStarted = CountDownLatch(1)
            val releaseFirst = CountDownLatch(1)
            val requests = AtomicInteger(0)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return if (requests.incrementAndGet() == 1) {
                        firstStarted.countDown()
                        if (!releaseFirst.await(5, TimeUnit.SECONDS)) {
                            return MockResponse.Builder().code(500).build()
                        }
                        jsonResponse(200, homeJson(featuredTitle = "Stale"))
                    } else {
                        jsonResponse(200, homeJson(featuredTitle = "Fresh"))
                    }
                }
            }
            server.start()
            val gateway = authenticatedGateway(server)
            val viewModel = createViewModel(gateway)
            assertTrue(withContext(Dispatchers.Default) { firstStarted.await(5, TimeUnit.SECONDS) })

            viewModel.refresh()
            viewModel.awaitState {
                it is HomeState.Loaded && it.content.featured.single().title == "Fresh"
            }

            releaseFirst.countDown()
            withContext(Dispatchers.Default) { delay(250) }

            val state = viewModel.uiState.value.state as HomeState.Loaded
            assertEquals(listOf("Fresh"), state.content.featured.map { it.title })
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `invalidation burst during an active home refresh runs one trailing refresh`() = runTest {
        MockWebServer().use { server ->
            val secondStarted = CountDownLatch(1)
            val releaseSecond = CountDownLatch(1)
            val requests = AtomicInteger(0)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return when (requests.incrementAndGet()) {
                        1 -> jsonResponse(200, homeJson(featuredTitle = "Initial"))
                        2 -> {
                            secondStarted.countDown()
                            if (!releaseSecond.await(5, TimeUnit.SECONDS)) {
                                return MockResponse.Builder().code(500).build()
                            }
                            jsonResponse(200, homeJson(featuredTitle = "Updated"))
                        }
                        else -> jsonResponse(200, homeJson(featuredTitle = "Trailing"))
                    }
                }
            }
            server.start()
            val gateway = authenticatedGateway(server)
            val invalidations = blue.mariner.mariner.realtime.ViewerInvalidationBus()
            val viewModel = createViewModel(gateway, invalidations)
            viewModel.awaitState { it is HomeState.Loaded }
            viewModel.onVisible()
            viewModel.onForeground()

            viewModel.refresh()
            assertTrue(
                withContext(Dispatchers.Default) { secondStarted.await(5, TimeUnit.SECONDS) }
            )
            invalidations.signal(
                setOf(blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget.Home)
            )
            invalidations.signal(
                setOf(blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget.Home)
            )
            invalidations.signal(
                setOf(blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget.Home)
            )
            releaseSecond.countDown()

            viewModel.awaitState {
                it is HomeState.Loaded &&
                    it.content.featured.single().title == "Trailing"
            }
            withContext(Dispatchers.Default) { delay(150) }
            assertEquals(3, server.requestCount)
        }
    }

    @Test
    fun `hidden home records invalidation and drains it once visible without a second signal`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Initial")))
                server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Refreshed")))
                server.start()
                val gateway = authenticatedGateway(server)
                val invalidations = blue.mariner.mariner.realtime.ViewerInvalidationBus()
                val viewModel = createViewModel(gateway, invalidations)
                viewModel.awaitState { it is HomeState.Loaded }
                viewModel.onVisible()
                viewModel.onForeground()

                viewModel.onHidden()
                invalidations.signal(
                    setOf(blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget.Home)
                )
                withContext(Dispatchers.Default) { delay(120L) }
                assertEquals(1, server.requestCount)

                viewModel.onVisible()
                viewModel.onForeground()
                val refreshed = viewModel.awaitState {
                    it is HomeState.Loaded &&
                        it.content.featured.single().title == "Refreshed"
                }
                assertEquals(2, server.requestCount)
                assertTrue(refreshed.state is HomeState.Loaded)
            }
        }

    @Test
    fun `loading home invalidation drains on load completion`() = runTest {
        MockWebServer().use { server ->
            val firstStarted = CountDownLatch(1)
            val releaseFirst = CountDownLatch(1)
            val requests = AtomicInteger(0)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return if (requests.incrementAndGet() == 1) {
                        firstStarted.countDown()
                        if (!releaseFirst.await(5, TimeUnit.SECONDS)) {
                            return MockResponse.Builder().code(500).build()
                        }
                        jsonResponse(200, homeJson(featuredTitle = "Initial"))
                    } else {
                        jsonResponse(200, homeJson(featuredTitle = "Refreshed"))
                    }
                }
            }
            server.start()
            val gateway = authenticatedGateway(server)
            val invalidations = blue.mariner.mariner.realtime.ViewerInvalidationBus()
            val viewModel = createViewModel(gateway, invalidations)
            viewModel.onVisible()
            viewModel.onForeground()
            assertTrue(
                withContext(Dispatchers.Default) {
                    firstStarted.await(5, TimeUnit.SECONDS)
                }
            )
            assertEquals(HomeState.Loading, viewModel.uiState.value.state)
            invalidations.signal(
                setOf(blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget.Home)
            )
            releaseFirst.countDown()

            val refreshed = viewModel.awaitState {
                it is HomeState.Loaded &&
                    it.content.featured.single().title == "Refreshed"
            }
            assertEquals(2, server.requestCount)
            assertTrue(refreshed.state is HomeState.Loaded)
        }
    }

    @Test
    fun `unauthorized home response routes to gateway session expiry`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(401, """{"code":"unauthorized","message":"expired"}"""))
            server.start()
            val gateway = authenticatedGateway(server)
            val viewModel = createViewModel(gateway)

            awaitCondition { gateway.unauthorizedCalls == 1 }

            assertEquals(1, gateway.unauthorizedCalls)
            assertEquals(SessionNotice.SessionExpired, gateway.noticeState.value)
            assertNull(gateway.sessionState.value)
            assertTrue(viewModel.uiState.value.state is HomeState.Loading)
        }
    }

    @Test
    fun `empty home feed reports no libraries and no items distinctly`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, homeEmptyJson(libraries = false)))
            server.enqueue(jsonResponse(200, homeEmptyJson(libraries = true)))
            server.start()
            val gateway = authenticatedGateway(server)
            val viewModel = createViewModel(gateway)

            val noLibraries = viewModel.awaitState {
                it is HomeState.Loaded
            }.state as HomeState.Loaded
            assertTrue(noLibraries.content.isEmpty)
            assertFalse(noLibraries.content.hasLibraries)

            gateway.sessionState.value = session(server, userId = "user-2", username = "other")
            val noItems = viewModel.awaitState {
                it is HomeState.Loaded && it.content.hasLibraries
            }.state as HomeState.Loaded
            assertTrue(noItems.content.isEmpty)
            assertTrue(noItems.content.hasLibraries)
        }
    }

    @Test
    fun `switching accounts clears previous content before the new account loads`() = runTest {
        MockWebServer().use { server ->
            val secondStarted = CountDownLatch(1)
            val releaseSecond = CountDownLatch(1)
            val requests = AtomicInteger(0)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return if (requests.incrementAndGet() == 1) {
                        jsonResponse(200, homeJson(featuredTitle = "First"))
                    } else {
                        secondStarted.countDown()
                        if (!releaseSecond.await(5, TimeUnit.SECONDS)) {
                            return MockResponse.Builder().code(500).build()
                        }
                        jsonResponse(200, homeJson(featuredTitle = "Second"))
                    }
                }
            }
            server.start()
            val gateway = authenticatedGateway(server)
            val viewModel = createViewModel(gateway)
            viewModel.awaitState {
                it is HomeState.Loaded && it.content.featured.single().title == "First"
            }

            gateway.sessionState.value = session(
                server = server,
                userId = "user-2",
                username = "other",
                displayName = "Other"
            )

            awaitCondition { viewModel.uiState.value.displayName == "Other" }
            val switched = viewModel.uiState.value
            assertEquals("Other", switched.displayName)
            assertEquals(HomeState.Loading, switched.state)
            val secondRequestStarted = withContext(Dispatchers.Default) {
                secondStarted.await(5, TimeUnit.SECONDS)
            }
            assertTrue(secondRequestStarted)
            releaseSecond.countDown()

            val loaded = viewModel.awaitState {
                it is HomeState.Loaded && it.content.featured.single().title == "Second"
            }
            assertEquals("Other", loaded.displayName)
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `switching accounts reloads home for the new session`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, homeJson(featuredTitle = "First")))
            server.enqueue(jsonResponse(200, homeJson(featuredTitle = "Second")))
            server.start()
            val gateway = authenticatedGateway(server)
            val viewModel = createViewModel(gateway)
            viewModel.awaitState {
                it is HomeState.Loaded && it.content.featured.single().title == "First"
            }

            gateway.sessionState.value = session(
                server = server,
                userId = "user-2",
                username = "other",
                displayName = "Other"
            )

            val state = viewModel.awaitState {
                it is HomeState.Loaded && it.content.featured.single().title == "Second"
            }
            assertEquals("Other", state.displayName)
            assertEquals(2, server.requestCount)
        }
    }

    private fun createViewModel(
        gateway: FakeSessionGateway,
        invalidations: blue.mariner.mariner.realtime.ViewerInvalidationBus =
            blue.mariner.mariner.realtime.ViewerInvalidationBus()
    ): HomeViewModel = HomeViewModel(
        sessionGateway = gateway,
        context = context,
        contentMapper = HomeContentMapper(context),
        errorMessages = MarinerErrorMessages(context),
        partyDiscovery = blue.mariner.mariner.party.FakePartyDiscovery(),
        partyGateway = blue.mariner.mariner.party.FakePartyGateway(),
        invalidations = invalidations
    )

    private fun authenticatedGateway(server: MockWebServer): FakeSessionGateway {
        val gateway = FakeSessionGateway()
        gateway.sessionState.value = session(server)
        gateway.client = MarinerApiClient(
            baseUrl = serverAddress(server),
            credentials = AuthCredentialsProvider {
                AuthCredentials("session-token", "device-token")
            }
        )
        return gateway
    }

    private fun session(
        server: MockWebServer,
        userId: String = "user-1",
        username: String = "alex",
        displayName: String? = "Alex"
    ): Session = Session(
        serverUrl = serverAddress(server),
        sessionToken = "session-token",
        deviceToken = "device-token",
        userId = userId,
        username = username,
        displayName = displayName
    )

    private fun serverAddress(server: MockWebServer): String =
        server.url("/").toString().trimEnd('/')

    private suspend fun HomeViewModel.awaitState(predicate: (HomeState) -> Boolean): HomeUiState =
        withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                uiState.first { predicate(it.state) }
            }
        }

    private suspend fun awaitCondition(condition: () -> Boolean) {
        withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                while (!condition()) delay(10)
            }
        }
    }

    private fun jsonResponse(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun homeJson(featuredTitle: String = "Arrival"): String =
        """
        {
          "libraries": [{"id":"lib-1","name":"Movies","type":"movie","item_count":2}],
          "featured": [{"kind":"movie","item":{"id":"m1","title":"$featuredTitle","year":2016}}],
          "continue_watching": [{
            "id":"m2","title":"Dune","show_title":"Dune",
            "season_number":2,"episode_number":3,
            "position_seconds":600,"duration_seconds":1200
          }],
          "up_next": [{"id":"m3","title":"Next","year":2024}],
          "favorites": [{"id":"m1","title":"Arrival"}],
          "recently_added": [{
            "library":{"id":"lib-1","name":"Movies","type":"movie","item_count":1},
            "recently_added":[{"kind":"movie","item":{"id":"m4","title":"New Film","year":2025}}]
          }]
        }
        """.trimIndent()

    private fun homeEmptyJson(libraries: Boolean): String {
        val libraryList = if (libraries) {
            """[{"id":"lib-1","name":"Movies","type":"movie","item_count":0}]"""
        } else {
            "[]"
        }
        return """
            {
              "libraries":$libraryList,
              "featured":[],
              "continue_watching":[],
              "up_next":[],
              "favorites":[],
              "recently_added":[]
            }
        """.trimIndent()
    }

    private class FakeSessionGateway : SessionGateway {
        val sessionState = MutableStateFlow<Session?>(null)
        val noticeState = MutableStateFlow<SessionNotice?>(null)
        override val session: StateFlow<Session?> = sessionState
        override val notice: StateFlow<SessionNotice?> = noticeState

        var client: MarinerApiClient? = null
        var unauthorizedCalls = 0

        override fun authenticatedClient(): MarinerApiClient? = client

        override suspend fun restore() {
            // Not used by home feed tests.
        }

        override suspend fun signIn(serverAddress: String, username: String, password: String) {
            // Not used by home feed tests.
        }

        override suspend fun signOut() {
            sessionState.value = null
        }

        override suspend fun handleUnauthorized() {
            unauthorizedCalls += 1
            sessionState.value = null
            noticeState.value = SessionNotice.SessionExpired
        }

        override suspend fun applyProfile(
            profile: UserProfile,
            expectedProfileId: String
        ): Boolean = false
    }
}
