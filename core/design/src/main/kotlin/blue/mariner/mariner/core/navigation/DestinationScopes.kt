package blue.mariner.mariner.core.navigation

import androidx.lifecycle.ViewModelStoreOwner

/** Owns the saved-state aware view-model scopes for signed-in navigation destinations. */
interface DestinationScopes {
    /** Returns the retained owner for [destinationKey]. */
    fun ownerFor(destinationKey: String): ViewModelStoreOwner

    /** Clears scopes and saved states for destinations outside [activeKeys]. */
    fun retain(activeKeys: Set<String>)

    /** Clears every destination scope and its saved state. */
    fun clear()
}
