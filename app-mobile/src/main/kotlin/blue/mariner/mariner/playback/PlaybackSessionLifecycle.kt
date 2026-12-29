package blue.mariner.mariner.playback

import blue.mariner.mariner.R
import blue.mariner.mariner.core.playback.PlaybackPhaseEvent
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.core.session.SessionStorageException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal fun PlaybackSessionController.currentPositionMs(): Long = lifecycle.positionMs(
    enginePositionMs = if (resources.isPlayerActive()) {
        timeline.absolutePositionMs()
    } else {
        null
    },
    fallbackPositionMs = chosenStartPositionMs ?: 0L
)

internal fun PlaybackSessionController.currentDurationMs(): Long =
    lifecycle.durationMs(timeline.durationMs())

internal fun PlaybackSessionController.handleUnauthorizedFailure() {
    if (machine.authExpired) return
    val account = observedAccount
    if (account != null && !isCurrentAccount(account)) return
    invalidateAttempt()
    lifecycle.clearSource()
    resetExtras()
    val message = context.getString(R.string.login_sessionExpired)
    machine.apply(PlaybackPhaseEvent.Unauthorized(message))
    publishState()
    resources.releaseAttempt()
    resources.clearPendingRecovery()
    cleanupScope.launch {
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }
}

internal fun PlaybackSessionController.requestCurrentProgressSave(
    scope: CoroutineScope,
    trigger: PlaybackProgressTrigger,
    positionOverrideMs: Long? = null,
    durationOverrideMs: Long? = null
) {
    val itemId = currentItemId ?: return
    val durationMs = durationOverrideMs ?: currentDurationMs()
    if (durationMs <= 0L) return
    val positionMs = positionOverrideMs ?: lifecycle.parked?.positionMs
        ?: timeline.absolutePositionMs()
    val operation = generation
    progressSync.save(
        scope = scope,
        itemId = itemId,
        positionMs = positionMs,
        durationMs = durationMs,
        trigger = trigger,
        isOperationCurrent = { operation == generation },
        account = observedAccount,
        local = localPlayback
    )
}
