package blue.mariner.mariner.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key

/**
 * Coordinates input holds, key/reveal handling, scrub state and lifecycle
 * transitions for one playback controls owner (one item instance).
 */
internal class PlaybackControlsSession(val controls: PlaybackControlsVisibility) {
    val input = PlaybackInputHolds(controls)
    val scrub = PlaybackScrubController(controls)

    var revealFocusRequested by mutableStateOf(false)
        private set

    private val pendingRevealKeyUps = mutableSetOf<Key>()
    private var ownerKey: Any? = null
    private var ownerKnown = false

    fun handleKeyDown(key: Key): Boolean {
        if (controls.visible && revealFocusRequested) {
            return true
        }
        if (!controls.visible && isRevealKey(key)) {
            if (pendingRevealKeyUps.add(key)) {
                controls.onInteraction()
                revealFocusRequested = true
            }
            return true
        }
        input.pressKey(key)
        return false
    }

    fun handleKeyUp(key: Key): Boolean {
        input.releaseKey(key)
        return pendingRevealKeyUps.remove(key)
    }

    fun onRevealFocusHandled() {
        revealFocusRequested = false
    }

    fun clearPendingRevealKeys() {
        pendingRevealKeyUps.clear()
    }

    fun onState(
        ownerKey: Any,
        active: Boolean,
        showSettings: Boolean,
        previewVisible: Boolean,
        onClearPreview: () -> Unit
    ) {
        clearPendingRevealKeys()
        val ownerChanged = ownerKnown && this.ownerKey != ownerKey
        if (!ownerKnown) {
            this.ownerKey = ownerKey
            ownerKnown = true
        } else if (ownerChanged) {
            this.ownerKey = ownerKey
            input.releaseTransient(includeFocus = true)
            scrub.reset(previewVisible, onClearPreview)
        }
        if (!active || showSettings) {
            input.releaseTransient(includeFocus = true)
            if (!ownerChanged) {
                scrub.reset(previewVisible, onClearPreview)
            }
        }
    }

    fun onBackground(previewVisible: Boolean, onClearPreview: () -> Unit) {
        clearPendingRevealKeys()
        controls.setForeground(false)
        input.releaseTransient(includeFocus = true)
        scrub.reset(previewVisible, onClearPreview)
    }

    fun onForeground() {
        controls.setForeground(true)
    }

    fun setForeground(foreground: Boolean) {
        controls.setForeground(foreground)
    }

    fun onFocusLost() {
        input.releaseKeyboard()
        input.touchUp()
        input.setFocusHeld(false)
    }

    fun onDispose(previewVisible: Boolean, onClearPreview: () -> Unit) {
        clearPendingRevealKeys()
        input.releaseTransient(includeFocus = true)
        scrub.reset(previewVisible, onClearPreview)
    }
}

internal fun isRevealKey(key: Key): Boolean =
    key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter
