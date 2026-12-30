package blue.mariner.mariner.party

import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyEndReason
import blue.mariner.mariner.core.playback.party.PartyRoomEvent
import blue.mariner.mariner.core.playback.party.PartyRoomState
import blue.mariner.mariner.core.playback.party.PartyRoomUpdate
import blue.mariner.mariner.core.playback.party.PartySessionRules
import blue.mariner.mariner.core.playback.party.PartyState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal suspend fun PartyLobbyViewModel.fetchInitial(operation: Long) {
    if (!isCurrent(operation)) return
    try {
        val detail = partyGateway.party(partyId)
        if (!isCurrent(operation)) return
        applyInitialDetail(detail)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: MarinerError) {
        if (!isCurrent(operation)) return
        when {
            error is MarinerError.Unauthorized -> routeUnauthorized(operation)
            error is MarinerError.Server &&
                (error.statusCode == 404 || error.statusCode == 410) -> {
                mutableState.update {
                    it.copy(
                        isLoading = false,
                        ended = true,
                        endedReason = PartyEndReason.ItemCompleted
                    )
                }
            }
            else -> mutableState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = errorMessages.partyMessage(error)
                )
            }
        }
    }
}

internal fun PartyLobbyViewModel.applyInitialDetail(detail: PartyDetail) {
    val viewer = currentViewerId()
    roomState = PartyRoomState(detail)
    mutableState.update {
        it.copy(
            isLoading = false,
            detail = detail,
            errorMessage = null,
            ended = false,
            viewerId = viewer,
            membershipLost = false
        )
    }
    syncPollingAndStream()
}

internal suspend fun PartyLobbyViewModel.refreshDetail() {
    if (!isCurrent(generation) || !foreground || partyId.isBlank()) return
    val operation = generation
    val state = mutableState.value
    if (state.ended || state.detail == null || state.isBusy) return
    val baselineRevision = roomState.revision
    try {
        val fresh = partyGateway.party(partyId)
        if (!isCurrent(operation)) return
        applyFreshDetail(fresh, expectedRevision = baselineRevision)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: MarinerError) {
        if (!isCurrent(operation)) return
        when {
            error is MarinerError.Unauthorized -> routeUnauthorized(operation)
            error is MarinerError.Server &&
                (error.statusCode == 404 || error.statusCode == 410) -> finishRoomEnded()
            else -> Unit
        }
    }
}

internal fun PartyLobbyViewModel.applyFreshDetail(
    fresh: PartyDetail,
    expectedRevision: Long? = null
) {
    val viewer = currentViewerId()
    val wasMember = mutableState.value.detail?.seatFor(viewer) != null
    val update = roomState.applyResync(
        fresh = fresh,
        generation = roomState.streamGeneration,
        viewerId = viewer,
        expectedRevision = expectedRevision
    )
    if (update is PartyRoomUpdate.IgnoredStale || update is PartyRoomUpdate.IgnoredEnded) return
    val detail = when (update) {
        is PartyRoomUpdate.Applied -> update.detail
        is PartyRoomUpdate.AccessLost -> update.detail
        else -> fresh
    }
    val lostMembership = (update is PartyRoomUpdate.AccessLost) && wasMember
    mutableState.update {
        it.copy(
            detail = detail,
            viewerId = viewer,
            isLoading = false,
            errorMessage = null,
            membershipLost = it.membershipLost || lostMembership
        )
    }
    if (lostMembership) {
        stopRoomStream()
    }
    partyDiscovery.apply(detail)
    syncPollingAndStream()
}

internal fun PartyLobbyViewModel.syncPollingAndStream() {
    val state = mutableState.value
    val detail = state.detail ?: return
    if (!foreground || closed || state.ended) {
        stopStreamAndPoll()
        return
    }
    val shouldStream = PartySessionRules.shouldOpenRoomStream(
        detail = detail,
        viewerId = state.viewerId,
        watching = false
    )
    if (shouldStream) {
        startRoomStreamIfNeeded(detail)
        if (roomStream != null) stopPoll() else ensurePoll()
    } else {
        stopRoomStream()
        ensurePoll()
    }
}

