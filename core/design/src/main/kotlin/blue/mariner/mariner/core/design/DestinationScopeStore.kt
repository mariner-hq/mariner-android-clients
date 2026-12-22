package blue.mariner.mariner.core.design

import android.os.Bundle

/**
 * Keeps one scope per signed-in destination key and persists restored state between entries.
 *
 * Pending restored states survive until an entry is recreated or leaves the active stack, so
 * process restoration does not lose state for entries that have not composed yet.
 */
class DestinationScopeStore<T : Any>(
    restoredState: Bundle?,
    private val createScope: (Bundle?) -> T,
    private val saveScope: (T) -> Bundle,
    private val clearScope: (T) -> Unit
) {
    private val scopes = mutableMapOf<String, T>()
    private val pendingRestoredStates = mutableMapOf<String, Bundle>()

    init {
        restoredState?.keySet()?.forEach { key ->
            restoredState.getBundle(key)?.let { pendingRestoredStates[key] = it }
        }
    }

    fun getOrCreate(key: String): T {
        scopes[key]?.let { return it }
        val restored = pendingRestoredStates.remove(key)
        val scope = createScope(restored)
        scopes[key] = scope
        return scope
    }

    fun retain(activeKeys: Set<String>) {
        val staleKeys = scopes.keys.filter { it !in activeKeys }
        staleKeys.forEach { key -> scopes.remove(key)?.let(clearScope) }
        pendingRestoredStates.keys.retainAll(activeKeys)
    }

    fun clearAll() {
        val current = scopes.values.toList()
        scopes.clear()
        pendingRestoredStates.clear()
        current.forEach(clearScope)
    }

    fun saveState(): Bundle {
        val saved = Bundle()
        pendingRestoredStates.forEach { (key, state) -> saved.putBundle(key, state) }
        scopes.forEach { (key, scope) -> saved.putBundle(key, saveScope(scope)) }
        return saved
    }
}
