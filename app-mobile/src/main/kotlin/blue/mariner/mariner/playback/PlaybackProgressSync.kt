package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.playback.PlaybackProgressDecision
import blue.mariner.mariner.core.playback.PlaybackProgressPolicy
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.session.AccountIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Serializes progress decisions and requests around [PlaybackProgressPolicy].
 * Local playback persists progress locally first and only attempts bounded
 * best-effort server sync with backoff after transport failures. Online
 * playback keeps the existing server-first policy retry behavior.
 */
internal class PlaybackProgressSync(
    private val gateway: PlaybackGateway,
    private val isCurrentAccount: (AccountIdentity?) -> Boolean,
    private val onUnauthorized: () -> Unit,
    private val timing: PlaybackTiming = PlaybackTiming(),
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val policy = PlaybackProgressPolicy()
    private val mutex = Mutex()
    private var epoch: Long = 0L
    private var allowedPreviousFinalEpoch: Long? = null
    private var serverSyncJob: Job? = null
    private var serverSyncToken: Long = 0L
    private var serverFailures: Int = 0
    private var serverNextAttemptAt: Long = 0L

    fun reset() {
        epoch += 1
        allowedPreviousFinalEpoch = null
        policy.reset()
        serverSyncJob?.cancel()
        serverSyncJob = null
        serverSyncToken += 1
        resetServerBackoff()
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
        account: AccountIdentity?,
        local: Boolean = false
    ): Job? {
        if (durationMs <= 0L) return null
        val saveEpoch = epoch
        val positionSeconds = positionMs / 1000.0
        val durationSeconds = durationMs / 1000.0
        val expectedAccount = account?.let { PlaybackLocalAccount(it.serverUrl, it.userId) }
        return scope.launch {
            mutex.withLock {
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
                    val saved = saveLocal(itemId, save, expectedAccount)
                    if (saved) {
                        if (saveEpoch == epoch) policy.onSaveSucceeded(save)
                        scheduleServerSync(
                            scope = scope,
                            itemId = itemId,
                            save = save,
                            expectedAccount = expectedAccount,
                            saveEpoch = saveEpoch,
                            account = account,
                            allowed = saveEpoch == epoch || preserveReplayFinal
                        )
                    }
                } else {
                    saveOnline(save, itemId, account, saveEpoch)
                }
            }
        }
    }

    private suspend fun saveLocal(
        itemId: String,
        save: PlaybackProgressDecision.Save,
        expectedAccount: PlaybackLocalAccount?
    ): Boolean = try {
        gateway.saveLocalResume(
            itemId = itemId,
            positionSeconds = save.positionSeconds,
            durationSeconds = save.durationSeconds,
            completed = save.completesPlayback,
            expectedAccount = expectedAccount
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
        itemId: String,
        account: AccountIdentity?,
        saveEpoch: Long
    ) {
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

    private fun scheduleServerSync(
        scope: CoroutineScope,
        itemId: String,
        save: PlaybackProgressDecision.Save,
        expectedAccount: PlaybackLocalAccount?,
        saveEpoch: Long,
        account: AccountIdentity?,
        allowed: Boolean
    ) {
        if (!allowed) return
        if (account != null && !isCurrentAccount(account)) return
        if (clock() < serverNextAttemptAt) return
        if (serverSyncJob?.isActive == true) return
        val token = ++serverSyncToken
        serverSyncJob = scope.launch {
            try {
                gateway.updatePlaybackState(
                    itemId,
                    PlaybackUpdateRequest(save.positionSeconds, save.durationSeconds)
                )
                if (token == serverSyncToken) resetServerBackoff()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (error is MarinerError.Unauthorized &&
                    (account == null || isCurrentAccount(account))
                ) {
                    onUnauthorized()
                } else {
                    recordServerFailure(token)
                }
            } catch (_: RuntimeException) {
                recordServerFailure(token)
            } finally {
                if (token == serverSyncToken) serverSyncJob = null
            }
        }
    }

    private fun recordServerFailure(token: Long) {
        if (token != serverSyncToken) return
        val delays = timing.progressServerRetryDelaysMs
        if (delays.isEmpty()) return
        val index = serverFailures.coerceAtMost(delays.lastIndex)
        val delayMs = delays[index].coerceAtLeast(0L)
        serverFailures = (serverFailures + 1).coerceAtMost(delays.size)
        serverNextAttemptAt = clock() + delayMs
    }

    private fun resetServerBackoff() {
        serverFailures = 0
        serverNextAttemptAt = 0L
    }
}
