package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.OfflinePlaybackWriter
import blue.mariner.mariner.core.playback.OnlinePlaybackProgress
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.core.playback.PlaybackProgressDecision
import blue.mariner.mariner.core.playback.PlaybackProgressPolicy
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.core.session.SessionSignOutFence
import kotlin.math.abs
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
    private var unmeasuredPosition: Double? = null

    fun captureLocal(writer: OfflinePlaybackWriter?) {
        if (localWriter == null) localWriter = writer
    }

    var online: OnlinePlaybackProgress? = null
        private set

    fun reset(itemId: String? = null, account: SessionSignOutFence? = null) {
        online?.invalidate()
        online = if (itemId != null && account != null) {
            OnlinePlaybackProgress(
                gateway,
                itemId,
                account.userId,
                onAccepted = gateway::onProgressAccepted,
                isCurrent = { isCurrentAccount(account) }
            )
        } else {
            null
        }
        epoch += 1
        allowedPreviousFinalEpoch = null
        policy.reset()
        localWriter = null
        unmeasuredPosition = null
    }

    /** Resets playback policy but lets an in-flight Ended final save still persist. */
    fun resetForReplay() {
        val previous = epoch
        epoch += 1
        allowedPreviousFinalEpoch = previous
        unmeasuredPosition = null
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
        local: Boolean = false,
        profile: PlaybackProfile = PlaybackProfile()
    ): Job? {
        if (durationMs <= 0L && (!local || positionMs <= 0L)) return null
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
                if (durationMs <= 0L) {
                    // Room accepts a position alone. Keep it out of the outbox and
                    // let the first measured update pass even at the same position.
                    val previous = unmeasuredPosition ?: 0.0
                    if (trigger == PlaybackProgressTrigger.Periodic &&
                        abs(positionSeconds - previous) <
                        PlaybackProgressPolicy.DEFAULT_MINIMUM_POSITION_DELTA_SECONDS
                    ) {
                        return@withLock
                    }
                    if (saveLocal(itemId, positionSeconds, null, false, account, writer) &&
                        saveEpoch == epoch
                    ) {
                        unmeasuredPosition = positionSeconds
                    }
                    return@withLock
                }
                val decision = policy.decide(positionSeconds, durationSeconds, trigger, profile)
                val save = decision as? PlaybackProgressDecision.Save ?: return@withLock
                if (local) {
                    val saved = saveLocal(
                        itemId,
                        save.positionSeconds,
                        save.durationSeconds,
                        save.completesPlayback,
                        account,
                        writer
                    )
                    if (saved && saveEpoch == epoch) {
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
        positionSeconds: Double,
        durationSeconds: Double?,
        completed: Boolean,
        account: SessionSignOutFence,
        writer: OfflinePlaybackWriter?
    ): Boolean = try {
        gateway.saveLocalResume(
            itemId = itemId,
            positionSeconds = positionSeconds,
            durationSeconds = durationSeconds,
            completed = completed,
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
            val receipt = online?.save(save, saveEpoch) ?: return
            if (saveEpoch == epoch) {
                policy.onSaveSucceeded(save, receipt.completed)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (saveEpoch == epoch) policy.onSaveFailed()
            if (error is MarinerError.Unauthorized) onUnauthorized(account)
        }
    }
}
