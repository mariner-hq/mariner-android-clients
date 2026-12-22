package blue.mariner.mariner.party

import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.party.PartyControlAction
import blue.mariner.mariner.core.playback.party.PartyControlRules
import blue.mariner.mariner.core.playback.party.PartySeekHold
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun PartyLiveViewModel.togglePlayback() {
    val playing = mutableState.value.detail?.transport?.playing == true
    val action = if (playing) PartyControlAction.Pause else PartyControlAction.Play
    viewModelScope.launch { sendControlAction(action) }
}

internal fun PartyLiveViewModel.seekTo(seconds: Double) {
    if (closed || backgrounded || isTerminalPhase()) return
    val duration = resolveDuration()
    val target = PartySeekHold.clampedTarget(seconds, duration)
    val hold = PartySeekHold.started(target, nowSeconds())
    seekHold = hold
    scheduleSeekHoldExpiry(hold)
    publish()
    viewModelScope.launch {
        val sent = sendControlAction(PartyControlAction.Seek(target))
        if (!sent) {
            clearSeekHold(hold)
            publish()
        }
    }
}

internal fun PartyLiveViewModel.skip(bySeconds: Double) {
    seekTo(mutableState.value.positionSeconds + bySeconds)
}

internal suspend fun PartyLiveViewModel.sendControlAction(action: PartyControlAction): Boolean {
    val operation = generation
    if (closed || backgrounded || !isCurrent(operation)) return false
    if (isTerminalPhase()) return false
    if (pendingControlCount > 0) return false
    if (PartyControlRules.validate(action) != null) return false
    val duration = resolveDuration()
    val normalized = PartyControlRules.normalized(action, duration) ?: return false
    pendingControlCount += 1
    publish()
    return try {
        partyGateway.controlParty(partyId, normalized)
        if (!isCurrent(operation)) return false
        actionError = null
        publish()
        true
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: MarinerError) {
        if (!isCurrent(operation)) return false
        if (error is MarinerError.Unauthorized) {
            routeUnauthorized(operation)
        } else {
            actionError = errorMessages.partyMessage(error)
            publish()
        }
        false
    } finally {
        if (operation == generation) {
            pendingControlCount = (pendingControlCount - 1).coerceAtLeast(0)
            publish()
        }
    }
}
