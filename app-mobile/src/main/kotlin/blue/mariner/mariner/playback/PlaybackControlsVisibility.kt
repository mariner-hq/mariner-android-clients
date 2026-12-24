package blue.mariner.mariner.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Visibility state for the mobile playback overlay. Activity, eligibility,
 * fallback notice and accessibility changes are explicit; progress updates
 * never touch this state, so they cannot extend the idle deadline.
 */
internal class PlaybackControlsVisibility(private val clockMs: () -> Long) {
    private var lastActivityAtMs = clockMs()
    private var touchExplorationEnabled = false
    private var fallbackNotice = false
    private var timeoutMs = DEFAULT_IDLE_TIMEOUT_MS
    private val holds = mutableSetOf<Any>()

    var isForegrounded by mutableStateOf(true)
        private set

    val isHeld: Boolean
        get() = holds.isNotEmpty()

    fun isHeldBy(key: Any): Boolean = key in holds

    var visible by mutableStateOf(true)
        private set

    var revision by mutableIntStateOf(0)
        private set

    var isEligible: Boolean = false
        private set

    val canAutoHide: Boolean
        get() = visible &&
            isEligible &&
            isForegrounded &&
            !touchExplorationEnabled &&
            !isHeld &&
            timeoutMs < Long.MAX_VALUE

    fun update(
        eligible: Boolean,
        touchExplorationEnabled: Boolean,
        fallbackNotice: Boolean,
        timeoutMs: Long = if (fallbackNotice) {
            FALLBACK_NOTICE_TIMEOUT_MS
        } else {
            DEFAULT_IDLE_TIMEOUT_MS
        }
    ) {
        val wasEligible = isEligible
        val wasVisible = visible
        val wasTouchExploration = this.touchExplorationEnabled
        val wasFallbackNotice = this.fallbackNotice
        val wasTimeout = this.timeoutMs
        val previousLastActivityAtMs = lastActivityAtMs
        val now = clockMs()
        val fallbackEntered = fallbackNotice && !wasFallbackNotice
        val touchExplorationChanged = touchExplorationEnabled != wasTouchExploration

        isEligible = eligible
        this.touchExplorationEnabled = touchExplorationEnabled
        this.fallbackNotice = fallbackNotice
        this.timeoutMs = timeoutMs

        when {
            !eligible -> {
                if (wasEligible || !wasVisible) {
                    lastActivityAtMs = now
                }
                visible = true
            }
            touchExplorationEnabled -> {
                if (!wasEligible || !wasVisible || touchExplorationChanged) {
                    lastActivityAtMs = now
                }
                visible = true
            }
            fallbackEntered || !wasEligible || touchExplorationChanged -> {
                lastActivityAtMs = now
                visible = true
            }
        }
        if (wasEligible != isEligible ||
            wasVisible != visible ||
            wasTouchExploration != this.touchExplorationEnabled ||
            wasFallbackNotice != this.fallbackNotice ||
            wasTimeout != this.timeoutMs ||
            previousLastActivityAtMs != lastActivityAtMs
        ) {
            revision += 1
        }
    }

    fun onInteraction() {
        lastActivityAtMs = clockMs()
        visible = true
        revision += 1
    }

    fun onVideoTap() {
        if (canAutoHide) {
            visible = false
            revision += 1
        } else {
            onInteraction()
        }
    }

    /**
     * Suspends idle hiding while the destination is not foregrounded. Returning
     * to the foreground starts a fresh idle interval.
     */
    fun setForeground(foreground: Boolean) {
        if (isForegrounded == foreground) return
        isForegrounded = foreground
        if (foreground) {
            lastActivityAtMs = clockMs()
        }
        revision += 1
    }

    /**
     * Suspends idle hiding while a touch, scroll, scrub, keyboard focus or
     * accessibility navigation is active. Releasing the last hold restarts
     * the idle interval so controls do not vanish under the user.
     */
    fun hold(key: Any, reveal: Boolean = true) {
        if (!holds.add(key)) return
        lastActivityAtMs = clockMs()
        if (reveal) visible = true
        revision += 1
    }

    fun release(key: Any) {
        if (!holds.remove(key)) return
        if (holds.isEmpty()) {
            lastActivityAtMs = clockMs()
        }
        revision += 1
    }

    fun remainingIdleMs(): Long {
        if (isHeld) return Long.MAX_VALUE
        if (timeoutMs >= Long.MAX_VALUE) return Long.MAX_VALUE
        val elapsedMs = (clockMs() - lastActivityAtMs).coerceAtLeast(0L)
        return (timeoutMs - elapsedMs).coerceAtLeast(0L)
    }

    fun onIdleTimeout() {
        if (!canAutoHide) return
        val elapsedMs = (clockMs() - lastActivityAtMs).coerceAtLeast(0L)
        if (elapsedMs >= timeoutMs) {
            visible = false
            revision += 1
        }
    }

    companion object {
        const val DEFAULT_IDLE_TIMEOUT_MS: Long = 3_000L
        const val FALLBACK_NOTICE_TIMEOUT_MS: Long = 6_000L
    }
}
