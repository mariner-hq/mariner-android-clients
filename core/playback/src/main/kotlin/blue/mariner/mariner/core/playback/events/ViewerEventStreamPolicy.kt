package blue.mariner.mariner.core.playback.events

import kotlin.math.pow

/** Connection state of the shared viewer-scoped event stream. */
enum class ViewerStreamStatus {
    Idle,
    Connecting,
    Connected,
    Reconnecting,
    Unavailable,
    Unauthorized
}

/**
 * Bounded exponential reconnect policy with additive jitter.
 *
 * Mirrors Apple `ViewerReconnectPolicy`: `attempt` is zero-based, the base
 * delay is `min(maxDelay, initialDelay * 2^attempt)` with the exponent capped
 * at 30, jitter is clamped to `[0, maxJitter]` and added to the base, and a
 * positive `Retry-After` value from a 503/429 response becomes a floor.
 */
data class ViewerReconnectPolicy(
    val initialDelay: Double = 1.0,
    val maxDelay: Double = 30.0,
    val maxAttempts: Int = 6,
    val maxJitter: Double = 0.25
) {
    init {
        require(initialDelay.isFinite() && initialDelay >= 0.0) {
            "initialDelay must be finite and non-negative"
        }
        require(maxDelay.isFinite() && maxDelay >= 0.0) {
            "maxDelay must be finite and non-negative"
        }
        require(maxAttempts >= 0) { "maxAttempts must not be negative" }
        require(maxJitter.isFinite() && maxJitter >= 0.0) {
            "maxJitter must be finite and non-negative"
        }
    }

    fun delay(attempt: Int, retryAfterSeconds: Int? = null, jitter: Double = 0.0): Double {
        val exponent = 2.0.pow(minOf(maxOf(0, attempt), 30).toDouble())
        val base = if (exponent.isFinite()) {
            minOf(maxDelay, initialDelay * exponent)
        } else {
            maxDelay
        }
        val boundedJitter = if (jitter.isFinite()) {
            jitter.coerceIn(0.0, maxJitter)
        } else {
            0.0
        }
        val jittered = base + boundedJitter
        val retryAfter = retryAfterSeconds?.takeIf { it > 0 }?.toDouble()
        return if (retryAfter != null) maxOf(jittered, retryAfter) else jittered
    }

    companion object {
        val STANDARD: ViewerReconnectPolicy = ViewerReconnectPolicy()
    }
}

/** Decision returned after one stream attempt ends. */
sealed interface ViewerStreamDecision {
    /** Stay as is; no backoff or terminal transition was requested. */
    data object None : ViewerStreamDecision

    /** Sleep [delaySeconds], then transition back to connecting. */
    data class Retry(val delaySeconds: Double, val attempt: Int) : ViewerStreamDecision

    /** Session is unauthorized; stop retrying. */
    data object Unauthorized : ViewerStreamDecision

    /** Reconnect budget is spent; REST polling remains the fallback. */
    data object Unavailable : ViewerStreamDecision

    /** Supervisor was stopped; no further connection is allowed. */
    data object Cancelled : ViewerStreamDecision
}

/**
 * Pure supervisor state machine for the viewer SSE reconnect loop.
 *
 * Matches Apple `ViewerEventStream`: a successful open resets the attempt
 * counter and reports whether it was a reconnect (so callers can refresh every
 * target after a gap), failures retry with bounded backoff, `Retry-After` is a
 * floor, unauthorized is terminal, and stop/cancel clears any scheduled
 * reconnect. Tests drive transitions with explicit jitter values and delays.
 */
class ViewerEventStreamSupervisor(
    private val policy: ViewerReconnectPolicy = ViewerReconnectPolicy.STANDARD
) {
    var status: ViewerStreamStatus = ViewerStreamStatus.Idle
        private set

    var attempt: Int = 0
        private set

    var hasOpenedOnce: Boolean = false
        private set

    var isStopped: Boolean = true
        private set

    private var currentAttemptOpened = false
    private var reportedUnauthorized = false

    /** Starts the loop; a second start while active is a no-op. */
    fun start(): Boolean {
        if (!isStopped) return false
        isStopped = false
        reportedUnauthorized = false
        attempt = 0
        hasOpenedOnce = false
        currentAttemptOpened = false
        status = ViewerStreamStatus.Connecting
        return true
    }

    /** Reports an HTTP stream open. Returns true when this is a reconnect. */
    fun onOpened(): Boolean {
        if (isStopped) return false
        val reconnected = hasOpenedOnce
        hasOpenedOnce = true
        currentAttemptOpened = true
        status = ViewerStreamStatus.Connected
        return reconnected
    }

    /** Stops the loop and cancels any pending reconnect. */
    fun stop() {
        isStopped = true
        currentAttemptOpened = false
        if (status != ViewerStreamStatus.Unavailable &&
            status != ViewerStreamStatus.Unauthorized
        ) {
            status = ViewerStreamStatus.Idle
        }
    }

    /**
     * Reports a stream failure, transport close or 401. `retryAfterSeconds` is
     * the parsed HTTP Retry-After floor, if the server sent one.
     */
    fun onStreamEnded(
        unauthorized: Boolean = false,
        retryAfterSeconds: Int? = null,
        jitter: Double = 0.0
    ): ViewerStreamDecision {
        if (isStopped) return ViewerStreamDecision.Cancelled
        if (currentAttemptOpened) attempt = 0
        currentAttemptOpened = false
        if (unauthorized) {
            isStopped = true
            status = ViewerStreamStatus.Unauthorized
            if (reportedUnauthorized) return ViewerStreamDecision.None
            reportedUnauthorized = true
            return ViewerStreamDecision.Unauthorized
        }
        if (attempt >= policy.maxAttempts) {
            isStopped = true
            status = ViewerStreamStatus.Unavailable
            return ViewerStreamDecision.Unavailable
        }
        val delay = policy.delay(attempt, retryAfterSeconds, jitter)
        attempt += 1
        status = ViewerStreamStatus.Reconnecting
        return ViewerStreamDecision.Retry(delaySeconds = delay, attempt = attempt)
    }

    /** Reports that the reconnect delay elapsed. */
    fun onReconnectDelayElapsed(): Boolean {
        if (isStopped || status != ViewerStreamStatus.Reconnecting) return false
        currentAttemptOpened = false
        status = ViewerStreamStatus.Connecting
        return true
    }

    /** Reports cancellation of the current attempt without a retry. */
    fun onCancelled() {
        currentAttemptOpened = false
        if (!isStopped) {
            isStopped = true
            if (status != ViewerStreamStatus.Unavailable &&
                status != ViewerStreamStatus.Unauthorized
            ) {
                status = ViewerStreamStatus.Idle
            }
        }
    }
}
