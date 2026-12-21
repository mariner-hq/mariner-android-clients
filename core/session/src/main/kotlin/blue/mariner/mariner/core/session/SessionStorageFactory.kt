package blue.mariner.mariner.core.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

/** Owns the DataStore wiring for encrypted sessions and server address preferences. */
object SessionStorageFactory {
    fun createSessionPersistence(
        context: Context,
        cipher: SessionCipher = AndroidKeystoreSessionCipher()
    ): SessionPersistence {
        val applicationContext = context.applicationContext
        return EncryptedSessionPersistence(applicationContext.sessionDataStore, cipher)
    }

    fun createServerAddressPreferences(context: Context): ServerAddressPreferences {
        val applicationContext = context.applicationContext
        return DataStoreServerAddressPreferences(applicationContext.serverAddressDataStore)
    }
}

private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mariner_session"
)

private val Context.serverAddressDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mariner_server_address"
)
