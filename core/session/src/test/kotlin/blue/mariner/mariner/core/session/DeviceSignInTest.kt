package blue.mariner.mariner.core.session

import blue.mariner.mariner.core.api.MarinerError
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSignInTest {
    private fun startResponse() = jsonResponse(
        200,
        """{"device_code":"private-code","user_code":"ABCD-2345",
           "verification_uri":"/connect","expires_in":300,"interval":5}"""
    )

    @Test
    fun `retry on same handle persists only redeemed bearer and remembers server`() = runTest {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(startResponse())
            server.enqueue(jsonResponse(202, ""))
            server.enqueue(jsonResponse(429, "{}", "Retry-After" to "10"))
            server.enqueue(jsonResponse(503, "{}"))
            server.enqueue(jsonResponse(200, loginJson()))
            val fixture = SessionStoreFixture()
            val store = fixture.store
            val address = serverAddress(server)
            val attempt = store.startDeviceSignIn(address)
            assertFalse(attempt.toString().contains("private-code"))
            assertEquals(DeviceSignInStatus.Pending, store.pollDeviceSignIn(attempt))
            assertEquals(DeviceSignInStatus.Throttled(10), store.pollDeviceSignIn(attempt))
            val error = runCatching { store.pollDeviceSignIn(attempt) }.exceptionOrNull()
            assertEquals(MarinerError.Server(503), error)
            fixture.assertSignedOut()
            assertNull(fixture.addressPreferences.restore())
            assertEquals(DeviceSignInStatus.SignedIn, store.pollDeviceSignIn(attempt))
            assertEquals(address, fixture.addressPreferences.restore())
            assertEquals(store.session.value, fixture.persistence.read())
            assertEquals("session-token", store.current()?.sessionToken)
            assertNull(store.current()?.deviceToken)
            assertEquals(DeviceSignInStatus.Stale, store.pollDeviceSignIn(attempt))
            assertEquals(5, server.requestCount)
        }
    }

    @Test
    fun `denial retry and foreign store cannot reuse previous attempts`() = runTest {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(startResponse())
            server.enqueue(startResponse())
            server.enqueue(jsonResponse(400, "{}"))
            val fixture = SessionStoreFixture()
            val store = fixture.store
            val old = store.startDeviceSignIn(serverAddress(server))
            val current = store.startDeviceSignIn(serverAddress(server))
            val foreign = SessionStoreFixture().store
            assertEquals(DeviceSignInStatus.Stale, foreign.pollDeviceSignIn(current))
            assertEquals(DeviceSignInStatus.Stale, store.pollDeviceSignIn(old))
            assertEquals(DeviceSignInStatus.DeniedOrExpired, store.pollDeviceSignIn(current))
            assertEquals(DeviceSignInStatus.Stale, store.pollDeviceSignIn(current))
            fixture.assertSignedOut()
            assertEquals(3, server.requestCount)
        }
    }

    @Test
    fun `password login fences in flight redemption`() = runTest {
        MockWebServer().use { server ->
            val gate = SessionRequestGate("/api/v1/auth/device/poll")
            server.dispatcher = gate
            server.start()
            server.enqueue(startResponse())
            server.enqueue(jsonResponse(200, loginJson()))
            server.enqueue(secondAccountLogin())
            val fixture = SessionStoreFixture()
            val store = fixture.store
            val address = serverAddress(server)
            val attempt = store.startDeviceSignIn(address)
            gate.duringRequest(
                request = {
                    assertEquals(DeviceSignInStatus.Stale, store.pollDeviceSignIn(attempt))
                },
                whileHeld = { store.signIn(address, "other", "secret") }
            )
            assertEquals("second-token", fixture.persistence.read()?.sessionToken)
            assertEquals("second-device", store.current()?.deviceToken)
        }
    }

    @Test
    fun `abandoning a poll before redemption leaves storage untouched`() = runTest {
        MockWebServer().use { server ->
            val gate = SessionRequestGate("/api/v1/auth/device/poll")
            server.dispatcher = gate
            server.start()
            server.enqueue(startResponse())
            server.enqueue(jsonResponse(200, loginJson()))
            val fixture = SessionStoreFixture()
            val attempt = fixture.store.startDeviceSignIn(serverAddress(server))
            gate.duringRequest(
                request = { fixture.store.pollDeviceSignIn(attempt) },
                whileHeld = { it.cancel() }
            )
            fixture.assertSignedOut()
            assertNull(fixture.addressPreferences.restore())
        }
    }

    @Test
    fun `missing pairing route still permits password sign in`() = runTest {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(jsonResponse(404, "{}"))
            server.enqueue(loginResponse())
            val fixture = SessionStoreFixture()
            val address = serverAddress(server)
            val error = runCatching { fixture.store.startDeviceSignIn(address) }.exceptionOrNull()
            assertEquals(MarinerError.Server(404), error)
            fixture.assertSignedOut()
            fixture.store.signIn(address, "alex", "secret")
            assertEquals("device-token", fixture.persistence.read()?.deviceToken)
        }
    }

    @Test
    fun `redemption fails closed on secure write failure`() = runTest {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(startResponse())
            server.enqueue(jsonResponse(200, loginJson()))
            val fixture = SessionStoreFixture()
            fixture.persistence.failWrites = true
            val attempt = fixture.store.startDeviceSignIn(serverAddress(server))
            val error = runCatching { fixture.store.pollDeviceSignIn(attempt) }.exceptionOrNull()
            assertTrue(error is SessionStorageException)
            fixture.assertSignedOut(SessionNotice.SessionNotSaved)
        }
    }
}
