package blue.mariner.mariner.core.navigation

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import java.util.UUID

/** Keeps a screen's Compose identity stable until its route leaves the stack. */
class DestinationEntryKeys(private val handle: SavedStateHandle, private val storageKey: String) {
    fun restore(): Map<String, String> {
        val entries = handle.get<Bundle>(storageKey) ?: return emptyMap()
        return entries.keySet().associateWith { entries.getString(it, it) }
    }

    fun save(keys: Map<String, String>) {
        handle[storageKey] = Bundle().apply {
            keys.forEach { (scope, key) -> putString(scope, key) }
        }
    }

    // Compose can miss a pop and reopen in the same frame. Retire owners before
    // publishing the new stack, including replacements at the same depth.
    fun <D> reconcile(
        keys: Map<String, String>,
        before: List<D>,
        after: List<D>,
        currentScope: String,
        routeKey: (D) -> String,
        retainScopes: () -> Set<String>
    ): Map<String, String> {
        if (after == before) return keys
        val surviving = if (after.size <= before.size) {
            val retained = retainScopes()
            keys.filterKeys { it in retained }
        } else {
            keys
        }
        val current = routeKey(after.last())
        if (before.any { routeKey(it) == current }) return surviving
        return surviving + (currentScope to UUID.randomUUID().toString())
    }
}
