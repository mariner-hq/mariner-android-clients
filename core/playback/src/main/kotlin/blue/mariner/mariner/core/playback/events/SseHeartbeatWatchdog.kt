package blue.mariner.mariner.core.playback.events

/**
 * Pure stale-connection watchdog for SSE streams.
 *
 * A stream is alive when bytes keep arriving. The server sends keepalive
 * comment frames while idle and party rooms send a transport heartbeat every
 * second while playing, so call [onActivity] for every received chunk or
 * parsed comment/frame, not only for dispatched events. The default window is
 * 45 seconds, three times Axum's default 15 second keepalive interval; callers
 * may tune it for their transport.
 */
class SseHeartbeatWatchdog(val staleAfterMillis: Long = DEFAULT_STALE_AFTER_MILLIS) {
    init {
        require(staleAfterMillis > 0L) { "staleAfterMillis must be positive" }
    }

    private var lastActivityAtMillis: Long? = null

    /** Records fresh stream activity at [nowMillis]. */
    fun onActivity(nowMillis: Long) {
        val previous = lastActivityAtMillis
        if (previous == null || nowMillis >= previous) {
            lastActivityAtMillis = nowMillis
        }
    }

    /** Starts or restarts a connection observation window at [nowMillis]. */
    fun start(nowMillis: Long) {
        lastActivityAtMillis = nowMillis
    }

    /** Clears observation state when the connection closes or is cancelled. */
    fun reset() {
        lastActivityAtMillis = null
    }

    /** Milliseconds since the last recorded activity, or null when unset. */
    fun millisSinceLastActivity(nowMillis: Long): Long? {
        val last = lastActivityAtMillis ?: return null
        val elapsed = nowMillis - last
        return if (elapsed < 0L) 0L else elapsed
    }

    /** Milliseconds until the connection is considered stale, or null when unset. */
    fun remainingMillis(nowMillis: Long): Long? {
        val last = lastActivityAtMillis ?: return null
        val elapsed = nowMillis - last
        if (elapsed < 0L) return staleAfterMillis
        val remaining = staleAfterMillis - elapsed
        return if (remaining < 0L) 0L else remaining
    }

    /**
     * True when at least [staleAfterMillis] passed since the last activity.
     * An unset watchdog is not stale, and a backwards clock never marks stale.
     */
    fun isStale(nowMillis: Long): Boolean {
        val last = lastActivityAtMillis ?: return false
        val elapsed = nowMillis - last
        if (elapsed < 0L) return false
        return elapsed >= staleAfterMillis
    }

    companion object {
        const val DEFAULT_STALE_AFTER_MILLIS: Long = 45_000L
    }
}
