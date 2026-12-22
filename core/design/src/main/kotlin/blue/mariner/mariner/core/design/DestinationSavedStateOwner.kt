package blue.mariner.mariner.core.design

import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner

/**
 * Saved-state registry and lifecycle backing for one signed-in navigation destination.
 *
 * Every destination owns its own registry and lifecycle so saved-state handles never
 * collide between entries. The lifecycle stays CREATED until the owner is cleared.
 */
class DestinationSavedStateOwner(restoredState: Bundle? = null) :
    SavedStateRegistryOwner,
    LifecycleOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val controller = SavedStateRegistryController.create(this)

    init {
        controller.performAttach()
        controller.performRestore(restoredState ?: Bundle.EMPTY)
    }

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = controller.savedStateRegistry

    /** Completes the initial lifecycle transition once the view-model owner is attached. */
    fun onOwnerAttached() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    /** Captures destination saved state for process restoration. */
    fun saveState(): Bundle {
        val saved = Bundle()
        controller.performSave(saved)
        return saved
    }

    /** Releases lifecycle observers after the destination's view models are cleared. */
    fun clear() {
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
    }
}
