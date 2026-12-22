package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.party.PartyChatActivity
import blue.mariner.mariner.core.playback.party.PartyChatHistory
import blue.mariner.mariner.core.playback.party.PartyChatKind
import blue.mariner.mariner.core.playback.party.PartyChatMessage
import blue.mariner.mariner.core.playback.party.PartyChatOutbox
import blue.mariner.mariner.core.playback.party.PartyChatOutboxRejectReason
import blue.mariner.mariner.core.playback.party.PartyChatPolicy
import blue.mariner.mariner.core.playback.party.PartyChatSendDecision
import blue.mariner.mariner.core.playback.party.PartyChatSendOutcome
import blue.mariner.mariner.core.playback.party.PartyChatToast
import blue.mariner.mariner.core.playback.party.PartyReactionBurst
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Immutable room chat state presented by the live party player. */
data class PartyChatUiState(
    val messages: List<PartyChatMessage> = emptyList(),
    val draft: String = "",
    val pendingCount: Int = 0,
    val sendFailed: Boolean = false,
    val isOpen: Boolean = false,
    val unreadCount: Int = 0,
    val toasts: List<PartyChatToast> = emptyList(),
    val visibleReactions: List<PartyReactionBurst> = emptyList()
)

/**
 * Coroutine wrapper around the pure paced [PartyChatOutbox] and
 * [PartyChatActivity] rules. Sends stay FIFO, paced by the outbox using the
 * injected clock and sleeper; throttled retries reuse the same queued id, while
 * a non-throttled failure drops the head and restores a blank text draft.
 */
