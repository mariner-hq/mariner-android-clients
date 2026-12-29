package blue.mariner.mariner.tv.navigation

import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties

/**
 * Tracks whether focus is deliberately parked on the TV rail rather than in
 * content. The shell's initial automatic rail focus is not deliberate so an
 * initial feed load can still take first focus.
 */
@Stable
internal class TvNavigationFocusState {
    var railFocusedItem by mutableStateOf<TvPrimaryDestination?>(null)
        private set
    private var deliberateForSelected by mutableStateOf<TvPrimaryDestination?>(null)
        private set
    private var pendingContentRestore by mutableStateOf(false)
        private set
    private var contentFocusEntry: (() -> Boolean)? = null

    fun onRailFocusChanged(
        destination: TvPrimaryDestination?,
        deliberate: Boolean,
        selected: TvPrimaryDestination
    ) {
        railFocusedItem = destination
        val restoreFallback = destination != null && pendingContentRestore
        if (restoreFallback) {
            pendingContentRestore = false
        }
        val ownsDeliberateFocus = destination != null && deliberate && !restoreFallback
        deliberateForSelected = if (ownsDeliberateFocus) selected else null
    }

    fun railOwnsDeliberateFocus(selected: TvPrimaryDestination): Boolean =
        railFocusedItem != null && deliberateForSelected == selected

    // Back from a tab root changes selection without activating the focused rail item.
    fun retainRailFocusOnBack(newSelection: TvPrimaryDestination) {
        deliberateForSelected = newSelection
    }

    fun clearDeliberateFocus() {
        deliberateForSelected = null
    }

    /**
     * A route change can move focus to the rail as the outgoing content is
     * disposed. Let the incoming content take focus unless the viewer intervenes.
     */
    fun expectContentFocus() {
        pendingContentRestore = true
    }

    fun clearPendingContentRestore() {
        pendingContentRestore = false
    }

    /**
     * Registers the active content's identity-aware entry handler. The shell
     * calls it when the viewer moves from the rail back into content so content
     * restores its own focused identity instead of relying on geometric focus
     * search. Returns a disposer for the registering composition.
     */
    fun registerContentFocusEntry(entry: () -> Boolean): () -> Unit {
        contentFocusEntry = entry
        return {
            if (contentFocusEntry === entry) {
                contentFocusEntry = null
            }
        }
    }

    /**
     * Hands focus from the rail to the registered content. Content returning
     * true owns placing focus; deliberate rail ownership is released so the
     * pending identity request can run without allowing unrelated updates to
     * steal focus while the viewer stays on the rail.
     */
    fun requestContentFocus(): Boolean {
        val entry = contentFocusEntry ?: return false
        if (!entry()) return false
        clearDeliberateFocus()
        clearPendingContentRestore()
        return true
    }
}

/** Focus environment exposed by the TV shell to the active destination content. */
@Stable
internal class TvNavigationFocusScope(
    val state: TvNavigationFocusState,
    val selected: TvPrimaryDestination,
    private val requestRailFocusAction: () -> Unit
) {
    val railOwnsDeliberateFocus: Boolean
        get() = state.railOwnsDeliberateFocus(selected)

    fun requestRailFocus() {
        requestRailFocusAction()
    }
}

internal val LocalTvNavigationFocusScope =
    staticCompositionLocalOf<TvNavigationFocusScope?> { null }

/** Delayed list, retry and empty-state effects must respect a viewer parked on the rail. */
internal fun Modifier.discoveryFocusGroup(scope: TvNavigationFocusScope?): Modifier =
    if (scope == null) {
        this
    } else {
        focusProperties {
            onEnter = {
                if (scope.railOwnsDeliberateFocus) cancelFocusChange()
            }
        }.focusGroup()
    }
