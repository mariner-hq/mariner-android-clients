package blue.mariner.mariner.party

import kotlinx.coroutines.flow.update

internal fun PartyLiveViewModel.onBackground() {
    if (closed) return
    backgrounded = true
    stopRoomStream()
    chatManager?.cancelSending()
    subtitleController?.onBackground()
    cancelResync()
    loadJob?.cancel()
    loadJob = null
    cancelPendingAttach()
    engine.pause()
    clearSeekHold()
}

internal fun PartyLiveViewModel.onForeground() {
    if (closed || partyId.isBlank()) return
    if (mutableState.value.phase is PartyLivePhase.Ended) return
    backgrounded = false
    if (!loadedParty) {
        if (mutableState.value.phase is PartyLivePhase.Loading) load(partyId)
        return
    }
    resyncLiveRoom(returningToForeground = true)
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
    closeRoom(leave = true)
}

internal fun PartyLiveViewModel.closeAfterEnd() {
    if (closed) return
    val phase = mutableState.value.phase
    val shouldLeave = when (phase) {
        PartyLivePhase.PlaybackEnded -> viewerIsMember()
        is PartyLivePhase.Failed -> phase.canRetry && !unauthorizedRouted && viewerIsMember()
        else -> false
    }
    closeRoom(leave = shouldLeave)
}

private fun PartyLiveViewModel.closeRoom(leave: Boolean) {
    val leavingPartyId = partyId
    val leavingOwner = owner
    closed = true
    teardownResources()
    mutableState.update { it.copy(isClosed = true) }
    if (leave) leaveDispatcher.leave(leavingPartyId, leavingOwner)
}

internal fun PartyLiveViewModel.teardownResources() {
    loadedParty = false
    loadJob?.cancel()
    loadJob = null
    cancelResync()
    clearSeekHold()
    stopRoomStream()
    releasePlayer()
    observation = null
    chatManager?.dispose()
    chatManager = null
    subtitleController?.dispose()
    subtitleController = null
}
