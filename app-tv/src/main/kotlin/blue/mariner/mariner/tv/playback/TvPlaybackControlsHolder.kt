package blue.mariner.mariner.tv.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Small control-visibility state for TV playback chrome. Activity, eligibility
 * and accessibility transitions are explicit; progress updates never touch it.
 */
internal class TvPlaybackControlsHolder(private val clockMs: () -> Long) {
    private var lastActivityAtMs = clockMs()
    private var touchExplorationEnabled = false
    private var fallbackNotice = false
    private var timeoutMs = DEFAULT_IDLE_TIMEOUT_MS

    var visible by mutableStateOf(true)
        private set

    var revision by mutableIntStateOf(0)
        private set

    var isEligible: Boolean = false
        private set

    val canAutoHide: Boolean
        get() = visible &&
            isEligible &&
            !touchExplorationEnabled &&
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

    fun remainingIdleMs(): Long {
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
