package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import kotlin.uuid.Uuid
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

enum class DetailPlayAction { Play, Resume, PlayAgain }

internal fun playAction(completed: Boolean?, position: Double?): DetailPlayAction = when {
    completed == true -> DetailPlayAction.PlayAgain
    position != null && position.isFinite() && position > 0 -> DetailPlayAction.Resume
    else -> DetailPlayAction.Play
}

/** A retry after an ambiguous PUT must first establish the current revision by GET. */
@ConsistentCopyVisibility
data class ItemWatched internal constructor(
    val snapshot: PlaybackSyncResponse?,
    val busy: Boolean = false,
    val needsRead: Boolean = false,
    val conflict: Boolean = false,
    internal val pending: PlaybackSyncRequest? = null
) {
    val completed get() = snapshot?.state?.completed == true

    internal fun command(): PlaybackSyncRequest? {
        if (busy || needsRead) return null
        pending?.let { return it }
        val base = snapshot ?: return null
        val id = Uuid.random().toString()
        return if (completed) {
            PlaybackSyncRequest.reset(id, base.revision, base.viewerId)
        } else {
            PlaybackSyncRequest.watched(id, base.revision, base.viewerId)
        }
    }

    internal fun observed(current: PlaybackSyncResponse): ItemWatched {
        if (pending == null) return ItemWatched(current)
        if (current.revision == snapshot?.revision) return copy(busy = false, needsRead = false)
        return ItemWatched(current, conflict = !current.matches(pending))
    }
}

internal fun ItemDetail.watchedState(id: String, viewer: String): ItemWatched? {
    if (this.id != id || id.isBlank() || missingSince != null || viewer.isBlank()) return null
    val status = watched?.takeIf { it.eligible } ?: return null
    val seed = status.snapshot?.takeIf { it.outcome == "current" && it.valid(id, viewer) }
    return ItemWatched(seed, needsRead = seed == null)
}

private fun PlaybackSyncResponse.valid(id: String, viewer: String): Boolean {
    if (viewerId != viewer || version != 1 || !transportReadOnly || launchId != null) return false
    if (revision < 0 || revision == Long.MAX_VALUE) return false
    val saved = state ?: return true
    return revision > 0 &&
        saved.mediaItemId == id &&
        saved.durationSeconds in 0.0..31_536_000.0 &&
        saved.positionSeconds in 0.0..saved.durationSeconds
}

private fun PlaybackSyncResponse.matches(request: PlaybackSyncRequest): Boolean =
    revision == requireNotNull(request.baseRevision) + 1 &&
        (if (request.intent == "reset") state == null else state?.completed == true)

internal suspend fun DiscoveryGateway.resolveWatched(
    id: String,
    viewer: String,
    previous: ItemWatched,
    command: PlaybackSyncRequest?,
    current: () -> Boolean
): ItemWatched {
    val base = previous.snapshot?.revision ?: 0L
    if (command != null) {
        val reply = try {
            changeWatched(id, command)
        } catch (error: MarinerError) {
            if (error is MarinerError.Unauthorized) throw error
            if (error is MarinerError.Server &&
                error.statusCode in 400..499 &&
                error.statusCode != 408
            ) {
                return previous.copy(needsRead = true, pending = null, conflict = false)
            }
            // The server may have committed even if the response was lost.
            null
        }
        if (reply != null && reply.valid(id, viewer) && reply.revision >= base) {
            when (reply.outcome) {
                "conflict" -> return ItemWatched(reply, conflict = true)
                "applied", "duplicate" -> if (reply.matches(command)) return ItemWatched(reply)
            }
        }
    }
    currentCoroutineContext().ensureActive()
    val observed = if (current()) watchedSnapshot(id) else null
    val uncertain = previous.copy(pending = command ?: previous.pending, conflict = false)
    if (observed == null ||
        !observed.valid(id, viewer) ||
        observed.outcome != "current" ||
        observed.revision < base ||
        (observed.revision == base && observed.state != previous.snapshot?.state)
    ) {
        return uncertain.copy(needsRead = true)
    }
    return uncertain.observed(observed)
}
