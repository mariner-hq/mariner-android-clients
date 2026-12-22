package blue.mariner.mariner.tv.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.playback.PlaybackProgressDecision
import blue.mariner.mariner.core.playback.PlaybackProgressPolicy
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.session.TvAccountIdentity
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
    private val isCurrentAccount: (TvAccountIdentity?) -> Boolean,
    private val onUnauthorized: () -> Unit
) {
    private val policy = PlaybackProgressPolicy()
    private val mutex = Mutex()
    private var epoch: Long = 0L
    private var allowedPreviousFinalEpoch: Long? = null

    fun reset() {
        epoch += 1
        allowedPreviousFinalEpoch = null
        policy.reset()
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
        account: TvAccountIdentity?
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
                if (account != null && !isCurrentAccount(account)) return@withLock
                val decision = policy.decide(positionSeconds, durationSeconds, trigger)
                val save = decision as? PlaybackProgressDecision.Save ?: return@withLock
                try {
                    gateway.updatePlaybackState(
                        itemId,
                        PlaybackUpdateRequest(save.positionSeconds, save.durationSeconds)
                    )
                    if (saveEpoch == epoch) policy.onSaveSucceeded(save)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: MarinerError) {
                    if (saveEpoch == epoch) policy.onSaveFailed()
                    if (error is MarinerError.Unauthorized &&
                        (account == null || isCurrentAccount(account))
                    ) {
                        onUnauthorized()
                    }
                }
            }
        }
    }
}
