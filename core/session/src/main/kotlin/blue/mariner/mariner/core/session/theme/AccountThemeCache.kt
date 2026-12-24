package blue.mariner.mariner.core.session.theme

import blue.mariner.mariner.core.api.ThemeBootPayload
import blue.mariner.mariner.core.session.CachedTheme
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.ThemeCachePreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class ThemeAccount(val serverUrl: String, val userId: String, val username: String) {
    companion object {
        fun from(session: Session) =
            ThemeAccount(session.serverUrl, session.userId, session.username)
    }
}

/** Main-scope ownership changes take effect immediately, even during a suspended disk write. */
internal class AccountThemeCache(
    private val preferences: ThemeCachePreferences,
    private val scope: CoroutineScope,
    private val currentAccount: () -> ThemeAccount?
) {
    private data class Owner(val serverUrl: String, val userId: String)

    private val writes = Mutex()
    private var generation = 0L
    private var owner: Owner? = null
    val hasOwner: Boolean get() = owner != null

    fun belongsToAnotherAccount(session: Session): Boolean =
        owner != null && owner != Owner(session.serverUrl, session.userId)

    suspend fun restoreAtStartup(): ThemeBootPayload? {
        val cached = try {
            preferences.restore()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        } ?: return null
        // A reset or fresh boot supersedes even a read that started before it.
        if (generation != 0L) return null
        owner = cached.serverUrl?.let { server -> cached.userId?.let { Owner(server, it) } }
        return ThemeBootPayload(cached.theme, cached.engineEnabled)
    }

    fun store(account: ThemeAccount, payload: ThemeBootPayload) {
        if (currentAccount() != account) return
        owner = Owner(account.serverUrl, account.userId)
        val request = ++generation
        write {
            if (request == generation && currentAccount() == account) {
                preferences.store(
                    CachedTheme(
                        payload.theme,
                        payload.engineEnabled,
                        account.serverUrl,
                        account.userId
                    )
                )
            }
        }
    }

    fun clear() {
        owner = null
        generation += 1
        write { preferences.clear() }
    }

    private fun write(operation: suspend () -> Unit) {
        scope.launch {
            try {
                writes.withLock { operation() }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Cache failures must not block the active palette or session transition.
            }
        }
    }
}
