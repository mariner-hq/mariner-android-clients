package blue.mariner.mariner.core.playback.party

/**
 * Pure tracking of one in-flight shared subtitle burn-in change.
 *
 * The server confirms the selection only through the re-minted session's
 * `subtitle_track_id`; the pending request clears when that snapshot lands or
 * expires. Mirrors Apple `PartyBurnRequestTracker`.
 */
class PartyBurnRequestTracker(pending: Pending? = null) {
    sealed interface Pending {
        data class Select(val trackId: String) : Pending

        data object Clear : Pending
    }

    var pending: Pending? = pending
        private set

    val isPending: Boolean
        get() = pending != null

    val pendingTrackId: String?
        get() = (pending as? Pending.Select)?.trackId

    val isClearing: Boolean
        get() = pending == Pending.Clear

    fun begin(selectTrackId: String?) {
        val trimmed = selectTrackId?.trim()?.takeIf { it.isNotEmpty() }
        pending = if (trimmed != null) Pending.Select(trimmed) else Pending.Clear
    }

    fun fail() {
        pending = null
    }

    fun expire(expected: Pending) {
        if (pending == expected) pending = null
    }

    /** Returns true when the server snapshot satisfies the pending change. */
    fun observe(sharedTrackId: String?): Boolean {
        val current = pending ?: return false
        val satisfied = when (current) {
            is Pending.Select -> sharedTrackId == current.trackId
            Pending.Clear -> sharedTrackId == null
        }
        if (!satisfied) return false
        pending = null
        return true
    }

    /**
     * Deduplicates a selection against the shared track and any in-flight
     * request, matching WebUI pending-over-room precedence.
     */
    fun shouldSendSelect(trackId: String, currentSharedTrackId: String?): Boolean {
        val candidate = trackId.trim().takeIf { it.isNotEmpty() } ?: return false
        return when (val current = pending) {
            Pending.Clear -> true
            is Pending.Select -> current.trackId != candidate
            null -> currentSharedTrackId != candidate
        }
    }

    fun shouldSendClear(currentSharedTrackId: String?): Boolean = when (pending) {
        Pending.Clear -> false
        is Pending.Select -> true
        null -> currentSharedTrackId != null
    }
}
