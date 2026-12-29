package blue.mariner.mariner.core.navigation

import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.ViewModelStoreOwner as createViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner

/**
 * Retains one saved-state aware view-model scope per signed-in destination key.
 *
 * The store registers its provider on [savedStateHandle] and restores pending entry states
 * from it. Pending states for entries that have not composed yet survive another save and
 * are discarded when the destination leaves the active stack or the store is cleared.
 */
class DestinationScopeStore(
    private val savedStateHandle: SavedStateHandle,
    private val savedStateKey: String
) : DestinationScopes {
    private val scopes = mutableMapOf<String, DestinationScope>()
    private val pendingRestoredStates = mutableMapOf<String, Bundle>()

    init {
        consumeRestoredStates()
        savedStateHandle.setSavedStateProvider(savedStateKey) { saveState() }
    }

    override fun ownerFor(destinationKey: String): ViewModelStoreOwner =
        scopeFor(destinationKey).owner

    override fun retain(activeKeys: Set<String>) {
        val staleKeys = scopes.keys.filter { it !in activeKeys }
        staleKeys.forEach { key -> scopes.remove(key)?.clear() }
        pendingRestoredStates.keys.retainAll(activeKeys)
    }

    override fun clear() {
        val current = scopes.values.toList()
        scopes.clear()
        pendingRestoredStates.clear()
        current.forEach(DestinationScope::clear)
    }

    private fun scopeFor(destinationKey: String): DestinationScope {
        scopes[destinationKey]?.let { return it }
        val restoredState = pendingRestoredStates.remove(destinationKey)
        val scope = DestinationScope(restoredState)
        scopes[destinationKey] = scope
        return scope
    }

    private fun consumeRestoredStates() {
        val restored = savedStateHandle.get<Bundle>(savedStateKey) ?: return
        savedStateHandle.remove<Bundle>(savedStateKey)
        restored.keySet().forEach { key ->
            restored.getBundle(key)?.let { pendingRestoredStates[key] = it }
        }
    }

    private fun saveState(): Bundle {
        val saved = Bundle()
        pendingRestoredStates.forEach { (key, state) -> saved.putBundle(key, state) }
        scopes.forEach { (key, scope) -> saved.putBundle(key, scope.saveState()) }
        return saved
    }

    private class DestinationScope(restoredState: Bundle?) :
        SavedStateRegistryOwner,
        LifecycleOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val controller = SavedStateRegistryController.create(this)
        private val viewModelStore = ViewModelStore()
        val owner: ViewModelStoreOwner

        init {
            controller.performAttach()
            controller.performRestore(restoredState ?: Bundle.EMPTY)
            owner = createViewModelStoreOwner(viewModelStore, this)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }

        override val lifecycle: Lifecycle
            get() = lifecycleRegistry

        override val savedStateRegistry: SavedStateRegistry
            get() = controller.savedStateRegistry

        fun saveState(): Bundle {
            val saved = Bundle()
            controller.performSave(saved)
            return saved
        }

        fun clear() {
            viewModelStore.clear()
            if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
        }
    }
}
