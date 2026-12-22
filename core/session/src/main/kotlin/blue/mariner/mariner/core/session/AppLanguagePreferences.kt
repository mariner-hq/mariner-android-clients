package blue.mariner.mariner.core.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.Locale
import kotlinx.coroutines.flow.first

/**
 * Non-secret storage for the profile interface-language override so the app
 * can localize on launch before any network request. A null or blank value
 * means the device locale is used.
 */
interface AppLanguagePreferences {
    suspend fun restore(): String?

    suspend fun store(languageCode: String?)

    suspend fun clear()
}

/** DataStore-backed language override store, limited to lowercase 2 letter codes. */
class DataStoreAppLanguagePreferences(private val preferences: DataStore<Preferences>) :
    AppLanguagePreferences {
    override suspend fun restore(): String? {
        val raw = preferences.data.first()[KEY] ?: return null
        val stored = raw.trim().lowercase(Locale.ROOT)
        if (!isSupportedShape(stored)) {
            preferences.edit { it.remove(KEY) }
            return null
        }
        if (stored != raw) {
            preferences.edit { it[KEY] = stored }
        }
        return stored
    }

    override suspend fun store(languageCode: String?) {
        val normalized = languageCode?.trim()?.lowercase(Locale.ROOT)
        if (normalized.isNullOrEmpty() || !isSupportedShape(normalized)) {
            preferences.edit { it.remove(KEY) }
            return
        }
        preferences.edit { it[KEY] = normalized }
    }

    override suspend fun clear() {
        preferences.edit { it.remove(KEY) }
    }

    private fun isSupportedShape(value: String): Boolean =
        value.length == 2 && value.all { it in 'a'..'z' }

    private companion object {
        val KEY = stringPreferencesKey("interface_language_override")
    }
}

/** In-memory language override store used by tests and previews. */
class InMemoryAppLanguagePreferences(initial: String? = null) : AppLanguagePreferences {
    private var code: String? = initial?.trim()?.lowercase(Locale.ROOT)
        ?.takeIf { it.length == 2 && it.all { ch -> ch in 'a'..'z' } }

    val storedValue: String?
        get() = code

    override suspend fun restore(): String? = code

    override suspend fun store(languageCode: String?) {
        val normalized = languageCode?.trim()?.lowercase(Locale.ROOT)
        code = normalized?.takeIf { it.length == 2 && it.all { ch -> ch in 'a'..'z' } }
    }

    override suspend fun clear() {
        code = null
    }
}