class PartyChatManager(
    private val partyId: String,
    private val gateway: PartyGateway,
    private val sleeper: PartySleeper,
    private val clock: () -> Long,
    private val scope: CoroutineScope,
    private val onUnauthorized: () -> Unit,
    private val onChanged: (PartyChatUiState) -> Unit
) {
    private val outbox = PartyChatOutbox()
    private val activity = PartyChatActivity(roomId = partyId)
    private var messages: List<PartyChatMessage> = emptyList()
    private var draft: String = ""
    private var sendFailed = false
    private var disposed = false
    private var drainJob: Job? = null
    private val pendingKinds = mutableMapOf<Long, Pair<PartyChatKind, String>>()
    private val timerJobs = mutableMapOf<Long, Job>()

    private val uiState: PartyChatUiState
        get() = PartyChatUiState(
            messages = messages,
            draft = draft,
            pendingCount = outbox.pendingCount,
            sendFailed = sendFailed,
            isOpen = activity.isOpen,
            unreadCount = activity.unreadCount(messages),
            toasts = activity.toasts,
            visibleReactions = activity.visibleReactions
        )

    fun absorbHistory(history: List<PartyChatMessage>) {
        messages = history.sortedBy { it.id }.takeLast(PartyChatPolicy.MAX_HISTORY)
        activity.absorbHistory(messages)
        publish()
    }

    fun absorbBackfill(backfill: List<PartyChatMessage>) {
        messages = PartyChatHistory.mergeBackfill(messages, backfill)
        activity.absorbBackfill(backfill, activity.isOpen)
        publish()
    }

    fun receive(message: PartyChatMessage) {
        if (messages.any { it.id == message.id }) {
            activity.receive(message, nowSeconds())
            publish()
            return
        }
        messages = PartyChatHistory.append(messages, message)
        val change = activity.receive(message, nowSeconds())
        val toast = change.toast
        val reaction = change.reaction
        if (change.isNew && toast != null) {
            schedulePrune(toast.id, PartyChatPolicy.TOAST_DURATION_SECONDS)
        }
        if (change.isNew && reaction != null) {
            schedulePrune(reaction.id, PartyChatPolicy.REACTION_VISIBLE_SECONDS)
        }
        publish()
    }

    fun onDraftChanged(value: String) {
        draft = PartyChatPolicy.clampedDraft(value)
        sendFailed = false
        publish()
    }

    fun sendText(): Boolean {
        if (disposed || PartyChatPolicy.normalizedText(draft) == null) return false
        val result = outbox.enqueueText(draft)
        return when (result) {
            is blue.mariner.mariner.core.playback.party.PartyChatEnqueueResult.Accepted -> {
                pendingKinds[result.message.id] = PartyChatKind.Text to result.message.body
                draft = ""
                sendFailed = false
                publish()
                ensureDrain()
                true
            }
            is blue.mariner.mariner.core.playback.party.PartyChatEnqueueResult.Rejected -> {
                sendFailed = result.reason == PartyChatOutboxRejectReason.QueueFull
                publish()
                false
            }
        }
    }

    fun sendReaction(emoji: String): Boolean {
        if (disposed) return false
        val result = outbox.enqueueReaction(emoji)
        return when (result) {
            is blue.mariner.mariner.core.playback.party.PartyChatEnqueueResult.Accepted -> {
                pendingKinds[result.message.id] = PartyChatKind.Reaction to result.message.body
                sendFailed = false
                publish()
                ensureDrain()
                true
            }
            is blue.mariner.mariner.core.playback.party.PartyChatEnqueueResult.Rejected -> false
        }
    }

    fun setOpen(open: Boolean) {
        activity.setOpen(open, messages)
        if (open) cancelToastTimers()
        publish()
    }

    fun dismissToast(id: Long) {
        activity.dismissToast(id)
        timerJobs.remove(id)?.cancel()
        publish()
    }

    fun prune(nowSeconds: Double = nowSeconds()) {
        if (activity.prune(nowSeconds)) publish()
    }

    fun cancelSending() {
        drainJob?.cancel()
        drainJob = null
        val cancelled = outbox.cancelAll()
        val cancelledText = cancelled.firstOrNull { it.kind == PartyChatKind.Text }?.body
        if (draft.isBlank() && cancelledText != null) {
            draft = PartyChatPolicy.clampedDraft(cancelledText)
        }
        pendingKinds.clear()
        publish()
    }

    fun dispose() {
        disposed = true
        cancelSending()
        cancelAllTimers()
    }

    private fun ensureDrain() {
        if (drainJob?.isActive == true || outbox.pendingCount == 0) return
        drainJob = scope.launch { drainLoop() }
    }

    private suspend fun drainLoop() {
        try {
            while (!disposed && outbox.pendingCount > 0) {
                val decision = outbox.nextSend(clock()) as? PartyChatSendDecision.Send
                    ?: break
                if (decision.waitMillis > 0L) sleeper.sleep(decision.waitMillis)
                if (disposed) return
                if (outbox.pendingCount == 0) break
                deliver(decision)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } finally {
            drainJob = null
            if (!disposed) publish()
        }
    }

    private suspend fun deliver(decision: PartyChatSendDecision.Send) {
        try {
            gateway.sendPartyChat(partyId, decision.kind, decision.body)
            outbox.onSendSucceeded(decision.messageId, clock())
            pendingKinds.remove(decision.messageId)
            publish()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            val throttled = error is MarinerError.Server &&
                (
                    error.statusCode == 429 ||
                        error.code == "too_many_requests" ||
                        error.code == "rate_limited"
                    )
            when (val outcome = outbox.onSendFailed(decision.messageId, throttled, clock())) {
                is PartyChatSendOutcome.RetryScheduled -> publish()
                is PartyChatSendOutcome.Failed -> {
                    val pending = pendingKinds.remove(decision.messageId)
                    if (pending?.first == PartyChatKind.Text && draft.isBlank()) {
                        draft = pending.second
                    }
                    sendFailed = true
                    publish()
                    if (error is MarinerError.Unauthorized) onUnauthorized()
                }
                is PartyChatSendOutcome.Succeeded,
                PartyChatSendOutcome.Ignored -> publish()
            }
        }
    }

    private fun schedulePrune(id: Long, durationSeconds: Double) {
        timerJobs.remove(id)?.cancel()
        timerJobs[id] = scope.launch {
            sleeper.sleep((durationSeconds * 1000.0).toLong())
            timerJobs.remove(id)
            if (!disposed && activity.prune(nowSeconds())) publish()
        }
    }

    private fun cancelToastTimers() {
        val toastIds = activity.toasts.map { it.id }.toSet()
        toastIds.forEach { id ->
            timerJobs.remove(id)?.cancel()
        }
    }

    private fun cancelAllTimers() {
        timerJobs.values.forEach(Job::cancel)
        timerJobs.clear()
    }

    private fun nowSeconds(): Double = clock().toDouble() / 1000.0

    private fun publish() {
        if (!disposed) onChanged(uiState)
    }
}
