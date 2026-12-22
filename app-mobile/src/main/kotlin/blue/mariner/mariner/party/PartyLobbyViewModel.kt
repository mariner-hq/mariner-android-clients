package blue.mariner.mariner.party

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.playback.party.PartyActionBlockReason
import blue.mariner.mariner.core.playback.party.PartyDetail
import blue.mariner.mariner.core.playback.party.PartyPresence
import blue.mariner.mariner.core.playback.party.PartyRoomState
import blue.mariner.mariner.core.playback.party.PartySessionRules
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Owns lobby detail, presence/ready state, the room stream and 2-second fallback poll. */
@HiltViewModel
class PartyLobbyViewModel @Inject constructor(
    internal val sessionGateway: SessionGateway,
    internal val partyGateway: PartyGateway,
    internal val partyDiscovery: PartyDiscovery,
    internal val errorMessages: MarinerErrorMessages,
    internal val sleeper: PartySleeper,
    internal val timing: PartyTiming,
    internal val invalidations: ViewerInvalidationBus,
    @ApplicationContext internal val context: Context
) : ViewModel() {
    internal val mutableState = MutableStateFlow(PartyLobbyUiState())
    val uiState: StateFlow<PartyLobbyUiState> = mutableState.asStateFlow()

    internal var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    internal var partyId: String = ""
    internal var generation: Long = 0L
    internal var closed = false
    internal var foreground = false
    internal var unauthorizedRouted = false
    internal var loadJob: Job? = null
    internal var pollJob: Job? = null
    internal var actionJob: Job? = null
    internal var roomState = PartyRoomState()
    internal var roomStream: PartyRoomStream? = null

    init {
        viewModelScope.launch {
            sessionGateway.session.collect { session ->
                val account = session?.let(AccountIdentity::from)
                if (account != observedAccount) {
                    observedAccount = account
                    resetForSessionChange()
                }
            }
        }
        invalidations.observe(
            target = ViewerInvalidationTarget.Parties,
            scope = viewModelScope,
            enabled = { !closed && foreground }
        ) {
            refreshFromHint()
        }
    }

    fun load(newPartyId: String) {
        if (newPartyId.isBlank() || closed) return
        stopStreamAndPoll()
        partyId = newPartyId
        val operation = ++generation
        actionJob?.cancel()
        loadJob?.cancel()
        roomState = PartyRoomState()
        unauthorizedRouted = false
        mutableState.value = PartyLobbyUiState(
            partyId = newPartyId,
            viewerId = currentViewerId(),
            isLoading = true
        )
        loadJob = viewModelScope.launch { fetchInitial(operation) }
    }

    fun retry() {
        if (partyId.isBlank() || closed) return
        load(partyId)
    }

    fun onForeground() {
        if (closed) return
        foreground = true
        val state = mutableState.value
        if (state.detail != null && !state.ended) {
            viewModelScope.launch { refreshDetail() }
            syncPollingAndStream()
        }
    }

    fun onBackground() {
        foreground = false
        stopStreamAndPoll()
        mutableState.update { it.copy(isStreaming = false) }
    }

    fun requestJoin() {
        val state = mutableState.value
        if (state.isBusy || state.isMember || state.ended) return
        val detail = state.detail ?: return
        val eligibility = PartySessionRules.canJoin(detail, state.viewerId)
        if (!eligibility.allowed) {
            if (eligibility.reason != PartyActionBlockReason.AlreadyMember) {
                mutableState.update {
                    it.copy(actionError = joinBlockMessage(eligibility.reason))
                }
            }
            return
        }
        if (PartySessionRules.joinRequiresLiveConfirmation(detail)) {
            mutableState.update { it.copy(showJoinLiveConfirm = true, actionError = null) }
        } else {
            val baselineRevision = roomState.revision
            viewModelScope.launch { joinRoom(showDialogFailure = false, baselineRevision) }
        }
    }

    fun confirmJoinLive() {
        if (mutableState.value.isBusy) return
        val baselineRevision = roomState.revision
        viewModelScope.launch { joinRoom(showDialogFailure = true, baselineRevision) }
    }

    fun dismissJoinLiveConfirm() {
        if (mutableState.value.isBusy) return
        mutableState.update { it.copy(showJoinLiveConfirm = false, actionError = null) }
    }

    fun toggleReady() {
        val state = mutableState.value
        val detail = state.detail ?: return
        val seat = detail.seatFor(state.viewerId) ?: return
        if (state.isBusy || detail.isLive) return
        mutate { partyGateway.setPartyReady(detail.id, !seat.ready) }
    }

    fun start() {
        val state = mutableState.value
        val detail = state.detail ?: return
        if (state.isBusy || detail.isLive) return
        if (!PartySessionRules.canStart(detail, state.viewerId).allowed) return
        if (!PartyPresence.readyGate(detail.seats, state.viewerId).everyoneReady) return
        mutate(openLiveOnSuccess = true) { partyGateway.startParty(detail.id) }
    }

    fun leave() {
        val state = mutableState.value
        if (state.isBusy || partyId.isBlank()) return
        val operation = generation
        mutableState.update { it.copy(isBusy = true, actionError = null) }
        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            try {
                partyGateway.leaveParty(partyId)
                if (!isCurrent(operation)) return@launch
                stopStreamAndPoll()
                mutableState.update {
                    it.copy(
                        isBusy = false,
                        detail = null,
                        isLoading = false,
                        exitRequested = true,
                        actionError = null,
                        showJoinLiveConfirm = false
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent(operation)) return@launch
                if (error is MarinerError.Unauthorized) {
                    routeUnauthorized(operation)
                } else {
                    mutableState.update {
                        it.copy(
                            isBusy = false,
                            actionError = errorMessages.partyMessage(error)
                        )
                    }
                }
            }
        }
    }

    fun consumeOpenLiveRequested() {
        mutableState.update { it.copy(openLiveRequested = false) }
    }

    fun consumeExitRequested() {
        mutableState.update { it.copy(exitRequested = false) }
    }

    fun clearActionError() {
        mutableState.update { it.copy(actionError = null) }
    }

    private fun mutate(openLiveOnSuccess: Boolean = false, block: suspend () -> PartyDetail) {
        if (mutableState.value.isBusy) return
        val operation = generation
        val baselineRevision = roomState.revision
        mutableState.update { it.copy(isBusy = true, actionError = null) }
        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            try {
                val fresh = block()
                if (!isCurrent(operation)) return@launch
                applyFreshDetail(fresh, expectedRevision = baselineRevision)
                if (openLiveOnSuccess && fresh.isLive) {
                    stopStreamAndPoll()
                    mutableState.update {
                        it.copy(
                            isBusy = false,
                            openLiveRequested = true,
                            membershipLost = false
                        )
                    }
                } else {
                    mutableState.update { it.copy(isBusy = false) }
                    syncPollingAndStream()
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent(operation)) return@launch
                if (error is MarinerError.Unauthorized) {
                    routeUnauthorized(operation)
                } else {
                    mutableState.update {
                        it.copy(
                            isBusy = false,
                            actionError = errorMessages.partyMessage(error)
                        )
                    }
                }
            }
        }
    }

    private suspend fun joinRoom(showDialogFailure: Boolean, baselineRevision: Long) {
        val state = mutableState.value
        if (state.isBusy) return
        if (state.ended) {
            if (showDialogFailure) {
                mutableState.update {
                    it.copy(
                        isBusy = false,
                        showJoinLiveConfirm = false
                    )
                }
            }
            return
        }
        val detail = state.detail
        if (detail == null) {
            if (showDialogFailure) {
                mutableState.update {
                    it.copy(
                        isBusy = false,
                        actionError = context.getString(R.string.party_actionFailed)
                    )
                }
            }
            return
        }
        val eligibility = PartySessionRules.canJoin(detail, state.viewerId)
        if (!eligibility.allowed) {
            val message = joinBlockMessage(eligibility.reason)
            mutableState.update {
                it.copy(
                    actionError = message,
                    isBusy = false,
                    showJoinLiveConfirm = if (eligibility.reason ==
                        PartyActionBlockReason.AlreadyMember
                    ) {
                        false
                    } else {
                        it.showJoinLiveConfirm
                    }
                )
            }
            return
        }
        val operation = generation
        mutableState.update { it.copy(isBusy = true, actionError = null) }
        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            try {
                val joined = partyGateway.joinParty(partyId)
                if (!isCurrent(operation)) return@launch
                applyFreshDetail(joined, expectedRevision = baselineRevision)
                membershipReset(joined)
                if (joined.isLive) {
                    stopStreamAndPoll()
                    mutableState.update {
                        it.copy(
                            isBusy = false,
                            showJoinLiveConfirm = false,
                            openLiveRequested = true,
                            membershipLost = false
                        )
                    }
                } else {
                    mutableState.update {
                        it.copy(isBusy = false, showJoinLiveConfirm = false, membershipLost = false)
                    }
                    syncPollingAndStream()
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrent(operation)) return@launch
                if (error is MarinerError.Unauthorized) {
                    routeUnauthorized(operation)
                } else {
                    mutableState.update {
                        it.copy(
                            isBusy = false,
                            actionError = errorMessages.partyMessage(error)
                        )
                    }
                }
            }
        }
    }

    private fun membershipReset(detail: PartyDetail) {
        val viewer = currentViewerId()
        if (detail.seatFor(viewer) != null) {
            mutableState.update { it.copy(membershipLost = false) }
        }
    }

    private fun joinBlockMessage(reason: PartyActionBlockReason?): String = when (reason) {
        PartyActionBlockReason.PartyFull -> context.getString(R.string.party_full)
        PartyActionBlockReason.AlreadyMember -> context.getString(R.string.party_alreadyMember)
        PartyActionBlockReason.NotAMember, PartyActionBlockReason.MissingViewer ->
            context.getString(R.string.party_notAMember)
        else -> context.getString(R.string.party_actionFailed)
    }

    private fun resetForSessionChange() {
        generation += 1
        closed = false
        stopStreamAndPoll()
        loadJob?.cancel()
        loadJob = null
        actionJob?.cancel()
        actionJob = null
        partyId = ""
        unauthorizedRouted = false
        roomState = PartyRoomState()
        mutableState.value = PartyLobbyUiState(isLoading = false)
    }

    internal suspend fun routeUnauthorized(operation: Long) {
        if (unauthorizedRouted || operation != generation) return
        unauthorizedRouted = true
        stopStreamAndPoll()
        mutableState.update {
            it.copy(
                isBusy = false,
                isLoading = false,
                actionError = errorMessages.partyMessage(MarinerError.Unauthorized()),
                showJoinLiveConfirm = false
            )
        }
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }

    internal fun currentViewerId(): String = sessionGateway.session.value?.userId.orEmpty()

    internal fun isCurrent(operation: Long): Boolean {
        if (operation != generation || closed) return false
        val account = observedAccount ?: return false
        val active = sessionGateway.session.value?.let(AccountIdentity::from) ?: return false
        return active == account
    }

    override fun onCleared() {
        closed = true
        stopStreamAndPoll()
        loadJob?.cancel()
        actionJob?.cancel()
    }
}
