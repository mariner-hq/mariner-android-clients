package blue.mariner.mariner.tv.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Pure timeout arithmetic for TV playback control visibility. */
internal class TvPlaybackControlsTimer(
    private val idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS,
    private val accessibilityIdleTimeoutMs: Long = ACCESSIBILITY_IDLE_TIMEOUT_MS
) {
    fun timeoutMs(touchExploration: Boolean): Long =
        if (touchExploration) accessibilityIdleTimeoutMs else idleTimeoutMs

    fun remainingMs(nowMs: Long, lastActivityAtMs: Long, touchExploration: Boolean): Long =
        (lastActivityAtMs + timeoutMs(touchExploration) - nowMs).coerceAtLeast(0L)

    fun shouldHide(nowMs: Long, lastActivityAtMs: Long, touchExploration: Boolean): Boolean =
        nowMs >= lastActivityAtMs + timeoutMs(touchExploration)

    companion object {
        const val DEFAULT_IDLE_TIMEOUT_MS: Long = 3_000L
        const val ACCESSIBILITY_IDLE_TIMEOUT_MS: Long = 10_000L
    }
}

/**
 * Small control-visibility state for TV playback chrome. Activity and
 * eligibility transitions are explicit; progress updates never touch it.
 */
internal class TvPlaybackControlsHolder(
    private val clockMs: () -> Long,
    idleTimeoutMs: Long = TvPlaybackControlsTimer.DEFAULT_IDLE_TIMEOUT_MS,
    accessibilityIdleTimeoutMs: Long = TvPlaybackControlsTimer.ACCESSIBILITY_IDLE_TIMEOUT_MS
) {
    private val timer = TvPlaybackControlsTimer(idleTimeoutMs, accessibilityIdleTimeoutMs)
    private var lastActivityAtMs = clockMs()
    private var touchExploration = false

    var visible by mutableStateOf(true)
        private set

    var revision by mutableIntStateOf(0)
        private set

    var isEligible: Boolean = false
        private set

    fun updateEligibility(eligible: Boolean, touchExplorationEnabled: Boolean) {
        if (isEligible == eligible && touchExploration == touchExplorationEnabled) {
            if (!eligible && !visible) {
                visible = true
                revision += 1
            }
            return
        }
        val wasEligible = isEligible
        val wasVisible = visible
        val timeoutChanged = touchExploration != touchExplorationEnabled
        isEligible = eligible
        touchExploration = touchExplorationEnabled
        if (!eligible) {
            lastActivityAtMs = clockMs()
            visible = true
        } else if (!wasEligible || !wasVisible) {
            lastActivityAtMs = clockMs()
            visible = true
        }
        if (wasEligible != isEligible || wasVisible != visible || timeoutChanged) {
            revision += 1
        }
    }

    fun onInteraction() {
        lastActivityAtMs = clockMs()
        if (!visible) visible = true
        revision += 1
    }

    fun remainingIdleMs(): Long = timer.remainingMs(clockMs(), lastActivityAtMs, touchExploration)

    fun onIdleTimeout() {
        if (!isEligible || !visible) return
        if (timer.shouldHide(clockMs(), lastActivityAtMs, touchExploration)) {
            visible = false
            revision += 1
        }
    }
}
