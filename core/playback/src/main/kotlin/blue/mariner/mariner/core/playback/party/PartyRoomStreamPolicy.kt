package blue.mariner.mariner.core.playback.party

/**
 * Party room stream reconnect backoff matching Apple `PartyReconnectPolicy`:
 * starts at [initialDelay], doubles after each pause and caps at
 * [maximumDelay]. Any received room event resets the delay to [initialDelay].
 */
data class PartyRoomReconnectPolicy(
    val initialDelay: Double = 1.0,
    val maximumDelay: Double = 10.0
) {
    init {
        require(initialDelay.isFinite() && initialDelay > 0.0) {
            "initialDelay must be finite and positive"
        }
        require(maximumDelay.isFinite() && maximumDelay >= 0.0) {
            "maximumDelay must be finite and non-negative"
        }
    }

    fun nextDelay(afterDelaySeconds: Double): Double {
        val currentDelaySeconds = afterDelaySeconds
        if (!currentDelaySeconds.isFinite() || currentDelaySeconds <= 0.0) {
            return initialDelay
        }
        val doubled = currentDelaySeconds * 2.0
        if (!doubled.isFinite()) return maximumDelay
        return minOf(doubled, maximumDelay)
    }
}

/** Classification of a party room stream failure. */
sealed interface PartyStreamFailureClass {
    /** 401: stop the stream and report session expiry. */
    data object Unauthorized : PartyStreamFailureClass

    /**
     * 404 from the SSE route: resolve membership immediately via detail resync
     * before backing off (a missing room or lost seat must not keep retrying a
     * rejected stream first).
     */
    data class RejectedNotFound(val rawStatus: Int? = 404) : PartyStreamFailureClass

    /** Transient network/5xx failure: back off, then resync detail. */
    data object Transient : PartyStreamFailureClass

    /** Caller cancelled/stopped: end without another attempt. */
    data object Cancelled : PartyStreamFailureClass
}

/** Outcome of a party detail resync fetch. */
sealed interface PartyResyncOutcome {
    data class Fresh(val detail: PartyDetail) : PartyResyncOutcome

    data object Unauthorized : PartyResyncOutcome

    /** 404: room removed or caller lost access; terminal. */
    data object Gone : PartyResyncOutcome

    /** Transient failure; keep the last snapshot and retry. */
    data object Transient : PartyResyncOutcome

    data object Cancelled : PartyResyncOutcome
}

/**
 * Pure classification of party room stream failures and resync results,
 * matching Apple `PartyRoomStream`:
 * - only 404 from the room stream is a membership rejection; 403 does not prove
 *   the room ended and is treated as transient;
 * - unauthorized and cancelled are terminal;
 * - a rejected stream resyncs before its first backoff; normal failures back
 *   off once before resyncing;
 * - a 404 resync is a gone/removed room, other resync failures are transient.
 */
object PartyRoomStreamPolicy {
    fun classifyStreamFailure(
        unauthorized: Boolean,
        notFound: Boolean,
        cancelled: Boolean
    ): PartyStreamFailureClass = when {
        cancelled -> PartyStreamFailureClass.Cancelled
        unauthorized -> PartyStreamFailureClass.Unauthorized
        notFound -> PartyStreamFailureClass.RejectedNotFound()
        else -> PartyStreamFailureClass.Transient
    }

    fun classifyResyncFailure(
        unauthorized: Boolean,
        notFound: Boolean,
        cancelled: Boolean
    ): PartyResyncOutcome = when {
        cancelled -> PartyResyncOutcome.Cancelled
        unauthorized -> PartyResyncOutcome.Unauthorized
        notFound -> PartyResyncOutcome.Gone
        else -> PartyResyncOutcome.Transient
    }

    /** Whether the stream loop must pause before the first resync attempt. */
    fun pausesBeforeFirstResync(failure: PartyStreamFailureClass): Boolean =
        failure !is PartyStreamFailureClass.RejectedNotFound

    /** Whether the stream loop pauses again after a 404 resync. */
    fun pausesAfterRejectedResync(failure: PartyStreamFailureClass): Boolean =
        failure is PartyStreamFailureClass.RejectedNotFound
}
