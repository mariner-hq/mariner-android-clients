package blue.mariner.mariner.core.playback.party

/** One queued outgoing chat message with its stable client order id. */
data class PartyOutgoingChat(val id: Long, val kind: PartyChatKind, val body: String)

/** Why an outgoing chat message was rejected before queueing. */
enum class PartyChatOutboxRejectReason {
    InvalidBody,
    QueueFull
}

/** Outcome of enqueueing a chat send. */
sealed interface PartyChatEnqueueResult {
    data class Accepted(val message: PartyOutgoingChat) : PartyChatEnqueueResult

    data class Rejected(val reason: PartyChatOutboxRejectReason) : PartyChatEnqueueResult
}

/** Next send step for the caller's coroutine/loop. */
sealed interface PartyChatSendDecision {
    data object Idle : PartyChatSendDecision

    /**
     * Sleep [waitMillis] if positive, then send [body] for [messageId] as
     * [kind]. [attempt] is zero for the initial send and 1.. for throttled
     * retries of the same queued message.
     */
    data class Send(
        val messageId: Long,
        val kind: PartyChatKind,
        val body: String,
        val attempt: Int,
        val waitMillis: Long
    ) : PartyChatSendDecision
}

/** Why a queued chat send finished without success. */
enum class PartyChatFailureReason {
    NonRetryable,
    ThrottledRetriesExhausted
}

/** Outcome of completing the current send attempt. */
sealed interface PartyChatSendOutcome {
    data class Succeeded(val messageId: Long) : PartyChatSendOutcome

    data class RetryScheduled(val messageId: Long, val retries: Int, val retryDelayMillis: Long) :
        PartyChatSendOutcome

    data class Failed(val messageId: Long, val retries: Int, val reason: PartyChatFailureReason) :
        PartyChatSendOutcome

    data object Ignored : PartyChatSendOutcome
}

/** Pacing and queue bounds for [PartyChatOutbox]. */
data class PartyChatOutboxConfiguration(
    val textSendGapMillis: Long = PartyChatPolicy.TEXT_SEND_GAP_MILLIS,
    val reactionSendGapMillis: Long = PartyChatPolicy.REACTION_SEND_GAP_MILLIS,
    val maxRetries: Int = PartyChatPolicy.MAX_SEND_RETRIES,
    val maxPending: Int = PartyChatPolicy.MAX_PENDING_OUTBOX
) {
    init {
        require(textSendGapMillis >= 0L) { "textSendGapMillis must not be negative" }
        require(reactionSendGapMillis >= 0L) {
            "reactionSendGapMillis must not be negative"
        }
        require(maxRetries >= 0) { "maxRetries must not be negative" }
        require(maxPending > 0) { "maxPending must be positive" }
    }
}

/**
 * Pure serialized chat outbox matching Apple `PartyChatOutbox`.
 *
 * Sends leave in FIFO order and share one pacing clock: 350 ms after text and
 * 1050 ms after reactions (using the next queued message's kind, as Apple's
 * loop does). A throttled 429 keeps the same item at the head and retries up
 * to [PartyChatOutboxConfiguration.maxRetries] times after the pacing gap;
 * other failures drop the head immediately. Because retries reuse the same
 * queued entry, a throttled retry cannot duplicate a message.
 *
 * Callers wrap each [PartyChatEnqueueResult.Accepted.messageId] with a pending
 * request continuation. Sleep [PartyChatSendDecision.Send.waitMillis] when
 * positive, send `POST /api/v1/parties/{id}/chat`, then report success or
 * failure with the same id. `cancelAll` clears the queue and returns the
 * cancelled messages so callers can fail their waiters and reset pacing.
 */
