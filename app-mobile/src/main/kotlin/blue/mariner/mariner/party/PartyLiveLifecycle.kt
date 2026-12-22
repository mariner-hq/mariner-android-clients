package blue.mariner.mariner.party

import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyRoomUpdate
import blue.mariner.mariner.core.playback.party.PartyTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun PartyLiveViewModel.onBackground() {
    if (closed) return
    backgrounded = true
    stopRoomStream()
    chatManager?.cancelSending()
    subtitleController?.onBackground()
    postForegroundJobCancel()
    sessionRecoveryJob?.cancel()
    sessionRecoveryJob = null
    loadJob?.let { job ->
        if (job.isActive) {
            job.cancel()
            loadCancelledByBackground = true
        }
        loadJob = null
    }
    if (attachingSessionId != null) {
        attachJob?.cancel()
        attachJob = null
        attachingSessionId = null
    }
    engine.pause()
    clearSeekHold()
}

internal fun PartyLiveViewModel.onForeground() {
    if (closed || partyId.isBlank()) return
    if (mutableState.value.phase is PartyLivePhase.Ended) return
    backgrounded = false
    if (loadCancelledByBackground ||
        (!loadedParty && mutableState.value.phase is PartyLivePhase.Loading)
    ) {
        loadCancelledByBackground = false
        val currentPartyId = partyId
        load(currentPartyId)
        return
    }
    if (!loadedParty) return
    foregroundJob?.cancel()
    val operation = generation
    foregroundJob = viewModelScope.launch {
        try {
            val fresh = partyGateway.party(partyId)
            if (!isCurrent(operation) || backgrounded) return@launch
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
                else -> failWith(errorMessages.partyMessage(error), retryable = true)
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
            subtitleController?.onForeground(update.detail.itemId)
        }
        else -> {
            updateDetail(fresh)
            chatManager?.absorbBackfill(fresh.recentChat)
            subtitleController?.observeSharedTrack(fresh.sharedSubtitleTrackId)
            subtitleController?.onForeground(fresh.itemId)
        }
    }
    publish()
    startRoomStream(operation)
    applyTransport(transport, fresh.durationSeconds, operation)
    reconcileForegroundPlayback(transport)
}

internal fun PartyLiveViewModel.reconcileForegroundPlayback(transport: PartyTransport) {
    if (closed || backgrounded) return
    val endedForSession = endedSessionId
    val sessionId = transport.session?.sessionId
    if (endedForSession != null && sessionId == endedForSession) {
        if (mutableState.value.phase !is PartyLivePhase.PlaybackEnded) {
            setPhase(PartyLivePhase.PlaybackEnded)
        }
        publish()
        return
    }
    if (!engineEnded &&
        hasPreparedItem &&
        engineReady &&
        mutableState.value.phase is PartyLivePhase.Loading
    ) {
        setPhase(PartyLivePhase.Ready)
    }
    publish()
}

internal fun PartyLiveViewModel.retry() {
    if (partyId.isBlank() || closed) return
    load(partyId)
}

internal fun PartyLiveViewModel.viewerIsMember(): Boolean {
    val detail = mutableState.value.detail ?: return false
    val viewer = sessionGateway.session.value?.userId?.takeIf { it.isNotBlank() } ?: viewerId
    return viewer.isNotBlank() && detail.seatFor(viewer) != null
}

internal fun PartyLiveViewModel.leaveAndClose() {
    if (closed) return
    val leavingPartyId = partyId
    teardownResources(releaseChat = true)
    closed = true
    mutableState.update { it.copy(isClosed = true) }
    leaveDispatcher.leave(leavingPartyId)
}

internal fun PartyLiveViewModel.closeAfterEnd() {
    if (closed) return
    val phase = mutableState.value.phase
    val shouldLeave = when (phase) {
        PartyLivePhase.PlaybackEnded -> viewerIsMember()
        is PartyLivePhase.Failed -> phase.canRetry && !unauthorizedRouted && viewerIsMember()
        else -> false
    }
    val leavingPartyId = partyId.takeIf { shouldLeave }.orEmpty()
    teardownResources(releaseChat = true)
    closed = true
    mutableState.update { it.copy(isClosed = true) }
    if (shouldLeave) leaveDispatcher.leave(leavingPartyId)
}

internal fun PartyLiveViewModel.teardownResources(releaseChat: Boolean) {
    loadJob?.cancel()
    loadJob = null
    loadCancelledByBackground = false
    foregroundJob?.cancel()
    foregroundJob = null
    sessionRecoveryJob?.cancel()
    sessionRecoveryJob = null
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
