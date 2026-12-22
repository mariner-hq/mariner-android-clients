package blue.mariner.mariner.core.playback.party

/** Toast preview for a new text message while chat is closed. */
data class PartyChatToast(
    val id: Long,
    val userId: String,
    val displayName: String,
    val body: String
) {
    constructor(message: PartyChatMessage) : this(
        id = message.id,
        userId = message.userId,
        displayName = message.displayName,
        body = message.body
    )
}

/** Fly-over reaction burst from one incoming reaction message. */
data class PartyReactionBurst(val id: Long, val emoji: String) {
    constructor(message: PartyChatMessage) : this(id = message.id, emoji = message.body)
}

/** What one incoming message produced for the UI. */
data class PartyChatActivityChange(
    val toast: PartyChatToast? = null,
    val reaction: PartyReactionBurst? = null,
    val isNew: Boolean
)

/**
 * Pure room-chat activity state matching Apple `PartyChatActivity`.
 *
 * Pre-existing history is absorbed silently (no unread, no toasts). New text
 * while chat is closed raises unread and a toast preview; reactions only fly
 * over. Opening chat marks text read and clears toasts. Message ids are
 * monotonic, so duplicate or late lower ids are ignored.
 */
class PartyChatActivity(val roomId: String = "", isOpen: Boolean = false) {
    var isOpen: Boolean = isOpen
        private set

    var lastSeenMessageId: Long? = null
        private set

    var lastObservedMessageId: Long? = null
        private set

    private val toastList = mutableListOf<PartyChatToast>()
    private val reactionList = mutableListOf<PartyReactionBurst>()
    private val toastDeadlines = mutableMapOf<Long, Double>()
    private val reactionDeadlines = mutableMapOf<Long, Double>()

    val toasts: List<PartyChatToast>
        get() = toastList.toList()

    val visibleReactions: List<PartyReactionBurst>
        get() = reactionList.toList()

    fun absorbHistory(messages: List<PartyChatMessage>) {
        val latest = messages.maxOfOrNull { it.id } ?: return
        lastObservedMessageId = maxOf(lastObservedMessageId ?: latest, latest)
        lastSeenMessageId = maxOf(lastSeenMessageId ?: latest, latest)
    }

    /**
     * Resync backfill replaces the ring silently. An open chat marks the
     * backfill read and clears toasts; a closed chat counts newer text as
     * unread through the normal derived count.
     */
    fun absorbBackfill(messages: List<PartyChatMessage>, isOpen: Boolean) {
        val latest = messages.maxOfOrNull { it.id } ?: return
        lastObservedMessageId = maxOf(lastObservedMessageId ?: latest, latest)
        if (isOpen) {
            lastSeenMessageId = maxOf(lastSeenMessageId ?: latest, latest)
            clearToasts()
        }
    }

    fun setOpen(open: Boolean, messages: List<PartyChatMessage>) {
        isOpen = open
        val latest = messages.maxOfOrNull { it.id }
        if (latest != null) {
            lastObservedMessageId = maxOf(lastObservedMessageId ?: latest, latest)
            if (open) {
                lastSeenMessageId = maxOf(lastSeenMessageId ?: latest, latest)
            }
        }
        if (open) {
            clearToasts()
        } else if (latest != null) {
            lastSeenMessageId = maxOf(lastSeenMessageId ?: latest, latest)
        }
    }

    fun unreadCount(messages: List<PartyChatMessage>): Int {
        if (isOpen) return 0
        return messages.count { message ->
            if (message.kind != PartyChatKind.Text) {
                false
            } else {
                val seen = lastSeenMessageId
                seen == null || message.id > seen
            }
        }
    }

    fun receive(message: PartyChatMessage, nowSeconds: Double): PartyChatActivityChange {
        val observed = lastObservedMessageId
        if (observed != null && message.id <= observed) {
            return PartyChatActivityChange(isNew = false)
        }
        lastObservedMessageId = message.id
        if (isOpen) {
            lastSeenMessageId = maxOf(lastSeenMessageId ?: message.id, message.id)
        }
        if (message.kind == PartyChatKind.Reaction) {
            val burst = PartyReactionBurst(message)
            reactionList.add(burst)
            if (reactionList.size > PartyChatPolicy.MAX_VISIBLE_REACTIONS) {
                val overflow = reactionList.size - PartyChatPolicy.MAX_VISIBLE_REACTIONS
                val removed = reactionList.take(overflow)
                removed.forEach { reactionDeadlines.remove(it.id) }
                reactionList.subList(0, overflow).clear()
            }
            reactionDeadlines[burst.id] = nowSeconds + PartyChatPolicy.REACTION_VISIBLE_SECONDS
            return PartyChatActivityChange(reaction = burst, isNew = true)
        }
        if (isOpen) {
            return PartyChatActivityChange(isNew = true)
        }
        val toast = PartyChatToast(message)
        toastList.add(toast)
        if (toastList.size > PartyChatPolicy.MAX_TOASTS) {
            val overflow = toastList.size - PartyChatPolicy.MAX_TOASTS
            val removed = toastList.take(overflow)
            removed.forEach { toastDeadlines.remove(it.id) }
            toastList.subList(0, overflow).clear()
        }
        toastDeadlines[toast.id] = nowSeconds + PartyChatPolicy.TOAST_DURATION_SECONDS
        return PartyChatActivityChange(toast = toast, isNew = true)
    }

    /** Removes expired toasts/reactions; returns true when state changed. */
    fun prune(nowSeconds: Double): Boolean {
        val expiredToasts = toastList.filter { (toastDeadlines[it.id] ?: 0.0) <= nowSeconds }
        val expiredReactions = reactionList.filter {
            (reactionDeadlines[it.id] ?: 0.0) <= nowSeconds
        }
        if (expiredToasts.isEmpty() && expiredReactions.isEmpty()) return false
        if (expiredToasts.isNotEmpty()) {
            val ids = expiredToasts.map { it.id }.toSet()
            toastList.removeAll { it.id in ids }
            ids.forEach { toastDeadlines.remove(it) }
        }
        if (expiredReactions.isNotEmpty()) {
            val ids = expiredReactions.map { it.id }.toSet()
            reactionList.removeAll { it.id in ids }
            ids.forEach { reactionDeadlines.remove(it) }
        }
        return true
    }

    fun dismissToast(id: Long) {
        toastList.removeAll { it.id == id }
        toastDeadlines.remove(id)
    }

    private fun clearToasts() {
        toastList.clear()
        toastDeadlines.clear()
    }
}
