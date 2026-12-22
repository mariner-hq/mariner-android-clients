package blue.mariner.mariner.party

import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyRoomUpdate
import blue.mariner.mariner.core.session.SessionStorageException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun PartyLiveViewModel.onBackground() {
    if (closed) return
    backgrounded = true
    stopRoomStream()
    chatManager?.cancelSending()
    postForegroundJobCancel()
    if (attachingSessionId != null) {
        attachJob?.cancel()
        attachJob = null
        attachingSessionId = null
    }
    if (hasPreparedItem) engine.pause()
    clearSeekHold()
}

internal fun PartyLiveViewModel.onForeground() {
    if (closed || !loadedParty || partyId.isBlank()) return
    if (mutableState.value.phase is PartyLivePhase.Ended) return
    backgrounded = false
    foregroundJob?.cancel()
    val operation = generation
    foregroundJob = viewModelScope.launch {
        try {
            val fresh = partyGateway.party(partyId)
            if (!isCurrent(operation)) return@launch
            applyForegroundDetail(fresh, operation)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (!isCurrent(operation) || backgrounded) return@launch
            when {
                error is MarinerError.Unauthorized -> routeUnauthorized(operation)
                error is MarinerError.Server &&
                    (error.statusCode == 404 || error.statusCode == 410) ->
                    endRoom(PartyLivePhase.Ended(PartyEndReason.ItemCompleted))
                else -> failWith(errorMessages.partyMessage(error))
            }
        }
    }
}

internal fun PartyLiveViewModel.applyForegroundDetail(fresh: PartyDetail, operation: Long) {
    val currentViewer = sessionGateway.session.value?.userId ?: viewerId
    viewerId = currentViewer
    if (mutableState.value.phase is PartyLivePhase.Failed) {
        setPhase(PartyLivePhase.Loading)
    }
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
    when (update) {
        is PartyRoomUpdate.AccessLost -> {
            onAccessLost(update.detail)
            return
        }
        is PartyRoomUpdate.IgnoredEnded -> return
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
    startRoomStream(operation)
    applyTransport(transport, fresh.durationSeconds, operation)
}

internal fun PartyLiveViewModel.retry() {
    if (partyId.isBlank() || closed) return
    load(partyId)
}

internal fun PartyLiveViewModel.leaveAndClose() {
    if (closed) return
    val operation = generation
    teardownResources(releaseChat = true)
    closed = true
    viewModelScope.launch {
        try {
            partyGateway.leaveParty(partyId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (error is MarinerError.Unauthorized && operation == generation) {
                try {
                    sessionGateway.handleUnauthorized()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: SessionStorageException) {
                    // The session gateway has already exposed the expiry notice.
                }
            }
        } finally {
            mutableState.update { it.copy(isClosed = true) }
        }
    }
}

internal fun PartyLiveViewModel.closeAfterEnd() {
    if (closed) return
    teardownResources(releaseChat = true)
    closed = true
    mutableState.update { it.copy(isClosed = true) }
}

internal fun PartyLiveViewModel.teardownResources(releaseChat: Boolean) {
    loadJob?.cancel()
    loadJob = null
    foregroundJob?.cancel()
    foregroundJob = null
    attachJob?.cancel()
    attachJob = null
    clearSeekHold()
    stopRoomStream()
    releasePlayer()
    resetPlaybackFields()
    if (releaseChat) {
        chatManager?.dispose()
        chatManager = null
        subtitleController?.dispose()
        subtitleController = null
    }
    if (!closed) loadedParty = false
}

internal fun PartyLiveViewModel.postForegroundJobCancel() {
    foregroundJob?.cancel()
    foregroundJob = null
}
