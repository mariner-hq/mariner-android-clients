package blue.mariner.mariner.core.session

import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EncryptedSessionPersistenceTest {
    private val session = Session(
        serverUrl = "https://media.example.com/mariner",
        sessionToken = "session-token",
        deviceToken = "device-token",
        userId = "user-1",
        username = "viewer",
        displayName = "Viewer",
        isAdmin = false,
        profileKind = "standard",
        profileId = "profile-1",
        avatarKey = "12-1",
        maxContentRating = "PG-13",
        themeId = "theme-2"
    )

    @Test
    fun `writes encrypted bytes and round trips the session`() = runTest {
        withPersistence { persistence, preferences ->
            persistence.write(session)

            val stored = preferences.data.first()
                .asMap()
                .values
                .single() as String
            assertFalse(stored.contains("session-token"))
            assertEquals(session, persistence.read())
        }
    }

    @Test
    fun `clears corrupt encrypted records and returns null`() = runTest {
        withPersistence { persistence, preferences ->
            preferences.edit {
                it[stringPreferencesKey("encrypted_session")] = "not-valid-ciphertext"
            }

            assertNull(persistence.read())
            assertNull(preferences.data.first()[stringPreferencesKey("encrypted_session")])
        }
    }

    @Test
    fun `clear removes the persisted session`() = runTest {
        withPersistence { persistence, preferences ->
            persistence.write(session)
            persistence.clear()

            assertNull(persistence.read())
            assertNull(preferences.data.first()[stringPreferencesKey("encrypted_session")])
        }
    }

    @Test
    fun `failed clear keeps pending marker and old session never restores`() = runTest {
        withFailingPersistence { persistence, dataStore ->
            persistence.write(session)
            dataStore.failOnUpdate = dataStore.updateCount + 2

            val clearError = runCatching { persistence.clear() }.exceptionOrNull()

            assertTrue(clearError is IOException)
            val afterFailure = dataStore.data.first()
            assertEquals(true, afterFailure[PENDING_CLEAR_KEY])
            assertNotNull(afterFailure[stringPreferencesKey("encrypted_session")])

            assertNull(persistence.read())
            val afterRetry = dataStore.data.first()
            assertNull(afterRetry[PENDING_CLEAR_KEY])
            assertNull(afterRetry[stringPreferencesKey("encrypted_session")])
            assertNull(persistence.read())
        }
    }

    @Test
    fun `pending clear retries on read after a transient read-clear failure`() = runTest {
        withFailingPersistence { persistence, dataStore ->
            persistence.write(session)
            dataStore.failOnUpdate = dataStore.updateCount + 2
            assertTrue(runCatching { persistence.clear() }.isFailure)

            dataStore.failUpdates = true
            val readError = runCatching { persistence.read() }.exceptionOrNull()
            assertTrue(readError is IOException)
            assertEquals(true, dataStore.data.first()[PENDING_CLEAR_KEY])

            dataStore.failUpdates = false
            assertNull(persistence.read())
            val afterRetry = dataStore.data.first()
            assertNull(afterRetry[PENDING_CLEAR_KEY])
            assertNull(afterRetry[stringPreferencesKey("encrypted_session")])
        }
    }

    @Test
    fun `clear still removes the session when writing the marker fails once`() = runTest {
        withFailingPersistence { persistence, dataStore ->
            persistence.write(session)
            dataStore.failOnUpdate = dataStore.updateCount + 1

            val clearError = runCatching { persistence.clear() }.exceptionOrNull()

            assertTrue(clearError is IOException)
            val afterClear = dataStore.data.first()
            assertNull(afterClear[stringPreferencesKey("encrypted_session")])
            assertNull(afterClear[PENDING_CLEAR_KEY])
            assertNull(persistence.read())
        }
    }

    @Test
    fun `successful write clears the pending clear marker`() = runTest {
        withFailingPersistence { persistence, dataStore ->
            persistence.write(session)
            dataStore.failOnUpdate = dataStore.updateCount + 2
            assertTrue(runCatching { persistence.clear() }.isFailure)
            assertEquals(true, dataStore.data.first()[PENDING_CLEAR_KEY])

            val replacement = session.copy(
                sessionToken = "replacement-token",
                deviceToken = "replacement-device",
                userId = "user-2",
                username = "other"
            )
            persistence.write(replacement)

            assertNull(dataStore.data.first()[PENDING_CLEAR_KEY])
            assertEquals(replacement, persistence.read())
        }
    }

    @Test
    fun `legacy stored sessions decode with additive identity defaults`() = runTest {
        withPersistence { persistence, preferences ->
            val legacy = """
                {
                  "serverUrl": "https://media.example.com/mariner",
                  "sessionToken": "legacy-token",
                  "deviceToken": "legacy-device",
                  "username": "viewer",
                  "isAdmin": false
                }
            """.trimIndent()
            val encrypted = FakeCipher().encrypt(legacy.encodeToByteArray())
            preferences.edit {
                it[stringPreferencesKey("encrypted_session")] =
                    Base64.encodeToString(encrypted, Base64.NO_WRAP)
            }

            val restored = persistence.read()

            assertEquals("https://media.example.com/mariner", restored?.serverUrl)
            assertEquals("legacy-token", restored?.sessionToken)
            assertEquals("legacy-device", restored?.deviceToken)
            assertEquals("", restored?.userId)
            assertEquals("viewer", restored?.username)
            assertNull(restored?.displayName)
            assertEquals("viewer", restored?.effectiveDisplayName)
            assertEquals("", restored?.profileKind)
            assertEquals("", restored?.profileId)
            assertNull(restored?.avatarKey)
            assertNull(restored?.maxContentRating)
            assertNull(restored?.themeId)
        }
    }

    private suspend fun withPersistence(
        block: suspend (
            EncryptedSessionPersistence,
            DataStore<Preferences>
        ) -> Unit
    ) {
        val directory = Files.createTempDirectory("mariner-session-test").toFile()
        val file = File(directory, "session.preferences_pb")
        val preferences = PreferenceDataStoreFactory.create(produceFile = { file })
        try {
            block(EncryptedSessionPersistence(preferences, FakeCipher()), preferences)
        } finally {
            directory.deleteRecursively()
        }
    }

    private suspend fun withFailingPersistence(
        block: suspend (
            EncryptedSessionPersistence,
            FailingUpdateDataStore<Preferences>
        ) -> Unit
    ) {
        val directory = Files.createTempDirectory("mariner-session-fail-test").toFile()
        val file = File(directory, "session.preferences_pb")
        val preferences = PreferenceDataStoreFactory.create(produceFile = { file })
        val dataStore = FailingUpdateDataStore(preferences)
        try {
            block(EncryptedSessionPersistence(dataStore, FakeCipher()), dataStore)
        } finally {
            directory.deleteRecursively()
        }
    }

    private class FailingUpdateDataStore<T>(private val delegate: DataStore<T>) : DataStore<T> {
        var updateCount: Int = 0
        var failOnUpdate: Int? = null
        var failUpdates: Boolean = false

        override val data: Flow<T>
            get() = delegate.data

        override suspend fun updateData(transform: suspend (t: T) -> T): T {
            updateCount += 1
            if (failUpdates || failOnUpdate == updateCount) {
                throw IOException("Simulated DataStore write failure")
            }
            return delegate.updateData(transform)
        }
    }

    private companion object {
        val PENDING_CLEAR_KEY = booleanPreferencesKey("pending_session_clear")
    }

    private class FakeCipher : SessionCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray =
            plaintext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

        override fun decrypt(ciphertext: ByteArray): ByteArray {
            if (ciphertext.isEmpty()) throw SessionCipherException(IllegalArgumentException())
            return ciphertext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        }
    }
}
