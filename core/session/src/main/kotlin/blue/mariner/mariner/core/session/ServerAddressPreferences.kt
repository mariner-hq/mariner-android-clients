package blue.mariner.mariner.core.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import blue.mariner.mariner.core.api.ServerAddress
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Non-secret storage for the last server address that signed in successfully. */
interface ServerAddressPreferences {
    /** Returns the remembered address normalized, or null when none is stored. */
    suspend fun restore(): String?

    /** Normalizes and stores the address; returns the normalized value or null if invalid. */
    suspend fun remember(serverAddress: String): String?

    suspend fun clear()
}

/** The sign-in form cancels this one-shot restore on the first address edit, even a clear. */
fun ServerAddressPreferences.restoreForSignIn(
    scope: CoroutineScope,
    onAddress: (String) -> Unit,
    onFailure: () -> Unit
): Job = scope.launch {
    val address = try {
        restore()
    } catch (_: IOException) {
        ensureActive()
        onFailure()
        return@launch
    }
    ensureActive()
    if (address != null) onAddress(address)
}

/** DataStore-backed preference store for the last successful server address. */
class DataStoreServerAddressPreferences(private val preferences: DataStore<Preferences>) :
    ServerAddressPreferences {
    override suspend fun restore(): String? {
        val stored = preferences.data.first()[KEY] ?: return null
        val normalized = ServerAddress.normalize(stored) ?: return null
        if (normalized != stored) {
            preferences.edit { it[KEY] = normalized }
        }
        return normalized
    }

    override suspend fun remember(serverAddress: String): String? {
        val normalized = ServerAddress.normalize(serverAddress) ?: return null
        preferences.edit { it[KEY] = normalized }
        return normalized
    }

    override suspend fun clear() {
        preferences.edit { it.remove(KEY) }
    }

    private companion object {
        val KEY = stringPreferencesKey("last_server_address")
    }
}

/** In-memory server address preferences used by tests and previews. */
class InMemoryServerAddressPreferences(initial: String? = null) : ServerAddressPreferences {
    private var address: String? = initial?.let(ServerAddress::normalize)

    override suspend fun restore(): String? = address?.let(ServerAddress::normalize)

    override suspend fun remember(serverAddress: String): String? {
        val normalized = ServerAddress.normalize(serverAddress) ?: return null
        address = normalized
        return normalized
    }

    override suspend fun clear() {
        address = null
    }
}
