package blue.mariner.mariner.core.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import blue.mariner.mariner.core.api.MarinerJson
import blue.mariner.mariner.core.api.ResolvedTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/**
 * Non-secret cache entry for the last resolved theme boot payload. Owner
 * fields identify the server/account the snapshot belongs to; a null user id
 * represents a public signed-out server boot.
 */
@Serializable
data class CachedTheme(
    val theme: ResolvedTheme,
    val engineEnabled: Boolean = true,
    val serverUrl: String? = null,
    val userId: String? = null
)

/** Non-secret storage for the last resolved theme snapshot and engine flag. */
interface ThemeCachePreferences {
    suspend fun restore(): CachedTheme?

    suspend fun store(cached: CachedTheme)

    suspend fun clear()
}

/** DataStore-backed theme cache with bounded validation and tolerant decoding. */
class DataStoreThemeCachePreferences(private val preferences: DataStore<Preferences>) :
    ThemeCachePreferences {
    override suspend fun restore(): CachedTheme? {
        val raw = preferences.data.first()[KEY] ?: return null
        val decoded = try {
            MarinerJson.decodeFromString(CachedTheme.serializer(), raw)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        if (decoded == null || decoded.theme.id.isBlank() || decoded.theme.name.isBlank()) {
            try {
                preferences.edit { it.remove(KEY) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // A stale cache entry remains ignored and is replaced on the next store.
            }
            return null
        }
        return decoded
    }

    override suspend fun store(cached: CachedTheme) {
        val encoded = MarinerJson.encodeToString(CachedTheme.serializer(), cached)
        preferences.edit { it[KEY] = encoded }
    }

    override suspend fun clear() {
        preferences.edit { it.remove(KEY) }
    }

    private companion object {
        val KEY = stringPreferencesKey("last_theme_boot")
    }
}

/** In-memory theme cache used by tests and previews. */
class InMemoryThemeCachePreferences(initial: CachedTheme? = null) : ThemeCachePreferences {
    private var cached: CachedTheme? = initial

    val stored: CachedTheme?
        get() = cached

    override suspend fun restore(): CachedTheme? = cached

    override suspend fun store(cached: CachedTheme) {
        this.cached = cached
    }

    override suspend fun clear() {
        cached = null
    }
}
