package blue.mariner.mariner.core.session

import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Stores the session as ciphertext in DataStore. Only the encrypted record is
 * persisted; plaintext tokens never touch non-encrypted storage. A non-secret
 * pending-clear marker makes a failed clear fail closed on the next read.
 */
class EncryptedSessionPersistence internal constructor(
    private val preferences: DataStore<Preferences>,
    private val cipher: SessionCipher,
    private val json: Json,
    private val workerDispatcher: CoroutineDispatcher
) : SessionPersistence {
    constructor(
        preferences: DataStore<Preferences>,
        cipher: SessionCipher = AndroidKeystoreSessionCipher(),
        json: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    ) : this(preferences, cipher, json, Dispatchers.IO)

    override suspend fun read(): Session? {
        val snapshot = preferences.data.first()
        if (snapshot[PENDING_CLEAR_KEY] == true) {
            preferences.edit { current ->
                if (current[PENDING_CLEAR_KEY] == true) {
                    current.remove(SESSION_KEY)
                    current.remove(PENDING_CLEAR_KEY)
                }
            }
            return null
        }
        val encoded = snapshot[SESSION_KEY] ?: return null
        val session = withContext(workerDispatcher) { decode(encoded) }
        if (session == null) {
            clearCorruptRecord(encoded)
        }
        return session
    }

    override suspend fun write(session: Session) {
        val encoded = withContext(workerDispatcher) {
            val plaintext = json.encodeToString(Session.serializer(), session).encodeToByteArray()
            val encrypted = cipher.encrypt(plaintext)
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
        }
        preferences.edit {
            it[SESSION_KEY] = encoded
            it.remove(PENDING_CLEAR_KEY)
        }
    }

    override suspend fun clear() {
        val failure = withContext(NonCancellable) {
            var failure: Exception? = null
            try {
                preferences.edit { it[PENDING_CLEAR_KEY] = true }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                failure = error
            }
            try {
                preferences.edit {
                    it.remove(SESSION_KEY)
                    it.remove(PENDING_CLEAR_KEY)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                if (failure == null) {
                    failure = error
                } else {
                    failure.addSuppressed(error)
                }
            }
            failure
        }
        try {
            currentCoroutineContext().ensureActive()
        } catch (cancellation: CancellationException) {
            failure?.let(cancellation::addSuppressed)
            throw cancellation
        }
        failure?.let { throw it }
    }

    private fun decode(encoded: String): Session? = try {
        val ciphertext = Base64.decode(encoded, Base64.NO_WRAP)
        val plaintext = cipher.decrypt(ciphertext)
        json.decodeFromString<Session>(plaintext.decodeToString())
    } catch (_: CorruptSessionCiphertextException) {
        null
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private suspend fun clearCorruptRecord(expected: String) {
        preferences.edit { current ->
            if (current[SESSION_KEY] == expected) {
                current.remove(SESSION_KEY)
            }
        }
    }

    private companion object {
        val SESSION_KEY = stringPreferencesKey("encrypted_session")
        val PENDING_CLEAR_KEY = booleanPreferencesKey("pending_session_clear")
    }
}
