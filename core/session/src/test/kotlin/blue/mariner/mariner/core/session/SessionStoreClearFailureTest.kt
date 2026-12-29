package blue.mariner.mariner.core.session

import java.security.KeyStoreException
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SessionStoreClearFailureTest {
    private val key = SecretKeySpec(ByteArray(32) { (it * 5 + 2).toByte() }, "AES")

    @Test
    fun `failed clear marker prevents offline restore from resurrecting session`() = runTest {
        withSessionDataStore { rawDataStore ->
            val failingDataStore = FailingUpdateDataStore(rawDataStore)
            val persistence = EncryptedSessionPersistence(
                failingDataStore,
                AesGcmSessionCipher { key }
            )
            MockWebServer().use { server ->
                server.enqueue(loginResponse())
                server.enqueue(
                    jsonResponse(500, """{"code":"internal_error","message":"offline"}""")
                )
                server.start()
                val address = serverAddress(server)
                val store = SessionStore(persistence, InMemoryServerAddressPreferences())
                store.signIn(address, "alex", "secret")
                assertNotNull(store.session.value)

                failingDataStore.failOnUpdate = failingDataStore.updateCount + 2
                val clearError = runCatching { store.signOut() }.exceptionOrNull()

                assertTrue(clearError is SessionStorageException)
                assertEquals(2, server.requestCount)
                assertEquals(SessionNotice.SignOutClearFailed, store.notice.value)
                assertNull(store.session.value)
                assertNull(store.current())
                assertNull(store.authenticatedClient())
                val afterFailure = failingDataStore.data.first()
                assertNotNull(afterFailure[SESSION_KEY])
                assertEquals(true, afterFailure[PENDING_CLEAR_KEY])
            }

            val restoredStore = SessionStore(persistence, InMemoryServerAddressPreferences())
            restoredStore.restore()

            assertNull(restoredStore.session.value)
            assertNull(restoredStore.current())
            assertNull(restoredStore.authenticatedClient())
            assertNull(restoredStore.notice.value)
            val afterRestore = failingDataStore.data.first()
            assertNull(afterRestore[SESSION_KEY])
            assertNull(afterRestore[PENDING_CLEAR_KEY])
            assertNull(persistence.read())
        }
    }

    @Test
    fun `temporary keystore restore failure keeps credentials inactive and retry restores`() =
        runTest {
            withSessionDataStore { rawDataStore ->
                var keyError: Exception? = null
                val persistence = EncryptedSessionPersistence(
                    rawDataStore,
                    AesGcmSessionCipher {
                        keyError?.let { throw it }
                        key
                    }
                )
                MockWebServer().use { server ->
                    server.enqueue(jsonResponse(200, userJson()))
                    server.start()
                    val address = serverAddress(server)
                    val original = session(address, profileId = "profile-1")
                    persistence.write(original)
                    val stored = rawDataStore.data.first()[SESSION_KEY]
                    assertNotNull(stored)
                    val store = SessionStore(persistence, InMemoryServerAddressPreferences())

                    keyError = KeyStoreException("keystore temporarily unavailable")
                    store.restore()

                    assertNull(store.session.value)
                    assertNull(store.current())
                    assertNull(store.authenticatedClient())
                    assertEquals(SessionNotice.SessionRestoreFailed, store.notice.value)
                    assertEquals(stored, rawDataStore.data.first()[SESSION_KEY])
                    assertEquals(0, server.requestCount)

                    keyError = null
                    store.restore()

                    assertEquals(original, store.session.value)
                    assertEquals("session-token", store.current()?.sessionToken)
                    assertNotNull(store.authenticatedClient())
                    assertNull(store.notice.value)
                    assertEquals(original, persistence.read())
                }
            }
        }

    @Test
    fun `cancellation after encrypted sign in commit publishes the persisted owner`() = runTest {
        withSessionDataStore { preferences ->
            val dataStore = CancellingAfterCommitDataStore(preferences)
            val persistence = EncryptedSessionPersistence(dataStore, AesGcmSessionCipher { key })
            val saved = DataStoreServerAddressPreferences(preferences)
            val addresses = object : ServerAddressPreferences by saved {
                override suspend fun remember(serverAddress: String): String? {
                    currentCoroutineContext().ensureActive()
                    return saved.remember(serverAddress)
                }
            }
            MockWebServer().use { server ->
                server.enqueue(loginResponse())
                server.enqueue(secondAccountLogin())
                server.start()
                val store = SessionStore(persistence, addresses)
                store.signIn(serverAddress(server), "alex", "secret")
                val first = store.currentSignOutFence()
                saved.clear()
                dataStore.cancelAfterUpdate = true
                var failure: Throwable? = null
                val switch = launch {
                    failure = runCatching {
                        store.signIn(serverAddress(server), "other", "secret")
                    }.exceptionOrNull()
                }
                switch.join()

                assertTrue(switch.isCancelled)
                assertTrue(failure is CancellationException)
                assertEquals(serverAddress(server), saved.restore())
                assertEquals("user-2", persistence.read()?.userId)
                assertEquals(persistence.read(), store.session.value)
                assertEquals("second-token", store.current()?.sessionToken)
                assertTrue(first != store.currentSignOutFence())
                assertNotNull(store.authenticatedClient())
                assertNull(store.notice.value)
            }
        }
    }
}
