package blue.mariner.mariner.party

import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyRoomUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Recovers from a player 404 while the room is Live.
 *
 * The server may sweep or re-mint the shared HLS session without ending the
 * room. The attached session is invalidated, the room SSE stays open, detail is
 * resynced and the current transport session is attached. Only a gone/ended
 * detail (404/410 or missing transport) ends the live party.
 */
internal fun PartyLiveViewModel.recoverFromSessionNotFound() {
    if (closed) return
    if (mutableState.value.detail?.isLive != true) {
        endRoom(PartyLivePhase.Ended(PartyEndReason.ItemCompleted))
        return
    }
    releasePlayer()
    setPhase(PartyLivePhase.Loading)
    publish()
    if (!backgrounded) resyncLiveRoom(returningToForeground = false)
}

internal fun PartyLiveViewModel.cancelResync() {
    resyncJob?.cancel()
    resyncJob = null
}

/** Foreground and player recovery compete for the same room snapshot. Newer SSE wins. */
internal fun PartyLiveViewModel.resyncLiveRoom(returningToForeground: Boolean) {
    cancelResync()
    val operation = generation
    val revision = roomState.revision
    resyncJob = viewModelScope.launch {
        fun current() = isActive && isCurrent(operation) && !backgrounded
        try {
            val fresh = partyGateway.party(partyId)
            if (!current() || roomState.revision != revision) return@launch
            applyLiveSnapshot(fresh, operation, returningToForeground)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (!current()) return@launch
            when {
                error is MarinerError.Unauthorized -> routeUnauthorized(operation)
                roomState.revision != revision -> return@launch
                error is MarinerError.Server &&
                    (error.statusCode == 404 || error.statusCode == 410) ->
                    endRoom(PartyLivePhase.Ended(PartyEndReason.ItemCompleted))
                else -> failWith(errorMessages.partyMessage(error))
            }
        }
    }
}

private fun PartyLiveViewModel.applyLiveSnapshot(
    fresh: PartyDetail,
    operation: Long,
    returningToForeground: Boolean
) {
    viewerId = sessionGateway.session.value?.userId ?: viewerId
    if (viewerId.isNotBlank() && fresh.seatFor(viewerId) == null) {
        onAccessLost(fresh)
        return
    }
    val transport = fresh.transport
    val session = transport?.session
    if (transport == null || session == null || session.sessionId.isBlank()) {
        endRoom(PartyLivePhase.Ended(null))
        return
    }
    val update = roomState.applyResync(fresh, roomState.streamGeneration, viewerId)
    if (update !is PartyRoomUpdate.Applied) return
    if (returningToForeground && mutableState.value.phase is PartyLivePhase.Failed) {
        setPhase(PartyLivePhase.Loading)
    }
    updateDetail(update.detail)
    chatManager?.absorbBackfill(fresh.recentChat)
    if (returningToForeground) subtitleController?.onForeground(update.detail.itemId)
    publish()
    if (returningToForeground || roomStream == null) startRoomStream(operation)
    applyTransport(transport, fresh.durationSeconds, operation)
    if (returningToForeground &&
        prepared != null &&
        engineReady &&
        mutableState.value.phase is PartyLivePhase.Loading
    ) {
        setPhase(PartyLivePhase.Ready)
    }
}