internal fun PartyLobbyViewModel.startRoomStreamIfNeeded(detail: PartyDetail) {
    if (roomStream != null) return
    if (detail.state == PartyState.Live) return
    val viewer = currentViewerId()
    if (viewer.isBlank() || detail.seatFor(viewer) == null) return
    val operation = generation
    val stream = PartyRoomStream(
        partyGateway = partyGateway,
        partyId = partyId,
        viewerId = viewer,
        scope = viewModelScope,
        beginGeneration = { roomState.beginStream() },
        roomRevision = { roomState.revision },
        onRecoveryExhausted = {
            if (isCurrent(operation)) {
                mutableState.update {
                    it.copy(
                        detail = null,
                        errorMessage = context.getString(R.string.party_actionFailed)
                    )
                }
                stopStreamAndPoll()
            }
        },
        onEvent = { event, generation -> onRoomEvent(event, generation) },
        onResync = { fresh, generation -> onRoomResync(fresh, generation) },
        onUnauthorized = { viewModelScope.launch { routeUnauthorized(operation) } },
        onAccessLost = { fresh -> onAccessLost(fresh) },
        onRoomRemoved = { finishRoomEnded() },
        onStreamingChanged = { streaming ->
            if (!closed) {
                mutableState.update { it.copy(isStreaming = streaming) }
                if (!streaming && foreground) ensurePoll()
            }
        },
        sleeper = sleeper
    )
    roomStream = stream
    stopPoll()
    stream.start()
}

internal fun PartyLobbyViewModel.stopRoomStream() {
    val stream = roomStream ?: return
    roomStream = null
    stream.stop()
}

internal fun PartyLobbyViewModel.stopStreamAndPoll() {
    stopRoomStream()
    stopPoll()
}

internal fun PartyLobbyViewModel.ensurePoll() {
    if (pollJob?.isActive == true) return
    if (!foreground || closed) return
    pollJob = viewModelScope.launch {
        while (currentCoroutineContext().isActive && shouldPollNow()) {
            sleeper.sleep(timing.lobbyPollIntervalMs)
            if (!shouldPollNow()) break
            refreshDetail()
        }
    }
}

internal fun PartyLobbyViewModel.shouldPollNow(): Boolean {
    val state = mutableState.value
    return foreground &&
        !closed &&
        !state.ended &&
        state.detail != null &&
        roomStream == null &&
        !state.isLoading
}

internal fun PartyLobbyViewModel.stopPoll() {
    pollJob?.cancel()
    pollJob = null
}

internal fun PartyLobbyViewModel.onRoomEvent(event: PartyRoomEvent, streamGeneration: Long) {
    if (closed || !isCurrent(generation)) return
    val viewer = currentViewerId()
    val update = roomState.apply(event, streamGeneration, viewer)
    if (update is PartyRoomUpdate.IgnoredStale || update is PartyRoomUpdate.IgnoredEnded) return
    when (update) {
        is PartyRoomUpdate.Applied -> {
            mutableState.update { it.copy(detail = update.detail, viewerId = viewer) }
            if (update.detail.isLive) {
                stopRoomStream()
            }
            syncPollingAndStream()
        }
        is PartyRoomUpdate.AccessLost -> {
            mutableState.update {
                it.copy(
                    detail = update.detail,
                    viewerId = viewer,
                    membershipLost = true
                )
            }
            stopRoomStream()
            ensurePoll()
        }
        is PartyRoomUpdate.Ended -> {
            val reason = (event as? PartyRoomEvent.Ended)?.end?.reason
            finishRoomEnded(reason)
        }
        else -> Unit
    }
}

internal fun PartyLobbyViewModel.onRoomResync(fresh: PartyDetail, streamGeneration: Long) {
    if (closed || !isCurrent(generation)) return
    applyFreshDetail(fresh)
}

internal fun PartyLobbyViewModel.onAccessLost(fresh: PartyDetail?) {
    if (closed) return
    val viewer = currentViewerId()
    val detail = fresh ?: mutableState.value.detail
    mutableState.update {
        it.copy(
            detail = detail,
            viewerId = viewer,
            membershipLost = true
        )
    }
    stopRoomStream()
    ensurePoll()
}

internal fun PartyLobbyViewModel.finishRoomEnded(reason: PartyEndReason? = null) {
    if (closed) return
    stopStreamAndPoll()
    mutableState.update {
        it.copy(
            ended = true,
            endedReason = reason ?: PartyEndReason.ItemCompleted,
            isBusy = false,
            isLoading = false,
            showJoinLiveConfirm = false
        )
    }
}

internal suspend fun PartyLobbyViewModel.refreshFromHint() {
    if (closed || !foreground) return
    val state = mutableState.value
    if (state.detail == null || state.ended || state.isBusy || state.isLoading) return
    if (roomStream != null) return
    refreshDetail()
}
