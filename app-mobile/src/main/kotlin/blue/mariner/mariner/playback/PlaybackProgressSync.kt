package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.OfflinePlaybackWriter
import blue.mariner.mariner.core.playback.OnlinePlaybackProgress
import blue.mariner.mariner.core.playback.PlaybackProgressDecision
import blue.mariner.mariner.core.playback.PlaybackProgressPolicy
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.core.session.SessionSignOutFence
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Serializes progress decisions and requests around [PlaybackProgressPolicy].
 * Local saves commit to Room. Connected work owns delivery and retries.
 */
internal class PlaybackProgressSync(
    private val gateway: PlaybackGateway,
    private val isCurrentAccount: (SessionSignOutFence) -> Boolean,
    private val onUnauthorized: (SessionSignOutFence) -> Unit
) {
    private val policy = PlaybackProgressPolicy()
    private val mutex = Mutex()
    private var epoch: Long = 0L
    private var allowedPreviousFinalEpoch: Long? = null
    private var localWriter: OfflinePlaybackWriter? = null

    fun captureLocal(writer: OfflinePlaybackWriter?) {
        if (localWriter == null) localWriter = writer
    }

    var online: OnlinePlaybackProgress? = null
        private set

    fun reset(itemId: String? = null, account: SessionSignOutFence? = null) {
        online?.invalidate()
        online = if (itemId != null && account != null) {
            OnlinePlaybackProgress(gateway, itemId, account.userId) { isCurrentAccount(account) }
        } else {
            null
        }
        epoch += 1
        allowedPreviousFinalEpoch = null
        policy.reset()
        localWriter = null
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
        itemId: String,
        positionMs: Long,
        durationMs: Long,
        trigger: PlaybackProgressTrigger,
        isOperationCurrent: () -> Boolean,
        account: SessionSignOutFence,
        local: Boolean = false
    ): Job? {
        if (durationMs <= 0L) return null
        val saveEpoch = epoch
        val writer = localWriter
        val positionSeconds = positionMs / 1000.0
        val durationSeconds = durationMs / 1000.0
        return scope.launch {
            mutex.withLock {
                if (!isCurrentAccount(account)) return@withLock
                val stale = saveEpoch != epoch
                val preserveReplayFinal = trigger == PlaybackProgressTrigger.Final &&
                    saveEpoch == allowedPreviousFinalEpoch
                if (stale && !preserveReplayFinal) return@withLock
                if (trigger != PlaybackProgressTrigger.Final && !isOperationCurrent()) {
                    return@withLock
                }
                val decision = policy.decide(positionSeconds, durationSeconds, trigger)
                val save = decision as? PlaybackProgressDecision.Save ?: return@withLock
                if (local) {
                    if (saveLocal(itemId, save, account, writer) && saveEpoch == epoch) {
                        policy.onSaveSucceeded(save)
                    }
                } else {
                    saveOnline(save, account, saveEpoch)
                }
            }
        }
    }

    private suspend fun saveLocal(
        itemId: String,
        save: PlaybackProgressDecision.Save,
        account: SessionSignOutFence,
        writer: OfflinePlaybackWriter?
    ): Boolean = try {
        gateway.saveLocalResume(
            itemId = itemId,
            positionSeconds = save.positionSeconds,
            durationSeconds = save.durationSeconds,
            completed = save.completesPlayback,
            expectedAccount = PlaybackLocalAccount(
                account.serverUrl,
                account.userId,
                writer,
                account
            )
        )
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: MarinerError) {
        false
    } catch (_: RuntimeException) {
        false
    }

    private suspend fun saveOnline(
        save: PlaybackProgressDecision.Save,
        account: SessionSignOutFence,
        saveEpoch: Long
    ) {
        try {
            online?.save(save, saveEpoch) ?: return
            if (saveEpoch == epoch) policy.onSaveSucceeded(save)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (saveEpoch == epoch) policy.onSaveFailed()
            if (error is MarinerError.Unauthorized) onUnauthorized(account)
        }
    }
}
