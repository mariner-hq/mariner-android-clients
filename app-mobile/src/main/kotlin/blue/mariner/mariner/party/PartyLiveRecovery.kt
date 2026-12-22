package blue.mariner.mariner.party

import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyRoomUpdate
import kotlinx.coroutines.CancellationException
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
    attachJob?.cancel()
    attachJob = null
    attachedSessionId = null
    attachingSessionId = null
    attachedTimebase = null
    hasPreparedItem = false
    engineReady = false
    engineBuffering = false
    engineEnded = false
    endedSessionId = null
    engine.release()
    setPhase(PartyLivePhase.Loading)
    publish()
    if (backgrounded) return
    sessionRecoveryJob?.cancel()
    val operation = generation
    val baselineRevision = roomState.revision
    sessionRecoveryJob = viewModelScope.launch {
        try {
            val fresh = partyGateway.party(partyId)
            if (!isCurrent(operation) || closed || backgrounded) return@launch
            deliverRecoveryDetail(fresh, operation, baselineRevision)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (!isCurrent(operation) || closed || backgrounded) return@launch
            when {
                error is MarinerError.Unauthorized -> routeUnauthorized(operation)
                error is MarinerError.Server &&
                    (error.statusCode == 404 || error.statusCode == 410) ->
                    endRoom(PartyLivePhase.Ended(PartyEndReason.ItemCompleted))
                else -> failWith(errorMessages.partyMessage(error), retryable = true)
            }
        }
    }
}

private fun PartyLiveViewModel.deliverRecoveryDetail(
    fresh: PartyDetail,
    operation: Long,
    baselineRevision: Long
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
    val update = roomState.applyResync(
        fresh = fresh,
        generation = roomState.streamGeneration,
        viewerId = viewerId,
        expectedRevision = baselineRevision
    )
    when (update) {
        is PartyRoomUpdate.IgnoredStale -> return
        is PartyRoomUpdate.IgnoredEnded -> {
            endRoom(PartyLivePhase.Ended(roomState.ended?.reason))
            return
        }
        is PartyRoomUpdate.AccessLost -> {
            onAccessLost(update.detail)
            return
        }
        is PartyRoomUpdate.Applied -> {
            updateDetail(update.detail)
            chatManager?.absorbBackfill(fresh.recentChat)
            subtitleController?.observeSharedTrack(update.detail.sharedSubtitleTrackId)
        }
        else -> {
            updateDetail(fresh)
            chatManager?.absorbBackfill(fresh.recentChat)
            subtitleController?.observeSharedTrack(fresh.sharedSubtitleTrackId)
        }
    }
    publish()
    if (roomStream == null) startRoomStream(operation)
    applyTransport(transport, fresh.durationSeconds, operation)
}
