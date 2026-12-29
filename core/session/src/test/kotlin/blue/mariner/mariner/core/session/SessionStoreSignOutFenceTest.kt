package blue.mariner.mariner.core.session

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionStoreSignOutFenceTest {
    @Test
    fun `stale fence is rejected after same-user re-login without clearing or logging out`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(
                    loginResponse(
                        token = "first-token",
                        deviceToken = "first-device"
                    )
                )
                server.enqueue(
                    loginResponse(
                        token = "second-token",
                        deviceToken = "second-device"
                    )
                )
                server.start()
                val persistence = InMemorySessionPersistence()
                val store = SessionStore(persistence, InMemoryServerAddressPreferences())
                val address = serverAddress(server)

                store.signIn(address, "alex", "secret")
                val firstFence = checkNotNull(store.currentSignOutFence())
                assertFalse(firstFence.toString().contains("first-token"))
                assertFalse(firstFence.toString().contains("first-device"))
                server.takeRequest()

                store.signIn(address, "alex", "secret")
                val secondFence = checkNotNull(store.currentSignOutFence())
                assertNotEquals(firstFence, secondFence)
                assertEquals("user-1", secondFence.userId)
                assertEquals(address, secondFence.serverUrl)
                server.takeRequest()
                val secondSession = checkNotNull(persistence.read())
                assertEquals("second-token", secondSession.sessionToken)

                val stale = store.acceptSignOut(firstFence)

                assertEquals(SessionSignOutResult.Stale, stale)
                assertEquals(secondSession, store.session.value)
                assertEquals("second-token", store.current()?.sessionToken)
                assertEquals("second-device", store.current()?.deviceToken)
                assertNotNull(store.authenticatedClient())
                assertEquals(secondSession, persistence.read())
                assertNull(store.notice.value)
                assertEquals(2, server.requestCount)

                server.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .body("""{"status":"logged_out"}""")
                        .build()
                )
                val accepted = store.acceptSignOut(secondFence)
                assertTrue(accepted is SessionSignOutResult.Accepted)
                accepted as SessionSignOutResult.Accepted
                accepted.completeRemote()
                accepted.throwIfLocalClearFailed()
                val logoutRequest = server.takeRequest()
                assertEquals("/api/v1/auth/logout", logoutRequest.target)
                assertEquals(
                    "Bearer second-token",
                    logoutRequest.headers["Authorization"]
                )
                assertEquals("second-device", logoutRequest.headers["X-Mariner-Device"])
                assertNull(store.session.value)
                assertNull(store.currentSignOutFence())
                assertNull(store.current())
                assertNull(store.authenticatedClient())
                assertNull(persistence.read())
                assertNull(store.notice.value)
            }
        }

    @Test
    fun `fenced sign out waiting for mutation lock rejects switched session without clearing`() =
        assertReplacementSurvives { store, fence ->
            assertEquals(SessionSignOutResult.Stale, store.acceptSignOut(fence))
        }

    @Test
    fun `request expiry queued behind same user sign in is rejected under the lock`() =
        assertReplacementSurvives { store, fence ->
            assertFalse(store.handleUnauthorized(fence))
        }

    @Test
    fun `legacy expiry queued behind same user sign in preserves the new owner`() =
        assertReplacementSurvives { store, _ -> store.handleUnauthorized() }

    private fun assertReplacementSurvives(
        operation: suspend (SessionStore, SessionSignOutFence) -> Unit
    ) = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                loginResponse(
                    token = "first-token",
                    deviceToken = "first-device"
                )
            )
            server.enqueue(
                loginResponse(
                    token = "second-token",
                    deviceToken = "second-device"
                )
            )
            server.start()
            val persistence = TestSessionPersistence()
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())
            val address = serverAddress(server)

            store.signIn(address, "alex", "secret")
            val firstFence = checkNotNull(store.currentSignOutFence())
            server.takeRequest()

            val writeEntered = CompletableDeferred<Unit>()
            val releaseWrite = CompletableDeferred<Unit>()
            persistence.beforeWrite = {
                writeEntered.complete(Unit)
                releaseWrite.await()
            }
            val secondSignIn = async(Dispatchers.IO) {
                store.signIn(address, "alex", "secret")
            }
            writeEntered.await()

            // Dispatch while the original owner is still visible and the new write
            // holds the mutex. A check performed only before locking would pass.
            assertEquals(firstFence, store.currentSignOutFence())
            val queued = launch(start = CoroutineStart.UNDISPATCHED) {
                operation(store, firstFence)
            }
            assertFalse(queued.isCompleted)
            releaseWrite.complete(Unit)
            secondSignIn.await()
            queued.join()

            val switched = checkNotNull(store.session.value)
            assertEquals("second-token", switched.sessionToken)
            assertEquals("second-device", switched.deviceToken)
            assertEquals("second-token", persistence.read()?.sessionToken)
            assertEquals("second-token", store.current()?.sessionToken)
            assertNotNull(store.authenticatedClient())
            assertEquals(0, persistence.clearCount)
            assertNull(store.notice.value)
            assertEquals(2, server.requestCount)
            assertNotEquals(firstFence, store.currentSignOutFence())
        }
    }

    @Test
    fun `expiry of published owner does not invalidate a newer login awaiting its response`() =
        runTest {
            MockWebServer().use { server ->
                val release = CountDownLatch(1)
                val started = CompletableDeferred<Unit>()
                server.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        if (request.target == "/api/v1/auth/me") {
                            return MockResponse.Builder().code(503).build()
                        }
                        started.complete(Unit)
                        check(release.await(5, TimeUnit.SECONDS))
                        return loginResponse("new-token", "new-device")
                    }
                }
                server.start()
                val address = serverAddress(server)
                val persistence = InMemorySessionPersistence(
                    Session(address, "old-token", userId = "user-1", username = "alex")
                )
                val store = SessionStore(persistence, InMemoryServerAddressPreferences())
                store.restore()
                val fence = checkNotNull(store.currentSignOutFence())
                val login = async(Dispatchers.IO) { store.signIn(address, "alex", "secret") }
                started.await()
                try {
                    assertTrue(store.handleUnauthorized(fence))
                    assertNull(store.session.value)
                    assertEquals(SessionNotice.SessionExpired, store.notice.value)
                } finally {
                    release.countDown()
                }
                login.await()
                assertEquals("new-token", store.current()?.sessionToken)
                assertEquals(store.session.value, persistence.read())
                assertNull(store.notice.value)
            }
        }

    @Test
    fun `matching expiry clears once and a replay cannot recreate the notice`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(loginResponse("token", "device"))
            server.start()
            val persistence = TestSessionPersistence()
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())
            store.signIn(serverAddress(server), "alex", "secret")
            val fence = checkNotNull(store.currentSignOutFence())
            assertTrue(store.handleUnauthorized(fence))
            assertEquals(SessionNotice.SessionExpired, store.notice.value)
            assertNull(store.current())
            assertNull(store.authenticatedClient())
            assertNull(store.session.value)
            assertNull(persistence.read())
            store.clearNotice()
            assertFalse(store.handleUnauthorized(fence))
            assertNull(store.notice.value)
            assertEquals(1, persistence.clearCount)
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `accepted sign out returns outgoing session and defers best effort remote completion`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(
                    loginResponse(
                        token = "session-token",
                        deviceToken = "device-token"
                    )
                )
                server.enqueue(
                    MockResponse.Builder()
                        .code(500)
                        .body("""{"code":"internal_error","message":"offline"}""")
                        .build()
                )
                server.start()
                val persistence = InMemorySessionPersistence()
                val store = SessionStore(persistence, InMemoryServerAddressPreferences())
                val address = serverAddress(server)

                store.signIn(address, "alex", "secret")
                val fence = checkNotNull(store.currentSignOutFence())
                server.takeRequest()

                val accepted = store.acceptSignOut(fence)

                assertTrue(accepted is SessionSignOutResult.Accepted)
                accepted as SessionSignOutResult.Accepted
                assertEquals("user-1", accepted.outgoing?.userId)
                assertNull(store.session.value)
                assertNull(store.currentSignOutFence())
                assertNull(store.current())
                assertNull(store.authenticatedClient())
                assertNull(store.notice.value)
                assertNull(persistence.read())
                assertEquals(1, server.requestCount)

                accepted.completeRemote()
                accepted.throwIfLocalClearFailed()
                val logoutRequest = server.takeRequest()
                assertEquals("/api/v1/auth/logout", logoutRequest.target)
                assertEquals(2, server.requestCount)

                assertEquals(SessionSignOutResult.Stale, store.acceptSignOut(fence))
                assertEquals(2, server.requestCount)
            }
        }
}
