package blue.mariner.mariner.core.session

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.UserProfile
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.test.runTest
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
    fun `cold worker restores only its owner and cannot replace or resurrect a login`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, userJson()))
            server.start()
            val cached = session(serverUrl = serverAddress(server))
            val fixture = SessionStoreFixture(cached)
            val store = fixture.store
            store.restoreForWork { it.userId == "other" }
            assertNull(store.session.value)
            store.restoreForWork { it.userId == cached.userId }
            val owner = requireNotNull(store.currentSignOutFence())
            store.restoreForWork { true }
            assertEquals(owner, store.currentSignOutFence())
            store.handleUnauthorized(owner)
            fixture.persistence.write(cached)
            store.restoreForWork { true }
            assertNull(store.session.value)
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `sign in persists session remembers normalized address and exposes authenticated client`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(loginResponse())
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
            server.enqueue(jsonResponse(200, loginJson()))
            server.enqueue(jsonResponse(200, userJson()))
            server.enqueue(
                jsonResponse(
                    401,
                    """{"code":"unauthorized","message":"authentication required"}"""
                )
            )
            server.start()
            val store = SessionStoreFixture().store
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
            val fixture = SessionStoreFixture()
            val store = fixture.store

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
            fixture.assertSignedOut()
            assertNull(fixture.addressPreferences.restore())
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
            val fixture = SessionStoreFixture()
            val store = fixture.store

            val error = runCatching {
                store.signIn(serverAddress(server), "alex", "wrong")
            }.exceptionOrNull()

            assertEquals(
                MarinerError.Server(401, "invalid username or password", "unauthorized"),
                error
            )
            fixture.assertSignedOut()
            assertNull(fixture.addressPreferences.restore())
        }
    }

    @Test
    fun `persistence write failure clears previous account and exposes typed notice`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, userJson()))
            server.enqueue(jsonResponse(200, loginJson()))
            server.start()
            val address = serverAddress(server)
            val previous = session(serverUrl = address, username = "old", displayName = "Old")
            val fixture = SessionStoreFixture(previous)
            val store = fixture.store

            store.restore()
            assertEquals("session-token", store.current()?.sessionToken)
            fixture.persistence.failWrites = true

            val error = runCatching {
                store.signIn(address, "alex", "secret")
            }.exceptionOrNull()

            assertTrue(error is SessionStorageException)
            assertTrue(error?.cause is IOException)
            fixture.assertSignedOut(SessionNotice.SessionNotSaved)
            assertEquals(1, fixture.persistence.clearCount)
            assertNull(fixture.addressPreferences.restore())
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
            val fixture = SessionStoreFixture(cached)
            val store = fixture.store

            store.restore()

            fixture.assertSignedOut(SessionNotice.SessionExpired)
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
            val persistence = TestSessionPersistence()
            val addressPreferences = InMemoryServerAddressPreferences()
            val store = SessionStore(persistence, addressPreferences)
            val clearedBeforeLogout = AtomicBoolean(false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    when (request.target) {
                        "/api/v1/auth/login" -> loginResponse()
                        "/api/v1/auth/logout" -> {
                            clearedBeforeLogout.set(
                                store.session.value == null &&
                                    store.current() == null &&
                                    persistence.clearCount == 1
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
                val fixture = SessionStoreFixture()
                val store = fixture.store
                val address = serverAddress(server)

                store.signIn(address, "alex", "secret")
                store.handleUnauthorized()

                fixture.assertSignedOut(SessionNotice.SessionExpired)

                store.signIn(address, "alex", "secret")

                assertEquals("second-token", store.session.value?.sessionToken)
                assertEquals("second-token", fixture.persistence.read()?.sessionToken)
                assertNotNull(store.authenticatedClient())
                assertNull(store.notice.value)
            }
        }

    @Test
    fun `late sign in response cannot resurrect a signed out session`() = runTest {
        MockWebServer().use { server ->
            val gate = SessionRequestGate("/api/v1/auth/login")
            server.dispatcher = gate
            server.enqueue(loginResponse())
            server.start()
            val fixture = SessionStoreFixture()
            gate.duringRequest({ fixture.store.signIn(serverAddress(server), "alex", "secret") }) {
                fixture.store.signOut()
            }
            fixture.assertSignedOut()
            assertNull(fixture.addressPreferences.restore())
        }
    }

    @Test
    fun `late restore response cannot resurrect a signed out session`() = runTest {
        signOutDuringRestore(jsonResponse(200, userJson(displayName = "Late User")))
    }

    @Test
    fun `restore read failure surfaces restore notice and leaves signed out`() = runTest {
        val fixture = SessionStoreFixture()
        fixture.persistence.failReads = true
        val store = fixture.store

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
                val persistence = TestSessionPersistence(cached)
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
        signOutDuringRestore(jsonResponse(401, """{"code":"unauthorized","message":"expired"}"""))
    }

    private suspend fun signOutDuringRestore(response: MockResponse) {
        MockWebServer().use { server ->
            val gate = SessionRequestGate("/api/v1/auth/me")
            server.dispatcher = gate
            server.enqueue(response)
            server.enqueue(jsonResponse(200, """{"status":"logged_out"}"""))
            server.start()
            val cached = session(serverAddress(server))
            val fixture = SessionStoreFixture(cached)
            gate.duringRequest(fixture.store::restore) {
                assertEquals(cached, fixture.store.session.value)
                fixture.store.signOut()
            }
            fixture.assertSignedOut()
            assertEquals("/api/v1/auth/me", server.takeRequest().target)
            assertEquals("/api/v1/auth/logout", server.takeRequest().target)
        }
    }

    @Test
    fun `late restore metadata cannot overwrite a profile saved during validation`() = runTest {
        val fixture = editProfileDuringRestore(jsonResponse(200, userJson(displayName = "Earlier")))
        val store = fixture.store
        assertEquals("New name", store.session.value?.displayName)
        assertEquals("kid", store.session.value?.profileKind)
        assertEquals(store.session.value, fixture.persistence.read())
        assertEquals("session-token", store.current()?.sessionToken)
        assertNull(store.notice.value)
    }

    @Test
    fun `restore 401 still expires the same owner after a profile edit`() = runTest {
        val response = jsonResponse(401, """{"code":"unauthorized","message":"expired"}""")
        editProfileDuringRestore(response).assertSignedOut(SessionNotice.SessionExpired)
    }

    private suspend fun editProfileDuringRestore(response: MockResponse): SessionStoreFixture =
        MockWebServer().use { server ->
            val gate = SessionRequestGate("/api/v1/auth/me")
            server.dispatcher = gate
            server.enqueue(response)
            server.start()
            val cached = session(serverAddress(server), profileId = "profile-1")
            val fixture = SessionStoreFixture(cached)
            gate.duringRequest(fixture.store::restore) {
                val profile = UserProfile("profile-1", "New name", "kid")
                assertTrue(fixture.store.applyProfile(profile, SessionProfileFence.from(cached)))
            }
            fixture
        }

    @Test
    fun `retained client stops sending credentials after sign out`() = runTest {
        verifyRetainedClientAfterClear(expired = false)
    }

    @Test
    fun `retained client stops sending credentials after handleUnauthorized`() = runTest {
        verifyRetainedClientAfterClear(expired = true)
    }

    private suspend fun verifyRetainedClientAfterClear(expired: Boolean) {
        MockWebServer().use { server ->
            server.enqueue(loginResponse())
            if (!expired) server.enqueue(jsonResponse(200, """{"status":"logged_out"}"""))
            server.enqueue(jsonResponse(200, userJson()))
            server.start()
            val fixture = SessionStoreFixture()
            val store = fixture.store
            store.signIn(serverAddress(server), "alex", "secret")
            val retained = checkNotNull(store.authenticatedClient())

            if (expired) store.handleUnauthorized() else store.signOut()
            retained.me()

            fixture.assertSignedOut(if (expired) SessionNotice.SessionExpired else null)
            assertEquals("/api/v1/auth/login", server.takeRequest().target)
            if (!expired) {
                val logout = server.takeRequest()
                assertEquals("/api/v1/auth/logout", logout.target)
                assertEquals("Bearer session-token", logout.headers["Authorization"])
                assertEquals("device-token", logout.headers["X-Mariner-Device"])
            }
            val meRequest = server.takeRequest()
            assertEquals("/api/v1/auth/me", meRequest.target)
            assertNull(meRequest.headers["Authorization"])
            assertNull(meRequest.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `account switch disarms old client and new client sends new credentials`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(loginResponse())
            server.enqueue(secondAccountLogin())
            server.enqueue(jsonResponse(200, userJson()))
            server.enqueue(jsonResponse(200, userJson(id = "user-2", username = "other")))
            server.start()
            val store = SessionStoreFixture().store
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
            val persistence = TestSessionPersistence()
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
            val persistence = TestSessionPersistence()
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
            val persistence = TestSessionPersistence()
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
}
