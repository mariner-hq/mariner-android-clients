package blue.mariner.mariner.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.playback.party.PartySummary
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.party.PartyDiscovery
import blue.mariner.mariner.party.PartyGateway
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.realtime.ViewerTrailingRefresh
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

/** Loads the home feed once per signed-in account and fences stale responses. */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val sessionGateway: SessionGateway,
    @ApplicationContext private val context: Context,
    private val contentMapper: HomeContentMapper,
    private val errorMessages: MarinerErrorMessages,
    private val partyDiscovery: PartyDiscovery,
    private val partyGateway: PartyGateway,
    private val invalidations: ViewerInvalidationBus
) : ViewModel() {
    private val mutableState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = mutableState.asStateFlow()

    private var requestGeneration: Long = 0L
    private var partyStartGeneration: Long = 0L
    private var partyJob: Job? = null
    private var loadedAccount: AccountKey? = null
    private var foreground = true
    private var visible = false
    private var pendingInvalidation = false
    private var unauthorizedHandled = false
    private var lastSeenRevision = invalidations.revision(ViewerInvalidationTarget.Home).value
    private val homeScreenKey = "home"
    private val refreshQueue = ViewerTrailingRefresh(viewModelScope)

    init {
        viewModelScope.launch {
            sessionGateway.session.collect { session -> onSessionChanged(session) }
        }
        viewModelScope.launch {
            partyDiscovery.state.collect { discovery ->
                val content = (mutableState.value.state as? HomeState.Loaded)?.content
                applyPartyState(
                    spotlight = discovery.activeRoom,
                    invite = content?.let { HomeTogetherSelection.invite(it, discovery) },
                    clearError = false
                )
            }
        }
        viewModelScope.launch {
            invalidations.revision(ViewerInvalidationTarget.Home).collect { revision ->
                if (revision == lastSeenRevision) return@collect
                lastSeenRevision = revision
                onHomeInvalidated()
            }
        }
    }

    fun onVisible() {
        visible = true
        partyDiscovery.onVisible(homeScreenKey)
        drainPendingInvalidation()
    }

    fun onHidden() {
        visible = false
        partyDiscovery.onHidden(homeScreenKey)
    }

    fun onForeground() {
        foreground = true
        partyDiscovery.onForeground()
        drainPendingInvalidation()
    }

    fun onBackground() {
        foreground = false
        partyDiscovery.onBackground()
    }

    fun refresh() {
        refreshQueue.request { performHomeLoad() }
    }

    fun retry() {
        refreshQueue.request { performHomeLoad() }
    }

    fun startParty() {
        val state = mutableState.value
        val invite = state.partyInvite ?: return
        if (state.partyInviteBusy) return
        val account = currentAccount()
        val operation = ++partyStartGeneration
        mutableState.update {
            it.copy(partyInviteBusy = true, partyInviteError = null)
        }
        partyJob?.cancel()
        partyJob = viewModelScope.launch {
            try {
                val created = partyGateway.createParty(invite.itemId)
                if (operation != partyStartGeneration || currentAccount() != account) {
                    return@launch
                }
                mutableState.update {
                    it.copy(
                        partyInviteBusy = false,
                        partyInviteError = null,
                        openPartyId = created.id
                    )
                }
                partyDiscovery.apply(created)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != partyStartGeneration || currentAccount() != account) {
                    return@launch
                }
                mutableState.update { it.copy(partyInviteBusy = false) }
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                } else {
                    mutableState.update {
                        it.copy(partyInviteError = errorMessages.partyMessage(error))
                    }
                }
            }
        }
    }

    fun consumeOpenParty() {
        mutableState.update { it.copy(openPartyId = null) }
    }

    private fun currentAccount(): AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)

    private fun clearPartyFlow() {
        partyStartGeneration += 1
        partyJob?.cancel()
        partyJob = null
        unauthorizedHandled = false
    }

    private fun applyPartyState(
        spotlight: PartySummary?,
        invite: HomeTogetherInvite?,
        clearError: Boolean
    ) {
        val currentInvite = mutableState.value.partyInvite
        val inviteChanged = currentInvite?.itemId != invite?.itemId
        if (inviteChanged || invite == null) {
            partyStartGeneration += 1
        }
        mutableState.update { state ->
            val changed = state.partyInvite?.itemId != invite?.itemId
            state.copy(
                partySpotlight = spotlight,
                partyInvite = invite,
                partyInviteError = if (clearError || changed) null else state.partyInviteError,
                partyInviteBusy = if (invite == null || changed) false else state.partyInviteBusy
            )
        }
    }

    private fun onSessionChanged(session: Session?) {
        if (session == null) {
            requestGeneration += 1
            clearPartyFlow()
            loadedAccount = null
            pendingInvalidation = false
            mutableState.value = HomeUiState()
            return
        }
        val account = AccountKey(session.serverUrl, session.userId, session.username)
        if (account != loadedAccount) {
            loadedAccount = account
            requestGeneration += 1
            clearPartyFlow()
            pendingInvalidation = false
            lastSeenRevision = invalidations.revision(ViewerInvalidationTarget.Home).value
            mutableState.value = HomeUiState(
                displayName = session.effectiveDisplayName,
                state = HomeState.Loading,
                partySpotlight = partyDiscovery.state.value.activeRoom
            )
            viewModelScope.launch { performHomeLoad() }
            return
        }
        if (mutableState.value.displayName != session.effectiveDisplayName) {
            mutableState.update { it.copy(displayName = session.effectiveDisplayName) }
        }
    }

    private suspend fun performHomeLoad() {
        val operation = ++requestGeneration
        val previous = mutableState.value.state
        val loaded = previous as? HomeState.Loaded
        if (loaded != null) {
            mutableState.update {
                it.copy(state = loaded.copy(isRefreshing = true, refreshError = null))
            }
        } else {
            mutableState.update { it.copy(state = HomeState.Loading) }
        }

        val client = sessionGateway.authenticatedClient()
        if (client == null) {
            if (operation != requestGeneration) return
            val message = if (loaded != null) {
                context.getString(R.string.home_refreshFailed)
            } else {
                context.getString(R.string.errors_requestFailed)
            }
            finishWithError(loaded, message)
            return
        }

        try {
            val response = client.home()
            if (operation != requestGeneration) return
            val content = contentMapper.map(response)
            val discovery = partyDiscovery.state.value
            mutableState.update { it.copy(state = HomeState.Loaded(content)) }
            applyPartyState(
                spotlight = discovery.activeRoom,
                invite = HomeTogetherSelection.invite(content, discovery),
                clearError = true
            )
            drainPendingInvalidation()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (operation != requestGeneration) return
            if (error is MarinerError.Unauthorized) {
                handleUnauthorized()
            } else {
                val message = if (loaded != null) {
                    context.getString(R.string.home_refreshFailed)
                } else {
                    errorMessages.homeMessage(error)
                }
                finishWithError(loaded, message)
            }
        }
    }

    private fun finishWithError(loaded: HomeState.Loaded?, message: String) {
        if (loaded != null) {
            mutableState.update {
                it.copy(state = loaded.copy(isRefreshing = false, refreshError = message))
            }
        } else {
            mutableState.update { it.copy(state = HomeState.Error(message)) }
        }
        drainPendingInvalidation()
    }

    private fun onHomeInvalidated() {
        if (canRefreshFromInvalidation()) {
            pendingInvalidation = false
            refreshQueue.request { performHomeLoad() }
        } else {
            pendingInvalidation = true
        }
    }

    private fun drainPendingInvalidation() {
        if (!pendingInvalidation || !canRefreshFromInvalidation()) return
        pendingInvalidation = false
        refreshQueue.request { performHomeLoad() }
    }

    private fun canRefreshFromInvalidation(): Boolean = foreground &&
        visible &&
        loadedAccount != null &&
        mutableState.value.state !is HomeState.Loading

    private suspend fun handleUnauthorized() {
        try {
            sessionGateway.handleUnauthorized()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SessionStorageException) {
            // The session gateway has already exposed the expiry notice.
        }
    }

    private fun handleUnauthorizedOnce() {
        if (unauthorizedHandled) return
        unauthorizedHandled = true
        viewModelScope.launch { handleUnauthorized() }
    }

    private data class AccountKey(val serverUrl: String, val userId: String, val username: String)
}
