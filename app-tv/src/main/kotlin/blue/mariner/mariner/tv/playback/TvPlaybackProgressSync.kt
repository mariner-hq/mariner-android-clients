package blue.mariner.mariner.tv.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.playback.OnlinePlaybackProgress
import blue.mariner.mariner.core.playback.PlaybackProgressDecision
import blue.mariner.mariner.core.playback.PlaybackProgressGateway
import blue.mariner.mariner.core.playback.PlaybackProgressPolicy
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.tv.gateway.TvGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Serializes TV progress decisions and requests around [PlaybackProgressPolicy].
 * Throttles periodic writes, saves seek/final updates, skips duplicate finals
 * and keeps failed saves retryable without advancing policy state.
 */
internal class TvPlaybackProgressSync(
    private val gateway: TvGateway,
    private val isCurrentAccount: (SessionSignOutFence) -> Boolean,
    private val onUnauthorized: (SessionSignOutFence) -> Unit
) {
    private val policy = PlaybackProgressPolicy()
    private val mutex = Mutex()
    private var writes: PlaybackWrites? = null
    private var epoch: Long = 0L
    private var allowedPreviousFinalEpoch: Long? = null

    var online: OnlinePlaybackProgress? = null
        private set

    fun reset(itemId: String? = null, account: SessionSignOutFence? = null) {
        writes = null
        online?.invalidate()
        online = if (itemId != null && account != null) {
            val progress = PlaybackWrites(gateway, account)
            writes = progress
            OnlinePlaybackProgress(progress, itemId, account.userId) { isCurrentAccount(account) }
        } else {
            null
        }
        epoch += 1
        allowedPreviousFinalEpoch = null
        policy.reset()
    }

    // Close can race a queued final, or skip it after a successful pause or Ended save.
    fun publishAfterSaves(scope: CoroutineScope, changes: TvPlaybackChanges) {
        scope.launch {
            mutex.withLock {
                writes?.savedAccount?.takeIf(isCurrentAccount)?.let(changes::publish)
            }
        }
    }

    /** Resets playback policy but lets an in-flight Ended final save still persist. */
    fun resetForReplay() {
        val previous = epoch
        epoch += 1
        allowedPreviousFinalEpoch = previous
        policy.reset()
    }

    fun save(
        scope: CoroutineScope,
        positionMs: Long,
        durationMs: Long,
        trigger: PlaybackProgressTrigger,
        isOperationCurrent: () -> Boolean,
        account: SessionSignOutFence
    ) {
        if (durationMs <= 0L) return
        val saveEpoch = epoch
        val positionSeconds = positionMs / 1000.0
        val durationSeconds = durationMs / 1000.0
        scope.launch {
            mutex.withLock {
                val stale = saveEpoch != epoch
                val preserveReplayFinal = trigger == PlaybackProgressTrigger.Final &&
                    saveEpoch == allowedPreviousFinalEpoch
                if (stale && !preserveReplayFinal) return@withLock
                if (trigger != PlaybackProgressTrigger.Final && !isOperationCurrent()) {
                    return@withLock
                }
                if (!isCurrentAccount(account)) return@withLock
                val decision = policy.decide(positionSeconds, durationSeconds, trigger)
                val save = decision as? PlaybackProgressDecision.Save ?: return@withLock
                try {
                    online?.save(save, saveEpoch) ?: return@withLock
                    if (saveEpoch == epoch) policy.onSaveSucceeded(save)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: MarinerError) {
                    if (saveEpoch == epoch) policy.onSaveFailed()
                    if (error is MarinerError.Unauthorized && isCurrentAccount(account)
                    ) {
                        onUnauthorized(account)
                    }
                }
            }
        }
    }
}

// OnlinePlaybackProgress.save also returns normally for ignored writes and retired launches.
private class PlaybackWrites(
    private val gateway: PlaybackProgressGateway,
    private val account: SessionSignOutFence
) : PlaybackProgressGateway by gateway {
    var savedAccount: SessionSignOutFence? = null
        private set

    override suspend fun updatePlaybackState(itemId: String, request: PlaybackUpdateRequest) =
        gateway.updatePlaybackState(itemId, request)?.also {
            if (it.mediaItemId == itemId) savedAccount = account
        }

    override suspend fun updatePlaybackSync(itemId: String, request: PlaybackSyncRequest) =
        gateway.updatePlaybackSync(itemId, request).also {
            if (
                it.viewerId == account.userId &&
                it.state?.mediaItemId == itemId &&
                (it.outcome == "applied" || it.outcome == "duplicate")
            ) {
                savedAccount = account
            }
        }
}
