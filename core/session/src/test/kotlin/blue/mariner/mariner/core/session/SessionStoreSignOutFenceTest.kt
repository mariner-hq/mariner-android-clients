package blue.mariner.mariner.core.session

import java.util.concurrent.atomic.AtomicBoolean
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
                val persistence = GatedWritePersistence()
                val store = SessionStore(persistence, InMemoryServerAddressPreferences())
                val address = serverAddress(server)

                store.signIn(address, "alex", "secret")
                val firstFence = checkNotNull(store.currentSignOutFence())
                server.takeRequest()

                persistence.gateNextWrite = true
                val secondSignIn = async(Dispatchers.IO) {
                    store.signIn(address, "alex", "secret")
                }
                persistence.writeEntered.await()

                var staleResult: SessionSignOutResult? = null
                val staleSignOut = launch(start = CoroutineStart.UNDISPATCHED) {
                    staleResult = store.acceptSignOut(firstFence)
                }
                persistence.releaseWrite.complete(Unit)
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

    private class GatedWritePersistence : SessionPersistence {
        private val delegate = InMemorySessionPersistence()
        val writeEntered = CompletableDeferred<Unit>()
        val releaseWrite = CompletableDeferred<Unit>()
        var gateNextWrite = false
        var clearCount = 0
        private val gating = AtomicBoolean(false)

        override suspend fun read(): Session? = delegate.read()

        override suspend fun write(session: Session) {
            if (gateNextWrite && gating.compareAndSet(false, true)) {
                gateNextWrite = false
                writeEntered.complete(Unit)
                releaseWrite.await()
            }
            delegate.write(session)
        }

        override suspend fun clear() {
            clearCount += 1
            delegate.clear()
        }
    }

    private fun serverAddress(server: MockWebServer): String =
        server.url("/").toString().trimEnd('/')

    private fun loginResponse(token: String, deviceToken: String): MockResponse =
        MockResponse.Builder()
            .code(200)
            .addHeader("Content-Type", "application/json")
            .addHeader("Set-Cookie", "mariner_session=$token; HttpOnly; Path=/")
            .addHeader("Set-Cookie", "mariner_device=$deviceToken; HttpOnly; Path=/")
            .body("""{"token":"$token","user":$USER_JSON}""")
            .build()

    private companion object {
        const val USER_JSON =
            """{"id":"user-1","username":"alex","display_name":"Alex","is_admin":true,""" +
                """"profile":{"id":"profile-1","display_name":"Alex","kind":"standard"}}"""
    }
}
