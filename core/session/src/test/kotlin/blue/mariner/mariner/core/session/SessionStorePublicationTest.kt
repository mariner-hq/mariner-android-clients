package blue.mariner.mariner.core.session

import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.UserProfile
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockWebServer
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
            val cached = session(serverAddress(server), profileId = "profile-1")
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
        validateImmediately(restore = true)
    }

    @Test
    fun `sign in immediate validation does not trigger false expiry`() = runTest {
        validateImmediately(restore = false)
    }

    private suspend fun validateImmediately(restore: Boolean) = coroutineScope {
        MockWebServer().use { server ->
            if (!restore) server.enqueue(loginResponse())
            val me = jsonResponse(200, userJson(displayName = "Refreshed"))
            server.enqueue(me)
            if (restore) server.enqueue(me)
            server.start()
            val address = serverAddress(server)
            val cached = if (restore) session(address, profileId = "profile-1") else null
            val fixture = SessionStoreFixture(cached)
            val store = fixture.store
            val validation = async(Dispatchers.Unconfined) {
                store.session.first { it != null }
                try {
                    store.validateSession()
                } catch (expired: MarinerError.Unauthorized) {
                    store.handleUnauthorized()
                    throw expired
                }
            }
            if (restore) store.restore() else store.signIn(address, "alex", "secret")
            withRealTimeout { validation.await() }

            assertNotNull(store.session.value)
            assertNull(store.notice.value)
            if (restore) assertEquals("Refreshed", store.session.value?.displayName)
            assertNotNull(store.authenticatedClient())
            assertEquals("session-token", store.current()?.sessionToken)
            assertEquals(store.session.value, fixture.persistence.read())
            assertEquals(2, server.requestCount)
            if (!restore) assertEquals("/api/v1/auth/login", server.takeRequest().target)
            repeat(if (restore) 2 else 1) {
                val request = server.takeRequest()
                assertEquals("/api/v1/auth/me", request.target)
                assertEquals("Bearer session-token", request.headers["Authorization"])
                assertEquals("device-token", request.headers["X-Mariner-Device"])
            }
        }
    }

    @Test
    fun `profile metadata refresh keeps the same owner visible to immediate collectors`() =
        runTest {
            withSignedInStore { fixture ->
                val first = fixture.store.authenticatedClient()
                assertNotNull(first)
                val updated = UserProfile(
                    id = "profile-1",
                    displayName = "Renamed",
                    kind = "kid",
                    avatarKey = "9",
                    maxContentRating = "PG",
                    themeId = "theme-3"
                )
                fixture.atPublication({ it?.displayName == "Renamed" }, {
                    assertTrue(fixture.store.applyProfile(updated, expectedProfileId = "profile-1"))
                }) {
                    assertSame(first, fixture.store.authenticatedClient())
                    assertSame(first, fixture.store.themeBootClient())
                    assertEquals("session-token", fixture.store.current()?.sessionToken)
                    assertEquals("device-token", fixture.store.current()?.deviceToken)
                    assertEquals("session-token", fixture.retained.current()?.sessionToken)
                    assertEquals("device-token", fixture.retained.current()?.deviceToken)
                }
                assertEquals("Renamed", fixture.store.session.value?.displayName)
                assertEquals("kid", fixture.store.session.value?.profileKind)
                assertSame(first, fixture.store.authenticatedClient())
            }
        }

    @Test
    fun `account switch fences retained client at immediate publication`() = runTest {
        withSignedInStore { fixture ->
            fixture.server.enqueue(secondAccountLogin())
            fixture.atPublication({ it?.username == "other" }, {
                fixture.store.signIn(fixture.address, "other", "secret")
            }) {
                assertNull(fixture.retained.current())
                val newCredentials = fixture.factory.providers.last().current()
                assertEquals("second-token", newCredentials?.sessionToken)
                assertEquals("second-device", newCredentials?.deviceToken)
                assertSame(fixture.factory.clients.last(), fixture.store.authenticatedClient())
                assertEquals("second-token", fixture.store.current()?.sessionToken)
                assertEquals("second-device", fixture.store.current()?.deviceToken)
            }
            assertNull(fixture.retained.current())
            assertEquals("other", fixture.store.session.value?.username)
            assertSame(fixture.factory.clients.last(), fixture.store.authenticatedClient())
        }
    }

    @Test
    fun `sign out clears retained client before published signed out state`() = runTest {
        withSignedInStore { fixture ->
            fixture.server.enqueue(jsonResponse(200, """{"status":"logged_out"}"""))
            fixture.assertClearedOnPublication(fixture.store::signOut)
            assertEquals("/api/v1/auth/login", fixture.server.takeRequest().target)
            val logout = fixture.server.takeRequest()
            assertEquals("/api/v1/auth/logout", logout.target)
            assertEquals("Bearer session-token", logout.headers["Authorization"])
            assertEquals("device-token", logout.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `handleUnauthorized clears retained client before published signed out state`() = runTest {
        withSignedInStore { fixture ->
            fixture.assertClearedOnPublication(fixture.store::handleUnauthorized)
            assertEquals(SessionNotice.SessionExpired, fixture.store.notice.value)
        }
    }

    @Test
    fun `cancelled restore keeps cached session active and sign out clears it`() = runTest {
        MockWebServer().use { server ->
            val gate = SessionRequestGate("/api/v1/auth/me")
            server.dispatcher = gate
            server.enqueue(jsonResponse(200, userJson(displayName = "Late")))
            server.enqueue(jsonResponse(200, """{"status":"logged_out"}"""))
            server.enqueue(jsonResponse(200, userJson()))
            server.start()
            val cached = session(serverAddress(server), profileId = "profile-1")
            val fixture = SessionStoreFixture(cached)
            val store = fixture.store
            assertNull(store.authenticatedClient())
            var activeClient: MarinerApiClient? = null
            gate.duringRequest(store::restore) { restore ->
                assertEquals(cached, store.session.value)
                activeClient = checkNotNull(store.authenticatedClient())
                restore.cancel()
            }
            assertEquals(cached, store.session.value)
            assertEquals(cached, fixture.persistence.read())
            assertNull(store.notice.value)
            assertEquals("session-token", store.current()?.sessionToken)
            assertSame(activeClient, store.authenticatedClient())
            store.signOut()
            fixture.assertSignedOut()
            checkNotNull(activeClient).me()
            assertEquals("/api/v1/auth/me", server.takeRequest().target)
            val logout = server.takeRequest()
            assertEquals("/api/v1/auth/logout", logout.target)
            assertEquals("Bearer session-token", logout.headers["Authorization"])
            assertEquals("device-token", logout.headers["X-Mariner-Device"])
            val retainedMe = server.takeRequest()
            assertEquals("/api/v1/auth/me", retainedMe.target)
            assertNull(retainedMe.headers["Authorization"])
            assertNull(retainedMe.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `cancelled sign in keeps prior account and its retained client credentials`() = runTest {
        val gate = SessionRequestGate("/api/v1/auth/login")
        withSignedInStore(gate) { fixture ->
            fixture.server.enqueue(secondAccountLogin())
            val first = fixture.store.authenticatedClient()
            gate.duringRequest({ fixture.store.signIn(fixture.address, "other", "secret") }) {
                it.cancel()
            }
            assertEquals("alex", fixture.store.session.value?.username)
            assertEquals("session-token", fixture.store.session.value?.sessionToken)
            assertEquals("alex", fixture.persistence.read()?.username)
            assertSame(first, fixture.store.authenticatedClient())
            assertEquals("session-token", fixture.retained.current()?.sessionToken)
            assertEquals("device-token", fixture.retained.current()?.deviceToken)
            assertEquals(3, fixture.factory.providers.size)
        }
    }

    private suspend fun withSignedInStore(
        gate: SessionRequestGate? = null,
        block: suspend (SignedInStore) -> Unit
    ) {
        MockWebServer().use { server ->
            if (gate != null) server.dispatcher = gate
            server.enqueue(loginResponse())
            server.start()
            val fixture = SignedInStore(server)
            fixture.store.signIn(fixture.address, "alex", "secret")
            assertNotNull(fixture.store.authenticatedClient())
            block(fixture)
        }
    }

    private class SignedInStore(val server: MockWebServer) {
        val address = serverAddress(server)
        val factory = RecordingClientFactory()
        val persistence = InMemorySessionPersistence()
        val store = SessionStore(persistence, InMemoryServerAddressPreferences(), factory)
        val retained: AuthCredentialsProvider get() = factory.providers[1]

        // Unconfined is deliberate: inspect the owner synchronously at emission,
        // before the writer can perform any follow-up mutations.
        suspend fun atPublication(
            matches: (Session?) -> Boolean,
            change: suspend () -> Unit,
            inspect: suspend () -> Unit
        ) = coroutineScope {
            val observation = async(Dispatchers.Unconfined) {
                store.session.first { matches(it) }
                inspect()
            }
            change()
            withRealTimeout { observation.await() }
        }

        suspend fun assertClearedOnPublication(clear: suspend () -> Unit) {
            atPublication({ it == null }, clear) {
                assertNull(store.authenticatedClient())
                assertNull(store.current())
                assertNull(retained.current())
            }
            assertNull(store.authenticatedClient())
            assertNull(store.current())
            assertNull(persistence.read())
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
}
