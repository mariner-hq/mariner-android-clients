package blue.mariner.mariner.core.session

import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Stores the session as ciphertext in DataStore. Only the encrypted record is
 * persisted; plaintext tokens never touch non-encrypted storage.
 */
class EncryptedSessionPersistence(
    private val preferences: DataStore<Preferences>,
    private val cipher: SessionCipher = AndroidKeystoreSessionCipher(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) : SessionPersistence {
    override suspend fun read(): Session? {
        val encoded = preferences.data.first()[KEY] ?: return null
        return try {
            val ciphertext = Base64.decode(encoded, Base64.NO_WRAP)
            val plaintext = cipher.decrypt(ciphertext)
            json.decodeFromString<Session>(plaintext.decodeToString())
        } catch (_: SessionCipherException) {
            clearCorruptRecord()
            null
        } catch (_: SerializationException) {
            clearCorruptRecord()
            null
        } catch (_: IllegalArgumentException) {
            clearCorruptRecord()
            null
        }
    }

    override suspend fun write(session: Session) {
        val plaintext = json.encodeToString(Session.serializer(), session).encodeToByteArray()
        val encrypted = cipher.encrypt(plaintext)
        val encoded = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        preferences.edit { it[KEY] = encoded }
    }

    override suspend fun clear() {
        preferences.edit { it.remove(KEY) }
    }

    private suspend fun clearCorruptRecord() {
        preferences.edit { it.remove(KEY) }
    }

    private companion object {
        val KEY = stringPreferencesKey("encrypted_session")
    }
}