class PartyChatOutbox(
    private val configuration: PartyChatOutboxConfiguration = PartyChatOutboxConfiguration()
) {
    private data class PendingChat(
        val id: Long,
        val kind: PartyChatKind,
        val body: String,
        var retries: Int = 0
    )

    private val queue = ArrayDeque<PendingChat>()
    private var nextId = 1L
    private var lastAttemptAtMillis: Long? = null

    val pendingCount: Int
        get() = queue.size

    val isSending: Boolean
        get() = queue.isNotEmpty()

    fun enqueueText(text: String): PartyChatEnqueueResult {
        val normalized = PartyChatPolicy.normalizedText(text)
            ?: return PartyChatEnqueueResult.Rejected(
                PartyChatOutboxRejectReason.InvalidBody
            )
        return enqueue(PartyChatKind.Text, normalized)
    }

    fun enqueueReaction(emoji: String): PartyChatEnqueueResult {
        if (!PartyChatPolicy.isValidReaction(emoji)) {
            return PartyChatEnqueueResult.Rejected(PartyChatOutboxRejectReason.InvalidBody)
        }
        return enqueue(PartyChatKind.Reaction, emoji)
    }

    fun nextSend(nowMillis: Long): PartyChatSendDecision {
        val head = queue.firstOrNull() ?: return PartyChatSendDecision.Idle
        val gap = gapFor(head.kind)
        val wait = lastAttemptAtMillis?.let { last ->
            val elapsed = nowMillis - last
            if (elapsed < 0L) gap else maxOf(0L, gap - elapsed)
        } ?: 0L
        return PartyChatSendDecision.Send(
            messageId = head.id,
            kind = head.kind,
            body = head.body,
            attempt = head.retries,
            waitMillis = wait
        )
    }

    fun onSendSucceeded(messageId: Long, nowMillis: Long): PartyChatSendOutcome {
        val head = queue.firstOrNull() ?: return PartyChatSendOutcome.Ignored
        if (head.id != messageId) return PartyChatSendOutcome.Ignored
        queue.removeFirst()
        lastAttemptAtMillis = nowMillis
        return PartyChatSendOutcome.Succeeded(messageId)
    }

    /**
     * Reports a failed send for [messageId]. Only a throttled failure retries;
     * the same head item remains queued with its retry count incremented and
     * the pacing clock restarted at [nowMillis]. Non-throttled failures and an
     * exhausted retry budget remove the item.
     */
    fun onSendFailed(messageId: Long, throttled: Boolean, nowMillis: Long): PartyChatSendOutcome {
        val head = queue.firstOrNull() ?: return PartyChatSendOutcome.Ignored
        if (head.id != messageId) return PartyChatSendOutcome.Ignored
        if (throttled && head.retries < configuration.maxRetries) {
            head.retries += 1
            lastAttemptAtMillis = nowMillis
            return PartyChatSendOutcome.RetryScheduled(
                messageId = messageId,
                retries = head.retries,
                retryDelayMillis = gapFor(head.kind)
            )
        }
        queue.removeFirst()
        return PartyChatSendOutcome.Failed(
            messageId = messageId,
            retries = head.retries,
            reason = if (throttled) {
                PartyChatFailureReason.ThrottledRetriesExhausted
            } else {
                PartyChatFailureReason.NonRetryable
            }
        )
    }

    /** Drops every queued message and resets the pacing clock. */
    fun cancelAll(): List<PartyOutgoingChat> {
        val cancelled = queue.map {
            PartyOutgoingChat(id = it.id, kind = it.kind, body = it.body)
        }
        queue.clear()
        lastAttemptAtMillis = null
        return cancelled
    }

    private fun enqueue(kind: PartyChatKind, body: String): PartyChatEnqueueResult {
        if (queue.size >= configuration.maxPending) {
            return PartyChatEnqueueResult.Rejected(PartyChatOutboxRejectReason.QueueFull)
        }
        val pending = PendingChat(id = nextId++, kind = kind, body = body)
        queue.addLast(pending)
        return PartyChatEnqueueResult.Accepted(
            PartyOutgoingChat(id = pending.id, kind = pending.kind, body = pending.body)
        )
    }

    private fun gapFor(kind: PartyChatKind): Long = when (kind) {
        PartyChatKind.Text -> configuration.textSendGapMillis
        PartyChatKind.Reaction -> configuration.reactionSendGapMillis
    }
}
