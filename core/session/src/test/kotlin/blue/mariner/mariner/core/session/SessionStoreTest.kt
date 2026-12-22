package blue.mariner.mariner.core.session

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.UserProfile
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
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
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionStoreTest {
    @Test
    fun `sign in persists session remembers normalized address and exposes authenticated client`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(
                    jsonResponse(
                        200,
                        loginJson(user = userJson()),
                        "Set-Cookie" to "mariner_session=session-token; HttpOnly; Path=/",
                        "Set-Cookie" to "mariner_device=device-token; HttpOnly; Path=/"
                    )
                )
                server.enqueue(jsonResponse(200, userJson()))
                server.start()
                val persistence = InMemorySessionPersistence()
                val addressPreferences = InMemoryServerAddressPreferences()
                val store = SessionStore(persistence, addressPreferences)
                val normalizedAddress = serverAddress(server)

                store.signIn(" ${server.url("/")} ", "alex", "secret")

                val session = store.session.value
                assertNotNull(session)
                assertEquals(normalizedAddress, session?.serverUrl)
                assertEquals("session-token", session?.sessionToken)
                assertEquals("device-token", session?.deviceToken)
                assertEquals("user-1", session?.userId)
                assertEquals("alex", session?.username)
                assertEquals("Alex", session?.displayName)
                assertEquals("Alex", session?.effectiveDisplayName)
                assertEquals(true, session?.isAdmin)
                assertEquals("standard", session?.profileKind)
                assertEquals(session, persistence.read())
                assertEquals(normalizedAddress, addressPreferences.restore())
                assertEquals("session-token", store.current()?.sessionToken)
                assertEquals("device-token", store.current()?.deviceToken)
                assertNull(store.notice.value)

                val loginRequest = server.takeRequest()
                assertEquals("POST", loginRequest.method)
                assertEquals("/api/v1/auth/login", loginRequest.target)
                assertNull(loginRequest.headers["Authorization"])
                assertNull(loginRequest.headers["X-Mariner-Device"])

                val authenticated = store.authenticatedClient()
                assertNotNull(authenticated)
                authenticated?.me()
                val meRequest = server.takeRequest()
                assertEquals("/api/v1/auth/me", meRequest.target)
                assertEquals("Bearer session-token", meRequest.headers["Authorization"])
                assertEquals("device-token", meRequest.headers["X-Mariner-Device"])
            }
        }

    @Test
    fun `validate session calls authenticated me and reports expired credentials`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, loginJson(user = userJson())))
            server.enqueue(jsonResponse(200, userJson()))
            server.enqueue(
                jsonResponse(
                    401,
                    """{"code":"unauthorized","message":"authentication required"}"""
                )
            )
            server.start()
            val store = SessionStore(
                InMemorySessionPersistence(),
                InMemoryServerAddressPreferences()
            )
            store.signIn(serverAddress(server), "alex", "secret")
            assertEquals("/api/v1/auth/login", server.takeRequest().target)

            store.validateSession()
            val meRequest = server.takeRequest()
            assertEquals("/api/v1/auth/me", meRequest.target)
            assertEquals("Bearer session-token", meRequest.headers["Authorization"])

            val error = runCatching { store.validateSession() }.exceptionOrNull()
            assertEquals(MarinerError.Unauthorized(), error)
        }
    }

    @Test
    fun `sign in rejects invalid address and empty input without network`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val persistence = InMemorySessionPersistence()
            val addressPreferences = InMemoryServerAddressPreferences()
            val store = SessionStore(persistence, addressPreferences)

            val invalidAddress = runCatching {
                store.signIn("ftp://media.example.com", "alex", "secret")
            }.exceptionOrNull()
            assertEquals(
                MarinerError.InvalidServerAddress("ftp://media.example.com"),
                invalidAddress
            )

            val blankUsername = runCatching {
                store.signIn(serverAddress(server), "   ", "secret")
            }.exceptionOrNull()
            assertTrue(blankUsername is IllegalArgumentException)

            val emptyPassword = runCatching {
                store.signIn(serverAddress(server), "alex", "")
            }.exceptionOrNull()
            assertTrue(emptyPassword is IllegalArgumentException)

            assertEquals(0, server.requestCount)
            assertNull(store.session.value)
            assertNull(store.current())
            assertNull(store.authenticatedClient())
            assertNull(persistence.read())
            assertNull(addressPreferences.restore())
        }
    }

    @Test
    fun `sign in 401 stays invalid credentials and creates no session`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    401,
                    """{"code":"unauthorized","message":"invalid username or password"}"""
                )
            )
            server.start()
            val persistence = InMemorySessionPersistence()
            val addressPreferences = InMemoryServerAddressPreferences()
            val store = SessionStore(persistence, addressPreferences)

            val error = runCatching {
                store.signIn(serverAddress(server), "alex", "wrong")
            }.exceptionOrNull()

            assertEquals(
                MarinerError.Server(401, "invalid username or password", "unauthorized"),
                error
            )
            assertNull(store.session.value)
            assertNull(store.current())
            assertNull(store.authenticatedClient())
            assertNull(persistence.read())
            assertNull(addressPreferences.restore())
            assertNull(store.notice.value)
        }
    }

    @Test
    fun `persistence write failure clears previous account and exposes typed notice`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, userJson()))
            server.enqueue(jsonResponse(200, loginJson(user = userJson())))
            server.start()
            val address = serverAddress(server)
            val previous = session(serverUrl = address, username = "old", displayName = "Old")
            val persistence = ToggleWritePersistence(previous)
            val addressPreferences = InMemoryServerAddressPreferences()
            val store = SessionStore(persistence, addressPreferences)

            store.restore()
            assertEquals("session-token", store.current()?.sessionToken)
            persistence.failWrites = true

            val error = runCatching {
                store.signIn(address, "alex", "secret")
            }.exceptionOrNull()

            assertTrue(error is SessionStorageException)
            assertTrue(error?.cause is IOException)
            assertNull(store.session.value)
            assertNull(store.current())
            assertNull(store.authenticatedClient())
            assertNull(persistence.read())
            assertEquals(1, persistence.clearCount)
            assertNull(addressPreferences.restore())
            assertEquals(SessionNotice.SessionNotSaved, store.notice.value)
        }
    }

    @Test
    fun `restore validates cached session and persists refreshed user`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    200,
                    userJson(
                        id = "user-9",
                        displayName = "Alex Updated",
                        profileDisplayName = "Alex Updated",
                        profileKind = "admin"
                    )
                )
            )
            server.start()
            val address = serverAddress(server)
            val cached = session(serverUrl = address, displayName = "Old", profileKind = "standard")
            val persistence = InMemorySessionPersistence(cached)
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())

            store.restore()

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/auth/me", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            val refreshed = store.session.value
            assertEquals("user-9", refreshed?.userId)
            assertEquals("Alex Updated", refreshed?.displayName)
            assertEquals("admin", refreshed?.profileKind)
            assertEquals("session-token", refreshed?.sessionToken)
            assertEquals(refreshed, persistence.read())
            assertEquals("session-token", store.current()?.sessionToken)
            assertNotNull(store.authenticatedClient())
            assertNull(store.notice.value)
        }
    }

    @Test
    fun `restore prefers profile display name over account display name and persists it`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(
                    jsonResponse(
                        200,
                        userJson(
                            id = "user-1",
                            displayName = "Account Name",
                            profileDisplayName = "Profile Name"
                        )
                    )
                )
                server.start()
                val cached = session(
                    serverUrl = serverAddress(server),
                    displayName = "Old Name"
                )
                val persistence = InMemorySessionPersistence(cached)
                val store = SessionStore(persistence, InMemoryServerAddressPreferences())

                store.restore()

                val restored = store.session.value
                assertEquals("Profile Name", restored?.displayName)
                assertEquals("Profile Name", restored?.effectiveDisplayName)
                assertEquals(restored, persistence.read())
            }
        }

    @Test
    fun `restore clears cached session and exposes expiry notice on 401`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    401,
                    """{"code":"unauthorized","message":"authentication required"}"""
                )
            )
            server.start()
            val address = serverAddress(server)
            val cached = session(serverUrl = address)
            val persistence = InMemorySessionPersistence(cached)
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())

            store.restore()

            assertNull(store.session.value)
            assertNull(store.current())
            assertNull(store.authenticatedClient())
            assertNull(persistence.read())
            assertEquals(SessionNotice.SessionExpired, store.notice.value)
        }
    }

    @Test
    fun `restore keeps cached session usable offline on network failure`() = runTest {
        val server = MockWebServer()
        server.start()
        val address = serverAddress(server)
        server.close()
        val cached = session(serverUrl = address)
        val persistence = InMemorySessionPersistence(cached)
        val store = SessionStore(persistence, InMemoryServerAddressPreferences())

        store.restore()

        assertEquals(cached, store.session.value)
        assertEquals(cached, persistence.read())
        assertEquals("session-token", store.current()?.sessionToken)
        assertEquals("device-token", store.current()?.deviceToken)
        assertNotNull(store.authenticatedClient())
        assertNull(store.notice.value)
    }

    @Test
    fun `sign out clears local state before best effort logout and tolerates failure`() = runTest {
        MockWebServer().use { server ->
            val persistence = TrackingPersistence()
            val addressPreferences = InMemoryServerAddressPreferences()
            val store = SessionStore(persistence, addressPreferences)
            val storeRef = AtomicReference(store)
            val clearedBeforeLogout = AtomicBoolean(false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    when (request.target) {
                        "/api/v1/auth/login" -> jsonResponse(
                            200,
                            loginJson(),
                            "Set-Cookie" to "mariner_session=session-token; HttpOnly; Path=/",
                            "Set-Cookie" to "mariner_device=device-token; HttpOnly; Path=/"
                        )
                        "/api/v1/auth/logout" -> {
                            val currentStore = storeRef.get()
                            clearedBeforeLogout.set(
                                currentStore.session.value == null &&
                                    currentStore.current() == null &&
                                    persistence.cleared
                            )
                            jsonResponse(500, """{"code":"internal_error","message":"offline"}""")
                        }
                        else -> MockResponse.Builder().code(404).build()
                    }
            }
            server.start()
            val address = serverAddress(server)
            store.signIn(address, "alex", "secret")

            store.signOut()

            assertTrue(clearedBeforeLogout.get())
            val loginRequest = server.takeRequest()
            val logoutRequest = server.takeRequest()
            assertEquals("/api/v1/auth/login", loginRequest.target)
            assertEquals("POST", logoutRequest.method)
            assertEquals("/api/v1/auth/logout", logoutRequest.target)
            assertEquals("Bearer session-token", logoutRequest.headers["Authorization"])
            assertEquals("device-token", logoutRequest.headers["X-Mariner-Device"])
            assertNull(store.session.value)
            assertNull(store.current())
            assertNull(store.authenticatedClient())
            assertNull(persistence.read())
            assertEquals(address, addressPreferences.restore())
            assertNull(store.notice.value)
        }
    }

    @Test
    fun `handleUnauthorized clears session and exposes expiry notice until next sign in`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(jsonResponse(200, loginJson()))
                server.enqueue(jsonResponse(200, loginJson(token = "second-token")))
                server.start()
                val persistence = InMemorySessionPersistence()
                val store = SessionStore(persistence, InMemoryServerAddressPreferences())
                val address = serverAddress(server)

                store.signIn(address, "alex", "secret")
                store.handleUnauthorized()

                assertNull(store.session.value)
                assertNull(store.current())
                assertNull(store.authenticatedClient())
                assertNull(persistence.read())
                assertEquals(SessionNotice.SessionExpired, store.notice.value)

                store.signIn(address, "alex", "secret")

                assertEquals("second-token", store.session.value?.sessionToken)
                assertEquals("second-token", persistence.read()?.sessionToken)
                assertNotNull(store.authenticatedClient())
                assertNull(store.notice.value)
            }
        }

    @Test
    fun `late sign in response cannot resurrect a signed out session`() = runTest {
        MockWebServer().use { server ->
            val loginArrived = CountDownLatch(1)
            val releaseLogin = CountDownLatch(1)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    if (request.target == "/api/v1/auth/login") {
                        loginArrived.countDown()
                        if (!releaseLogin.await(5, TimeUnit.SECONDS)) {
                            return MockResponse.Builder().code(500).build()
                        }
                        jsonResponse(
                            200,
                            loginJson(),
                            "Set-Cookie" to "mariner_session=session-token; HttpOnly; Path=/",
                            "Set-Cookie" to "mariner_device=device-token; HttpOnly; Path=/"
                        )
                    } else {
                        MockResponse.Builder().code(404).build()
                    }
            }
            server.start()
            val persistence = InMemorySessionPersistence()
            val addressPreferences = InMemoryServerAddressPreferences()
            val store = SessionStore(persistence, addressPreferences)
            val address = serverAddress(server)

            val signIn = async(Dispatchers.IO) {
                store.signIn(address, "alex", "secret")
            }
            assertTrue(loginArrived.await(5, TimeUnit.SECONDS))
            store.signOut()
            releaseLogin.countDown()
            signIn.await()

            assertNull(store.session.value)
            assertNull(store.current())
            assertNull(store.authenticatedClient())
            assertNull(persistence.read())
            assertNull(addressPreferences.restore())
            assertNull(store.notice.value)
        }
    }

    @Test
    fun `late restore response cannot resurrect a signed out session`() = runTest {
        MockWebServer().use { server ->
            val meArrived = CountDownLatch(1)
            val releaseMe = CountDownLatch(1)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    when (request.target) {
                        "/api/v1/auth/me" -> {
                            meArrived.countDown()
                            if (releaseMe.await(5, TimeUnit.SECONDS)) {
                                jsonResponse(200, userJson(displayName = "Late User"))
                            } else {
                                MockResponse.Builder().code(500).build()
                            }
                        }
                        "/api/v1/auth/logout" -> MockResponse.Builder()
                            .code(200)
                            .body("""{"status":"logged_out"}""")
                            .build()
                        else -> MockResponse.Builder().code(404).build()
                    }
            }
            server.start()
            val address = serverAddress(server)
            val cached = session(serverUrl = address)
            val persistence = InMemorySessionPersistence(cached)
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())

            val restore = async(Dispatchers.IO) { store.restore() }
            assertTrue(meArrived.await(5, TimeUnit.SECONDS))
            assertEquals(cached, store.session.value)
            val signOut = async(Dispatchers.IO) { store.signOut() }
            withContext(Dispatchers.IO) {
                withTimeout(5_000) { store.session.first { it == null } }
            }
            releaseMe.countDown()
            restore.await()
            signOut.await()

            assertNull(store.session.value)
            assertNull(store.current())
            assertNull(store.authenticatedClient())
            assertNull(persistence.read())
            assertNull(store.notice.value)
        }
    }

    @Test
    fun `restore read failure surfaces restore notice and leaves signed out`() = runTest {
        val store = SessionStore(ReadFailPersistence(), InMemoryServerAddressPreferences())

        store.restore()

        assertNull(store.session.value)
        assertNull(store.current())
        assertNull(store.authenticatedClient())
        assertEquals(SessionNotice.SessionRestoreFailed, store.notice.value)
    }

    @Test
    fun `restore client create failure exposes restore notice and leaves signed out`() = runTest {
        val invalid = session(serverUrl = "ftp://invalid.example")
        val store = SessionStore(
            InMemorySessionPersistence(invalid),
            InMemoryServerAddressPreferences()
        )

        store.restore()

        assertNull(store.session.value)
        assertNull(store.current())
        assertNull(store.authenticatedClient())
        assertEquals(SessionNotice.SessionRestoreFailed, store.notice.value)
    }

    @Test
    fun `restore refresh write failure surfaces restore notice while keeping session usable`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(jsonResponse(200, userJson(displayName = "Refreshed")))
                server.start()
                val cached = session(serverUrl = serverAddress(server), displayName = "Old")
                val persistence = ToggleWritePersistence(cached)
                persistence.failWrites = true
                val store = SessionStore(persistence, InMemoryServerAddressPreferences())

                store.restore()

                assertEquals(SessionNotice.SessionRestoreFailed, store.notice.value)
                assertEquals("Refreshed", store.session.value?.displayName)
                assertEquals(cached, persistence.read())
                assertEquals("session-token", store.current()?.sessionToken)
                assertNotNull(store.authenticatedClient())
            }
        }

    @Test
    fun `late 401 after sign out cannot restore expiry notice or session`() = runTest {
        MockWebServer().use { server ->
            val meArrived = CountDownLatch(1)
            val releaseMe = CountDownLatch(1)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    when (request.target) {
                        "/api/v1/auth/me" -> {
                            meArrived.countDown()
                            if (releaseMe.await(5, TimeUnit.SECONDS)) {
                                jsonResponse(
                                    401,
                                    """{"code":"unauthorized","message":"expired"}"""
                                )
                            } else {
                                MockResponse.Builder().code(500).build()
                            }
                        }
                        "/api/v1/auth/logout" -> MockResponse.Builder()
                            .code(200)
                            .body("""{"status":"logged_out"}""")
                            .build()
                        else -> MockResponse.Builder().code(404).build()
                    }
            }
            server.start()
            val cached = session(serverUrl = serverAddress(server))
            val persistence = InMemorySessionPersistence(cached)
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())

            val restore = async(Dispatchers.IO) { store.restore() }
            assertTrue(meArrived.await(5, TimeUnit.SECONDS))
            val signOut = async(Dispatchers.IO) { store.signOut() }
            withContext(Dispatchers.IO) {
                withTimeout(5_000) { store.session.first { it == null } }
            }
            releaseMe.countDown()
            restore.await()
            signOut.await()

            assertNull(store.session.value)
            assertNull(store.current())
            assertNull(store.authenticatedClient())
            assertNull(persistence.read())
            assertNull(store.notice.value)
        }
    }

    @Test
    fun `retained client stops sending credentials after sign out`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    200,
                    loginJson(),
                    "Set-Cookie" to "mariner_session=session-token; HttpOnly; Path=/",
                    "Set-Cookie" to "mariner_device=device-token; HttpOnly; Path=/"
                )
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("""{"status":"logged_out"}""")
                    .build()
            )
            server.enqueue(jsonResponse(200, userJson()))
            server.start()
            val store = SessionStore(
                InMemorySessionPersistence(),
                InMemoryServerAddressPreferences()
            )
            store.signIn(serverAddress(server), "alex", "secret")
            val retained = store.authenticatedClient()
            assertNotNull(retained)

            store.signOut()
            retained?.me()

            assertEquals("/api/v1/auth/login", server.takeRequest().target)
            val logoutRequest = server.takeRequest()
            assertEquals("/api/v1/auth/logout", logoutRequest.target)
            assertEquals("Bearer session-token", logoutRequest.headers["Authorization"])
            assertEquals("device-token", logoutRequest.headers["X-Mariner-Device"])
            val meRequest = server.takeRequest()
            assertEquals("/api/v1/auth/me", meRequest.target)
            assertNull(meRequest.headers["Authorization"])
            assertNull(meRequest.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `retained client stops sending credentials after handleUnauthorized`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    200,
                    loginJson(),
                    "Set-Cookie" to "mariner_session=session-token; HttpOnly; Path=/",
                    "Set-Cookie" to "mariner_device=device-token; HttpOnly; Path=/"
                )
            )
            server.enqueue(jsonResponse(200, userJson()))
            server.start()
            val store = SessionStore(
                InMemorySessionPersistence(),
                InMemoryServerAddressPreferences()
            )
            store.signIn(serverAddress(server), "alex", "secret")
            val retained = store.authenticatedClient()
            assertNotNull(retained)

            store.handleUnauthorized()
            retained?.me()

            assertEquals("/api/v1/auth/login", server.takeRequest().target)
            val meRequest = server.takeRequest()
            assertEquals("/api/v1/auth/me", meRequest.target)
            assertNull(meRequest.headers["Authorization"])
            assertNull(meRequest.headers["X-Mariner-Device"])
            assertEquals(SessionNotice.SessionExpired, store.notice.value)
        }
    }

    @Test
    fun `account switch disarms old client and new client sends new credentials`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    200,
                    loginJson(),
                    "Set-Cookie" to "mariner_session=session-token; HttpOnly; Path=/",
                    "Set-Cookie" to "mariner_device=device-token; HttpOnly; Path=/"
                )
            )
            server.enqueue(
                jsonResponse(
                    200,
                    loginJson(
                        token = "second-token",
                        user = userJson(id = "user-2", username = "other")
                    ),
                    "Set-Cookie" to "mariner_session=second-token; HttpOnly; Path=/",
                    "Set-Cookie" to "mariner_device=second-device; HttpOnly; Path=/"
                )
            )
            server.enqueue(jsonResponse(200, userJson()))
            server.enqueue(jsonResponse(200, userJson(id = "user-2", username = "other")))
            server.start()
            val store = SessionStore(
                InMemorySessionPersistence(),
                InMemoryServerAddressPreferences()
            )
            val address = serverAddress(server)

            store.signIn(address, "alex", "secret")
            val firstClient = store.authenticatedClient()
            assertNotNull(firstClient)
            store.signIn(address, "other", "secret")
            val secondClient = store.authenticatedClient()
            assertNotNull(secondClient)
            assertTrue(firstClient !== secondClient)

            firstClient?.me()
            secondClient?.me()

            assertEquals("/api/v1/auth/login", server.takeRequest().target)
            assertEquals("/api/v1/auth/login", server.takeRequest().target)
            val staleRequest = server.takeRequest()
            assertEquals("/api/v1/auth/me", staleRequest.target)
            assertNull(staleRequest.headers["Authorization"])
            assertNull(staleRequest.headers["X-Mariner-Device"])
            val currentRequest = server.takeRequest()
            assertEquals("/api/v1/auth/me", currentRequest.target)
            assertEquals("Bearer second-token", currentRequest.headers["Authorization"])
            assertEquals("second-device", currentRequest.headers["X-Mariner-Device"])
        }
    }

    private fun serverAddress(server: MockWebServer): String =
        server.url("/").toString().trimEnd('/')

    private class ToggleWritePersistence(initial: Session? = null) : SessionPersistence {
        private val delegate = InMemorySessionPersistence(initial)

        var failWrites: Boolean = false
        var clearCount: Int = 0

        override suspend fun read(): Session? = delegate.read()

        override suspend fun write(session: Session) {
            if (failWrites) throw IOException("disk full")
            delegate.write(session)
        }

        override suspend fun clear() {
            clearCount += 1
            delegate.clear()
        }
    }

    private class ReadFailPersistence : SessionPersistence {
        override suspend fun read(): Session? = throw IOException("read failed")

        override suspend fun write(session: Session) = Unit

        override suspend fun clear() = Unit
    }

    private class TrackingPersistence(initial: Session? = null) : SessionPersistence {
        private val delegate = InMemorySessionPersistence(initial)

        @Volatile
        var cleared: Boolean = false

        override suspend fun read(): Session? = delegate.read()

        override suspend fun write(session: Session) {
            cleared = false
            delegate.write(session)
        }

        override suspend fun clear() {
            cleared = true
            delegate.clear()
        }
    }

    private fun session(
        serverUrl: String,
        sessionToken: String = "session-token",
        deviceToken: String? = "device-token",
        userId: String = "user-1",
        username: String = "alex",
        displayName: String? = "Alex",
        isAdmin: Boolean = true,
        profileKind: String = "standard"
    ) = Session(
        serverUrl = serverUrl,
        sessionToken = sessionToken,
        deviceToken = deviceToken,
        userId = userId,
        username = username,
        displayName = displayName,
        isAdmin = isAdmin,
        profileKind = profileKind
    )

    @Test
    fun `restore maps additive profile fields from me and persists them`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    200,
                    userJson(
                        profileId = "profile-7",
                        avatarKey = "12-1",
                        maxContentRating = "PG-13",
                        themeId = "theme-2"
                    )
                )
            )
            server.start()
            val cached = session(serverUrl = serverAddress(server))
            val persistence = InMemorySessionPersistence(cached)
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())

            store.restore()

            val restored = store.session.value
            assertEquals("profile-7", restored?.profileId)
            assertEquals("12-1", restored?.avatarKey)
            assertEquals("PG-13", restored?.maxContentRating)
            assertEquals("theme-2", restored?.themeId)
            assertEquals(restored, persistence.read())
        }
    }

    @Test
    fun `applyProfile updates and persists the active session with a profile id fence`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, loginJson()))
            server.start()
            val persistence = InMemorySessionPersistence()
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())
            store.signIn(serverAddress(server), "alex", "secret")

            val updated = UserProfile(
                id = "profile-1",
                displayName = "Renamed",
                kind = "kid",
                avatarKey = "9",
                maxContentRating = "PG",
                themeId = "theme-3"
            )

            assertTrue(store.applyProfile(updated, expectedProfileId = "profile-1"))
            val applied = store.session.value
            assertEquals("Renamed", applied?.displayName)
            assertEquals("Renamed", applied?.effectiveDisplayName)
            assertEquals("kid", applied?.profileKind)
            assertEquals("9", applied?.avatarKey)
            assertEquals("PG", applied?.maxContentRating)
            assertEquals("theme-3", applied?.themeId)
            assertEquals("session-token", applied?.sessionToken)
            assertEquals(applied, persistence.read())

            val beforeMismatch = store.session.value
            assertTrue(!store.applyProfile(updated.copy(displayName = "Other"), "profile-2"))
            assertTrue(!store.applyProfile(updated.copy(id = "profile-9"), "profile-1"))
            assertEquals(beforeMismatch, store.session.value)
            assertEquals(beforeMismatch, persistence.read())

            store.handleUnauthorized()
            assertTrue(!store.applyProfile(updated, expectedProfileId = "profile-1"))
            assertNull(store.session.value)
            assertNull(persistence.read())
        }
    }

    @Test
    fun `applyProfile persistence failure keeps updated session and exposes notice`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, loginJson()))
            server.start()
            val persistence = ToggleWritePersistence()
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())
            store.signIn(serverAddress(server), "alex", "secret")
            persistence.failWrites = true

            val updated = UserProfile(
                id = "profile-1",
                displayName = "Offline Rename",
                kind = "standard"
            )
            assertTrue(store.applyProfile(updated, expectedProfileId = "profile-1"))

            assertEquals("Offline Rename", store.session.value?.displayName)
            assertEquals("Alex", persistence.read()?.displayName)
            assertEquals(SessionNotice.SessionNotSaved, store.notice.value)
            assertNotNull(store.authenticatedClient())
        }
    }

    @Test
    fun `applyProfile success clears a stale notice after storage recovers`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, loginJson()))
            server.start()
            val persistence = ToggleWritePersistence()
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())
            store.signIn(serverAddress(server), "alex", "secret")
            persistence.failWrites = true
            val updated = UserProfile(
                id = "profile-1",
                displayName = "First Rename",
                kind = "standard"
            )
            assertTrue(store.applyProfile(updated, expectedProfileId = "profile-1"))
            assertEquals(SessionNotice.SessionNotSaved, store.notice.value)

            persistence.failWrites = false
            assertTrue(
                store.applyProfile(updated.copy(displayName = "Second Rename"), "profile-1")
            )

            assertNull(store.notice.value)
            assertEquals("Second Rename", persistence.read()?.displayName)
        }
    }

    @Test
    fun `sign out clears a stale signed in notice so login does not show it`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, loginJson()))
            server.enqueue(jsonResponse(200, """{"status":"logged_out"}"""))
            server.start()
            val persistence = ToggleWritePersistence()
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())
            store.signIn(serverAddress(server), "alex", "secret")
            persistence.failWrites = true
            assertTrue(
                store.applyProfile(
                    UserProfile("profile-1", "Offline Rename", "standard"),
                    expectedProfileId = "profile-1"
                )
            )
            assertEquals(SessionNotice.SessionNotSaved, store.notice.value)

            store.signOut()

            assertNull(store.session.value)
            assertNull(store.notice.value)
        }
    }

    @Test
    fun `applyProfile fence rejects a matching profile id from another server or account`() =
        runTest {
            MockWebServer().use { serverA ->
                MockWebServer().use { serverB ->
                    serverA.enqueue(
                        jsonResponse(
                            200,
                            loginJson(user = userJson(id = "user-1", username = "alex"))
                        )
                    )
                    serverB.enqueue(
                        jsonResponse(
                            200,
                            loginJson(
                                token = "second-token",
                                user = userJson(id = "user-1", username = "alex")
                            )
                        )
                    )
                    serverA.start()
                    serverB.start()
                    val persistence = InMemorySessionPersistence()
                    val store = SessionStore(persistence, InMemoryServerAddressPreferences())
                    val addressA = serverAddress(serverA)
                    val addressB = serverAddress(serverB)

                    store.signIn(addressA, "alex", "secret")
                    val activeA = checkNotNull(store.session.value)
                    val fenceA = SessionProfileFence.from(activeA)
                    assertEquals("profile-1", fenceA.profileId)
                    val updated = UserProfile(
                        id = "profile-1",
                        displayName = "Cross Server",
                        kind = "standard"
                    )
                    assertTrue(!store.applyProfile(updated, fenceA.copy(userId = "user-2")))
                    assertTrue(!store.applyProfile(updated, fenceA.copy(profileId = "profile-2")))
                    assertTrue(
                        !store.applyProfile(updated, fenceA.copy(serverUrl = addressB.trimEnd('/')))
                    )

                    store.signIn(addressB, "alex", "secret")
                    val activeB = checkNotNull(store.session.value)
                    assertTrue(activeB.serverUrl != activeA.serverUrl)
                    assertTrue(activeA.profileId == activeB.profileId)
                    val before = persistence.read()
                    assertTrue(!store.applyProfile(updated, fenceA))
                    assertEquals(activeB, store.session.value)
                    assertEquals(before, persistence.read())
                }
            }
        }

    @Test
    fun `applyProfile rejects a stale profile after an account switch`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, loginJson()))
            server.enqueue(
                jsonResponse(
                    200,
                    loginJson(
                        token = "second-token",
                        user = userJson(
                            id = "user-2",
                            username = "other",
                            displayName = "Other",
                            profileDisplayName = "Other",
                            isAdmin = false,
                            profileId = "profile-2"
                        )
                    )
                )
            )
            server.start()
            val persistence = InMemorySessionPersistence()
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())
            val address = serverAddress(server)
            store.signIn(address, "alex", "secret")
            store.signIn(address, "other", "secret")

            val stale = UserProfile("profile-1", "Stale", "standard")
            assertTrue(!store.applyProfile(stale, expectedProfileId = "profile-1"))
            assertEquals("other", store.session.value?.username)
            assertEquals("Other", store.session.value?.displayName)
            assertEquals("second-token", store.session.value?.sessionToken)
        }
    }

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

    private fun loginJson(token: String = "session-token", user: String = userJson()): String =
        """{"token":"$token","user":$user}"""

    private fun userJson(
        id: String = "user-1",
        username: String = "alex",
        displayName: String? = "Alex",
        profileDisplayName: String? = null,
        isAdmin: Boolean = true,
        profileKind: String = "standard",
        profileId: String = "profile-1",
        avatarKey: String? = null,
        maxContentRating: String? = null,
        themeId: String? = null
    ): String {
        val displayNameField = displayName?.let { """"display_name":"$it",""" } ?: ""
        val avatarField = avatarKey?.let { """"avatar_key":"$it",""" } ?: ""
        val ratingField = maxContentRating?.let {
            """"max_content_rating":"$it","""
        } ?: ""
        val themeField = themeId?.let { """"theme_id":"$it",""" } ?: ""
        val profileName = profileDisplayName ?: displayName ?: "Alex"
        return """{"id":"$id","username":"$username",$displayNameField""" +
            """"is_admin":$isAdmin,"profile":{"id":"$profileId",""" +
            """"display_name":"$profileName","kind":"$profileKind",""" +
            """$avatarField$ratingField$themeField"created_at":1704067200,""" +
            """"updated_at":1704067300}}"""
    }
}
