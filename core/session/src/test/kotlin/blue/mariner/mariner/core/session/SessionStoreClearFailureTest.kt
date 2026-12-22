package blue.mariner.mariner.core.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.KeyStoreException
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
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
    @Test
    fun `failed clear marker prevents offline restore from resurrecting session`() = runTest {
        withDataStore { rawDataStore ->
            val failingDataStore = FailingUpdateDataStore(rawDataStore)
            val key = SecretKeySpec(ByteArray(32) { (it * 5 + 2).toByte() }, "AES")
            val persistence = EncryptedSessionPersistence(
                failingDataStore,
                AesGcmSessionCipher { key }
            )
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
                    jsonResponse(500, """{"code":"internal_error","message":"offline"}""")
                )
                server.start()
                val address = server.url("/").toString().trimEnd('/')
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
                assertNotNull(afterFailure[stringPreferencesKey("encrypted_session")])
                assertEquals(true, afterFailure[PENDING_CLEAR_KEY])
            }

            val restoredStore = SessionStore(persistence, InMemoryServerAddressPreferences())
            restoredStore.restore()

            assertNull(restoredStore.session.value)
            assertNull(restoredStore.current())
            assertNull(restoredStore.authenticatedClient())
            assertNull(restoredStore.notice.value)
            val afterRestore = failingDataStore.data.first()
            assertNull(afterRestore[stringPreferencesKey("encrypted_session")])
            assertNull(afterRestore[PENDING_CLEAR_KEY])
            assertNull(persistence.read())
        }
    }

    @Test
    fun `temporary keystore restore failure keeps credentials inactive and retry restores`() =
        runTest {
            withDataStore { rawDataStore ->
                val key = SecretKeySpec(ByteArray(32) { (it * 5 + 2).toByte() }, "AES")
                var keyError: Exception? = null
                val persistence = EncryptedSessionPersistence(
                    rawDataStore,
                    AesGcmSessionCipher {
                        keyError?.let { throw it }
                        key
                    }
                )
                MockWebServer().use { server ->
                    server.enqueue(jsonResponse(200, USER_JSON))
                    server.start()
                    val address = server.url("/").toString().trimEnd('/')
                    val original = Session(
                        serverUrl = address,
                        sessionToken = "session-token",
                        deviceToken = "device-token",
                        userId = "user-1",
                        username = "alex",
                        displayName = "Alex",
                        isAdmin = true,
                        profileKind = "standard",
                        profileId = "profile-1"
                    )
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

    private suspend fun withDataStore(block: suspend (DataStore<Preferences>) -> Unit) {
        val directory = Files.createTempDirectory("mariner-clear-failure").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val preferences = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(directory, "session.preferences_pb") }
            )
            block(preferences)
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            directory.deleteRecursively()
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

    private fun loginJson(): String = """{"token":"session-token","user":$USER_JSON}"""

    private class FailingUpdateDataStore<T>(private val delegate: DataStore<T>) : DataStore<T> {
        var updateCount: Int = 0
        var failOnUpdate: Int? = null

        override val data: Flow<T>
            get() = delegate.data

        override suspend fun updateData(transform: suspend (t: T) -> T): T {
            updateCount += 1
            if (failOnUpdate == updateCount) {
                throw IOException("Simulated DataStore write failure")
            }
            return delegate.updateData(transform)
        }
    }

    private companion object {
        val SESSION_KEY = stringPreferencesKey("encrypted_session")
        val PENDING_CLEAR_KEY = booleanPreferencesKey("pending_session_clear")
        val USER_JSON =
            """{"id":"user-1","username":"alex","display_name":"Alex","is_admin":true,""" +
                """"profile":{"id":"profile-1","display_name":"Alex","kind":"standard"}}"""
    }
}
