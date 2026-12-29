package blue.mariner.mariner.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key

internal object PlaybackIdleHolds {
    val Touch = Any()
    val Scrub = Any()
    val Scroll = Any()
    val Keyboard = Any()
    val Focus = Any()
}

/**
 * Owns transient input holds for the current control owner so canceled
 * pointers, lost focus, dialogs and missing key-up events cannot pin the
 * overlay open forever.
 */
internal class PlaybackInputHolds(private val controls: PlaybackControlsVisibility) {
    private val pressedKeys = mutableSetOf<Key>()
    private var touchHeld = false
    private var focusHeld = false
    private var scrollHeld = false

    var hasKeyboardHold by mutableStateOf(false)
        private set

    fun pressKey(key: Key) {
        if (!pressedKeys.add(key)) return
        hasKeyboardHold = true
        controls.onInteraction()
        controls.hold(PlaybackIdleHolds.Keyboard)
    }

    fun releaseKey(key: Key) {
        if (!pressedKeys.remove(key)) return
        if (pressedKeys.isEmpty()) {
            hasKeyboardHold = false
            controls.release(PlaybackIdleHolds.Keyboard)
        }
    }

    fun touchDown() {
        if (touchHeld) return
        touchHeld = true
        // Do not reveal hidden controls on pointer down: a compact skip-action
        // tap must be allowed to finish instead of swapping chrome mid gesture.
        controls.hold(PlaybackIdleHolds.Touch, reveal = controls.visible)
    }

    fun touchUp() {
        if (!touchHeld) return
        touchHeld = false
        controls.release(PlaybackIdleHolds.Touch)
    }

    fun setFocusHeld(held: Boolean) {
        if (held == focusHeld) return
        focusHeld = held
        if (held) {
            controls.hold(PlaybackIdleHolds.Focus)
        } else {
            controls.release(PlaybackIdleHolds.Focus)
        }
    }

    fun setScrollHeld(held: Boolean) {
        if (held == scrollHeld) return
        scrollHeld = held
        if (held) {
            controls.hold(PlaybackIdleHolds.Scroll)
        } else {
            controls.release(PlaybackIdleHolds.Scroll)
        }
    }

    fun releaseKeyboard() {
        if (pressedKeys.isEmpty()) return
        pressedKeys.clear()
        hasKeyboardHold = false
        controls.release(PlaybackIdleHolds.Keyboard)
    }

    fun releaseTransient(includeFocus: Boolean) {
        releaseKeyboard()
        touchUp()
        setScrollHeld(false)
        if (includeFocus) setFocusHeld(false)
    }
}
