package blue.mariner.mariner.core.session

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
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
                server.enqueue(loginResponse("first-token", "first-device"))
                server.enqueue(loginResponse("second-token", "second-device"))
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
        runTest {
            MockWebServer().use { server ->
                server.enqueue(loginResponse("first-token", "first-device"))
                server.enqueue(loginResponse("second-token", "second-device"))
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

                var staleResult: SessionSignOutResult? = null
                val staleSignOut = launch(start = CoroutineStart.UNDISPATCHED) {
                    staleResult = store.acceptSignOut(firstFence)
                }
                releaseWrite.complete(Unit)
                secondSignIn.await()
                staleSignOut.join()

                assertEquals(SessionSignOutResult.Stale, staleResult)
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
    fun `accepted sign out returns outgoing session and defers best effort remote completion`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(loginResponse("session-token", "device-token"))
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
