package blue.mariner.mariner.core.session

import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.UserProfile
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionStorePublicationTest {
    @Test
    fun `restore publishes a coherent active client to immediate collectors`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, userJson(displayName = "Refreshed")))
            server.start()
            val cached = session(serverAddress(server))
            val store = SessionStore(
                InMemorySessionPersistence(cached),
                InMemoryServerAddressPreferences()
            )
            val emissions = mutableListOf<String>()
            val collector = launch(Dispatchers.Unconfined) {
                store.session.collect { current ->
                    if (current != null) {
                        val client = store.authenticatedClient()
                        val themeClient = store.themeBootClient()
                        emissions += "${current.displayName}|${client != null}|" +
                            "${store.current()?.sessionToken}|${themeClient != null}"
                    }
                }
            }

            store.restore()
            collector.cancel()

            assertEquals(2, emissions.size)
            assertTrue(
                "expected coherent emissions but was $emissions",
                emissions.all { it.endsWith("|true|session-token|true") }
            )
        }
    }

    @Test
    fun `restore immediate validation does not trigger false expiry`() = runTest {
        MockWebServer().use { server ->
            val requests = CopyOnWriteArrayList<RecordedRequest>()
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request
                    return when (request.target) {
                        "/api/v1/auth/me" -> jsonResponse(
                            200,
                            userJson(displayName = "Refreshed")
                        )
                        else -> jsonResponse(
                            404,
                            """{"code":"not_found","message":"missing"}"""
                        )
                    }
                }
            }
            server.start()
            val cached = session(serverAddress(server))
            val persistence = InMemorySessionPersistence(cached)
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())
            val validationDone = CompletableDeferred<Result<Unit>>()
            val collector = launch(Dispatchers.Unconfined) {
                store.session.first { it != null }
                validationDone.complete(validateOnPublication(store))
            }

            store.restore()
            awaitValidation(validationDone)
            collector.cancel()

            assertNotNull(store.session.value)
            assertNull(store.notice.value)
            assertEquals("Refreshed", store.session.value?.displayName)
            assertNotNull(store.authenticatedClient())
            assertEquals("session-token", store.current()?.sessionToken)
            assertEquals(store.session.value, persistence.read())
            val meRequests = requests.filter { it.target == "/api/v1/auth/me" }
            assertTrue("expected validation requests but was $requests", meRequests.isNotEmpty())
            assertTrue(
                "expected only authenticated me requests but was $meRequests",
                meRequests.all {
                    it.headers["Authorization"] == "Bearer session-token" &&
                        it.headers["X-Mariner-Device"] == "device-token"
                }
            )
        }
    }

    @Test
    fun `sign in immediate validation does not trigger false expiry`() = runTest {
        MockWebServer().use { server ->
            val requests = CopyOnWriteArrayList<RecordedRequest>()
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request
                    return when (request.target) {
                        "/api/v1/auth/login" -> loginResponse(
                            token = "session-token",
                            deviceToken = "device-token",
                            username = "alex"
                        )
                        "/api/v1/auth/me" -> jsonResponse(200, userJson())
                        else -> jsonResponse(
                            404,
                            """{"code":"not_found","message":"missing"}"""
                        )
                    }
                }
            }
            server.start()
            val persistence = InMemorySessionPersistence()
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())
            val validationDone = CompletableDeferred<Result<Unit>>()
            val collector = launch(Dispatchers.Unconfined) {
                store.session.first { it != null }
                validationDone.complete(validateOnPublication(store))
            }

            store.signIn(serverAddress(server), "alex", "secret")
            awaitValidation(validationDone)
            collector.cancel()

            assertNotNull(store.session.value)
            assertNull(store.notice.value)
            assertNotNull(store.authenticatedClient())
            assertEquals("session-token", store.current()?.sessionToken)
            assertEquals(store.session.value, persistence.read())
            val meRequests = requests.filter { it.target == "/api/v1/auth/me" }
            assertTrue("expected validation request but was $requests", meRequests.isNotEmpty())
            assertTrue(
                "expected only authenticated me requests but was $meRequests",
                meRequests.all {
                    it.headers["Authorization"] == "Bearer session-token" &&
                        it.headers["X-Mariner-Device"] == "device-token"
                }
            )
        }
    }

    @Test
    fun `profile metadata refresh keeps the same owner visible to immediate collectors`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(
                    loginResponse(
                        token = "session-token",
                        deviceToken = "device-token",
                        username = "alex"
                    )
                )
                server.start()
                val factory = RecordingClientFactory()
                val persistence = InMemorySessionPersistence()
                val store = SessionStore(
                    persistence,
                    InMemoryServerAddressPreferences(),
                    factory
                )
                store.signIn(serverAddress(server), "alex", "secret")
                val retainedProvider = factory.providers[1]
                val firstClient = store.authenticatedClient()
                assertNotNull(firstClient)
                val published = CompletableDeferred<Unit>()
                var clientAtPublication: MarinerApiClient? = null
                var currentAtPublication: AuthCredentials? = null
                var providerAtPublication: AuthCredentials? = null
                var themeClientAtPublication: MarinerApiClient? = null
                val collector = launch(Dispatchers.Unconfined) {
                    store.session.first { it?.displayName == "Renamed" }
                    clientAtPublication = store.authenticatedClient()
                    currentAtPublication = store.current()
                    providerAtPublication = retainedProvider.current()
                    themeClientAtPublication = store.themeBootClient()
                    published.complete(Unit)
                }

                val updated = UserProfile(
                    id = "profile-1",
                    displayName = "Renamed",
                    kind = "kid",
                    avatarKey = "9",
                    maxContentRating = "PG",
                    themeId = "theme-3"
                )
                assertTrue(store.applyProfile(updated, expectedProfileId = "profile-1"))
                withContext(Dispatchers.IO) { withTimeout(5_000) { published.await() } }
                collector.cancel()

                assertSame(firstClient, clientAtPublication)
                assertSame(firstClient, themeClientAtPublication)
                assertEquals("session-token", currentAtPublication?.sessionToken)
                assertEquals("device-token", currentAtPublication?.deviceToken)
                assertEquals("session-token", providerAtPublication?.sessionToken)
                assertEquals("device-token", providerAtPublication?.deviceToken)
                assertEquals("Renamed", store.session.value?.displayName)
                assertEquals("kid", store.session.value?.profileKind)
                assertSame(firstClient, store.authenticatedClient())
            }
        }

    @Test
    fun `account switch fences retained client at immediate publication`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                loginResponse(
                    token = "session-token",
                    deviceToken = "device-token",
                    username = "alex"
                )
            )
            server.enqueue(
                loginResponse(
                    token = "second-token",
                    deviceToken = "second-device",
                    username = "other",
                    userId = "user-2"
                )
            )
            server.start()
            val factory = RecordingClientFactory()
            val store = SessionStore(
                InMemorySessionPersistence(),
                InMemoryServerAddressPreferences(),
                factory
            )
            val address = serverAddress(server)
            store.signIn(address, "alex", "secret")
            val retainedProvider = factory.providers[1]
            val retainedClient = store.authenticatedClient()
            assertNotNull(retainedClient)
            val published = CompletableDeferred<Unit>()
            var retainedCredentialsAtPublication: AuthCredentials? = null
            var newCredentialsAtPublication: AuthCredentials? = null
            var clientAtPublication: MarinerApiClient? = null
            var currentAtPublication: AuthCredentials? = null
            val collector = launch(Dispatchers.Unconfined) {
                store.session.first { it?.username == "other" }
                retainedCredentialsAtPublication = retainedProvider.current()
                newCredentialsAtPublication = factory.providers[3].current()
                clientAtPublication = store.authenticatedClient()
                currentAtPublication = store.current()
                published.complete(Unit)
            }

            store.signIn(address, "other", "secret")
            withContext(Dispatchers.IO) { withTimeout(5_000) { published.await() } }
            collector.cancel()

            assertNull(retainedCredentialsAtPublication)
            assertEquals("second-token", newCredentialsAtPublication?.sessionToken)
            assertEquals("second-device", newCredentialsAtPublication?.deviceToken)
            assertSame(factory.clients[3], clientAtPublication)
            assertEquals("second-token", currentAtPublication?.sessionToken)
            assertEquals("second-device", currentAtPublication?.deviceToken)
            assertNull(retainedProvider.current())
            assertEquals("other", store.session.value?.username)
            assertSame(factory.clients[3], store.authenticatedClient())
        }
    }

    @Test
    fun `sign out clears retained client before published signed out state`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                loginResponse(
                    token = "session-token",
                    deviceToken = "device-token",
                    username = "alex"
                )
            )
            server.enqueue(jsonResponse(200, """{"status":"logged_out"}"""))
            server.start()
            val factory = RecordingClientFactory()
            val persistence = InMemorySessionPersistence()
            val store = SessionStore(
                persistence,
                InMemoryServerAddressPreferences(),
                factory
            )
            store.signIn(serverAddress(server), "alex", "secret")
            val retainedProvider = factory.providers[1]
            assertNotNull(store.authenticatedClient())
            val published = CompletableDeferred<Unit>()
            var clientAtPublication: MarinerApiClient? = store.authenticatedClient()
            var currentAtPublication: AuthCredentials? = store.current()
            var retainedCredentialsAtPublication: AuthCredentials? = retainedProvider.current()
            val collector = launch(Dispatchers.Unconfined) {
                store.session.first { it == null }
                clientAtPublication = store.authenticatedClient()
                currentAtPublication = store.current()
                retainedCredentialsAtPublication = retainedProvider.current()
                published.complete(Unit)
            }

            store.signOut()
            withContext(Dispatchers.IO) { withTimeout(5_000) { published.await() } }
            collector.cancel()

            assertNull(clientAtPublication)
            assertNull(currentAtPublication)
            assertNull(retainedCredentialsAtPublication)
            assertNull(store.authenticatedClient())
            assertNull(store.current())
            assertNull(persistence.read())
            val loginRequest = server.takeRequest()
            val logoutRequest = server.takeRequest()
            assertEquals("/api/v1/auth/login", loginRequest.target)
            assertEquals("/api/v1/auth/logout", logoutRequest.target)
            assertEquals("Bearer session-token", logoutRequest.headers["Authorization"])
            assertEquals("device-token", logoutRequest.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `handleUnauthorized clears retained client before published signed out state`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                loginResponse(
                    token = "session-token",
                    deviceToken = "device-token",
                    username = "alex"
                )
            )
            server.start()
            val factory = RecordingClientFactory()
            val persistence = InMemorySessionPersistence()
            val store = SessionStore(
                persistence,
                InMemoryServerAddressPreferences(),
                factory
            )
            store.signIn(serverAddress(server), "alex", "secret")
            val retainedProvider = factory.providers[1]
            val published = CompletableDeferred<Unit>()
            var clientAtPublication: MarinerApiClient? = store.authenticatedClient()
            var retainedCredentialsAtPublication: AuthCredentials? = retainedProvider.current()
            val collector = launch(Dispatchers.Unconfined) {
                store.session.first { it == null }
                clientAtPublication = store.authenticatedClient()
                retainedCredentialsAtPublication = retainedProvider.current()
                published.complete(Unit)
            }

            store.handleUnauthorized()
            withContext(Dispatchers.IO) { withTimeout(5_000) { published.await() } }
            collector.cancel()

            assertNull(clientAtPublication)
            assertNull(retainedCredentialsAtPublication)
            assertNull(store.authenticatedClient())
            assertNull(store.current())
            assertNull(persistence.read())
            assertEquals(SessionNotice.SessionExpired, store.notice.value)
        }
    }

    @Test
    fun `cancelled restore keeps cached session active and sign out clears it`() = runTest {
        MockWebServer().use { server ->
            val requests = CopyOnWriteArrayList<RecordedRequest>()
            val meArrived = CountDownLatch(1)
            val releaseMe = CountDownLatch(1)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request
                    return when (request.target) {
                        "/api/v1/auth/me" -> {
                            meArrived.countDown()
                            releaseMe.await(5, TimeUnit.SECONDS)
                            jsonResponse(200, userJson(displayName = "Late"))
                        }
                        "/api/v1/auth/logout" -> jsonResponse(
                            200,
                            """{"status":"logged_out"}"""
                        )
                        else -> jsonResponse(
                            404,
                            """{"code":"not_found","message":"missing"}"""
                        )
                    }
                }
            }
            server.start()
            val cached = session(serverAddress(server))
            val persistence = InMemorySessionPersistence(cached)
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())
            val retainedClient = store.authenticatedClient()
            assertNull(retainedClient)
            val restore = async(Dispatchers.IO) { store.restore() }
            try {
                assertTrue(meArrived.await(5, TimeUnit.SECONDS))
                assertEquals(cached, store.session.value)
                val activeClient = store.authenticatedClient()
                assertNotNull(activeClient)
                restore.cancel()
                releaseMe.countDown()
                withContext(Dispatchers.IO) { withTimeout(5_000) { restore.join() } }

                assertEquals(cached, store.session.value)
                assertEquals(cached, persistence.read())
                assertNull(store.notice.value)
                assertEquals("session-token", store.current()?.sessionToken)

                store.signOut()

                assertNull(store.session.value)
                assertNull(store.authenticatedClient())
                assertNull(store.current())
                assertNull(persistence.read())
                activeClient?.me()
                val logoutRequest = requests.last { it.target == "/api/v1/auth/logout" }
                assertEquals("Bearer session-token", logoutRequest.headers["Authorization"])
                assertEquals("device-token", logoutRequest.headers["X-Mariner-Device"])
                val retainedMe = requests.last { it.target == "/api/v1/auth/me" }
                assertNull(retainedMe.headers["Authorization"])
                assertNull(retainedMe.headers["X-Mariner-Device"])
            } finally {
                releaseMe.countDown()
            }
        }
    }

    @Test
    fun `cancelled sign in keeps prior account and its retained client credentials`() = runTest {
        MockWebServer().use { server ->
            val loginArrived = CountDownLatch(1)
            val releaseLogin = CountDownLatch(1)
            val loginCalls = java.util.concurrent.atomic.AtomicInteger(0)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.target != "/api/v1/auth/login") {
                        return jsonResponse(404, """{"code":"not_found","message":"missing"}""")
                    }
                    return if (loginCalls.incrementAndGet() == 1) {
                        loginResponse(
                            token = "session-token",
                            deviceToken = "device-token",
                            username = "alex"
                        )
                    } else {
                        loginArrived.countDown()
                        releaseLogin.await(5, TimeUnit.SECONDS)
                        loginResponse(
                            token = "second-token",
                            deviceToken = "second-device",
                            username = "other",
                            userId = "user-2"
                        )
                    }
                }
            }
            server.start()
            val factory = RecordingClientFactory()
            val persistence = InMemorySessionPersistence()
            val store = SessionStore(
                persistence,
                InMemoryServerAddressPreferences(),
                factory
            )
            val address = serverAddress(server)
            store.signIn(address, "alex", "secret")
            val retainedProvider = factory.providers[1]
            val firstClient = store.authenticatedClient()
            assertNotNull(firstClient)
            val secondSignIn = async(Dispatchers.IO) {
                store.signIn(address, "other", "secret")
            }
            try {
                assertTrue(loginArrived.await(5, TimeUnit.SECONDS))
                secondSignIn.cancel()
                releaseLogin.countDown()
                withContext(Dispatchers.IO) { withTimeout(5_000) { secondSignIn.join() } }

                assertEquals("alex", store.session.value?.username)
                assertEquals("session-token", store.session.value?.sessionToken)
                assertEquals("alex", persistence.read()?.username)
                assertSame(firstClient, store.authenticatedClient())
                assertEquals("session-token", retainedProvider.current()?.sessionToken)
                assertEquals("device-token", retainedProvider.current()?.deviceToken)
                assertEquals(3, factory.providers.size)
            } finally {
                releaseLogin.countDown()
            }
        }
    }

    private suspend fun validateOnPublication(store: SessionStore): Result<Unit> = try {
        store.validateSession()
        Result.success(Unit)
    } catch (error: MarinerError.Unauthorized) {
        store.handleUnauthorized()
        Result.failure(error)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Result.failure(error)
    }

    private suspend fun awaitValidation(done: CompletableDeferred<Result<Unit>>) {
        val outcome = withContext(Dispatchers.IO) { withTimeout(5_000) { done.await() } }
        val error = outcome.exceptionOrNull()
        if (error != null && error !is MarinerError.Unauthorized) {
            throw AssertionError("unexpected validation failure", error)
        }
    }

    private class RecordingClientFactory : MarinerApiClientFactory {
        val providers = CopyOnWriteArrayList<AuthCredentialsProvider>()
        val clients = CopyOnWriteArrayList<MarinerApiClient>()

        override fun create(
            serverUrl: String,
            credentials: AuthCredentialsProvider
        ): MarinerApiClient {
            providers += credentials
            return MarinerApiClient(serverUrl, credentials).also { clients += it }
        }
    }

    private fun serverAddress(server: MockWebServer): String =
        server.url("/").toString().trimEnd('/')

    private fun session(
        serverUrl: String,
        sessionToken: String = "session-token",
        deviceToken: String? = "device-token",
        userId: String = "user-1",
        username: String = "alex",
        displayName: String? = "Alex"
    ) = Session(
        serverUrl = serverUrl,
        sessionToken = sessionToken,
        deviceToken = deviceToken,
        userId = userId,
        username = username,
        displayName = displayName,
        isAdmin = true,
        profileKind = "standard",
        profileId = "profile-1"
    )

    private fun loginResponse(
        token: String,
        deviceToken: String? = "device-token",
        username: String = "alex",
        userId: String = "user-1"
    ): MockResponse = jsonResponse(
        200,
        loginJson(token = token, user = userJson(id = userId, username = username)),
        "Set-Cookie" to "mariner_session=$token; HttpOnly; Path=/",
        "Set-Cookie" to "mariner_device=${deviceToken.orEmpty()}; HttpOnly; Path=/"
    )

    private fun jsonResponse(
        code: Int,
        body: String,
        vararg headers: Pair<String, String>
    ): MockResponse {
        val builder = MockResponse.Builder()
            .code(code)
            .addHeader("Content-Type", "application/json")
            .body(body)
        headers.forEach { (name, value) -> builder.addHeader(name, value) }
        return builder.build()
    }

    private fun loginJson(token: String, user: String): String =
        """{"token":"$token","user":$user}"""

    private fun userJson(
        id: String = "user-1",
        username: String = "alex",
        displayName: String? = "Alex"
    ): String {
        val displayNameField = displayName?.let { """"display_name":"$it",""" } ?: ""
        return """{"id":"$id","username":"$username",$displayNameField""" +
            """"is_admin":true,"profile":{"id":"profile-1",""" +
            """"display_name":"${displayName ?: "Alex"}","kind":"standard",""" +
            """"created_at":1704067200,"updated_at":1704067300}}"""
    }
}
