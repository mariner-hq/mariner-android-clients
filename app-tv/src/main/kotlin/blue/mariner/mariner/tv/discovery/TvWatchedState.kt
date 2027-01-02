package blue.mariner.mariner.tv.discovery

import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.playback.PlaybackPlanner
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.tv.gateway.TvGateway
import java.util.UUID

/** Only an authoritative snapshot can offer an action or supply its revision. */
@ConsistentCopyVisibility
data class TvWatchedState internal constructor(
    internal val owner: SessionSignOutFence,
    internal val snapshot: PlaybackSyncResponse,
    internal val busy: Boolean = false,
    internal val failed: Boolean = false,
    internal val needsRead: Boolean = false,
    internal val uncertain: PlaybackSyncRequest? = null
) {
    internal val completed get() = snapshot.state?.completed == true
    internal val resumeMs: Long
        get() {
            val saved = snapshot.state ?: return 0
            val seconds = PlaybackPlanner.resumePosition(
                saved.positionSeconds,
                saved.completed,
                saved.durationSeconds
            )
            return (seconds * 1000).toLong()
        }

    internal fun command(): PlaybackSyncRequest {
        uncertain?.let { return it }
        val id = UUID.randomUUID().toString()
        return if (completed) {
            PlaybackSyncRequest.reset(id, snapshot.revision, owner.userId)
        } else {
            PlaybackSyncRequest.watched(id, snapshot.revision, owner.userId)
        }
    }

    internal fun accept(
        result: PlaybackSyncResponse,
        itemId: String,
        command: PlaybackSyncRequest?
    ): TvWatchedState? {
        if (!result.validFor(owner, itemId) || result.revision < snapshot.revision) return null
        val expectedState = when (command?.intent) {
            "reset" -> result.state == null
            "watched" -> result.state?.completed == true
            else -> false
        }
        val matches = result.revision == snapshot.revision + 1 && expectedState
        return when (result.outcome) {
            "current" -> when {
                command == null || matches -> TvWatchedState(owner, result)
                result.revision == snapshot.revision ->
                    TvWatchedState(owner, result, failed = true, uncertain = command)
                else -> TvWatchedState(owner, result, failed = true)
            }
            "conflict" -> TvWatchedState(owner, result, failed = true)
            "applied", "duplicate" -> if (matches) TvWatchedState(owner, result) else null
            else -> null
        }
    }
}

internal fun ItemDetail.tvWatched(owner: SessionSignOutFence?): TvWatchedState? {
    if (owner == null || missingSince != null || albumId != null || trackNumber != null) return null
    val seed = watched?.takeIf { it.eligible }?.snapshot ?: return null
    if (seed.outcome != "current" || !seed.validFor(owner, id)) return null
    return TvWatchedState(owner, seed)
}

private fun PlaybackSyncResponse.validFor(owner: SessionSignOutFence, itemId: String): Boolean {
    if (version != 1 || !transportReadOnly || launchId != null) return false
    if (viewerId.isBlank() || viewerId != owner.userId) return false
    if (revision !in 0 until Long.MAX_VALUE) return false
    val saved = state ?: return true
    return revision > 0 &&
        saved.mediaItemId == itemId &&
        saved.durationSeconds in 0.0..31_536_000.0 &&
        saved.positionSeconds in 0.0..saved.durationSeconds
}

/** A lost receipt may follow a commit. Never repeat a PUT during reconciliation. */
internal suspend fun TvGateway.changeWatched(
    itemId: String,
    current: TvWatchedState,
    command: PlaybackSyncRequest?,
    stillCurrent: () -> Boolean
): TvWatchedState? {
    if (!stillCurrent()) return null
    if (!current.needsRead && command != null) {
        val reply = try {
            updatePlaybackSync(itemId, command)
        } catch (error: MarinerError) {
            if (error is MarinerError.Unauthorized) throw error
            if (error is MarinerError.Server &&
                error.statusCode in 400..499 &&
                error.statusCode != 408
            ) {
                return current.copy(failed = true, needsRead = true, uncertain = null)
            }
            null
        }
        if (reply != null && reply.outcome != "current") {
            current.accept(reply, itemId, command)?.let { return it }
        }
    }
    if (!stillCurrent()) return null
    val observed = playbackSync(itemId, launch = false) ?: return null
    if (observed.outcome != "current") return null
    return current.accept(observed, itemId, command)
}
