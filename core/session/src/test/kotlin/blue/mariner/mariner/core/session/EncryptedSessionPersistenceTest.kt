package blue.mariner.mariner.core.session

import android.util.Base64
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        profileKind = "standard"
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
        }
    }

    private suspend fun withPersistence(
        block: suspend (
            EncryptedSessionPersistence,
            androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>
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

    private class FakeCipher : SessionCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray =
            plaintext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

        override fun decrypt(ciphertext: ByteArray): ByteArray {
            if (ciphertext.isEmpty()) throw SessionCipherException(IllegalArgumentException())
            return ciphertext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        }
    }
}
