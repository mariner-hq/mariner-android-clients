package blue.mariner.mariner.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.discovery.DiscoveryBreadthRequests
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import blue.mariner.mariner.party.PartyDiscovery
import blue.mariner.mariner.party.PartyGateway
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.realtime.ViewerTrailingRefresh
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Provider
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
    invalidations: ViewerInvalidationBus,
    private val downloads: Provider<OfflineDownloadsGateway>
) : ViewModel() {
    private val mutableState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = mutableState.asStateFlow()

    private val revisions = invalidations.revision(ViewerInvalidationTarget.Home)
    private var consumedRevision = revisions.value
    private var foreground = true
    private var visible = false
    private val homeScreenKey = "home"
    private var partyJob: Job? = null
    private var initialLoad: Job? = null
    private var offlineJob: Job? = null
    private var refreshQueue = ViewerTrailingRefresh(viewModelScope)
    private val requests = DiscoveryBreadthRequests(viewModelScope, sessionGateway, ::resetSession)

    init {
        loadSession()
        viewModelScope.launch {
            sessionGateway.session.collect { session ->
                // A profile edit only changes the masthead, never the shared feed.
                if (session != null) {
                    mutableState.update { it.copy(displayName = session.effectiveDisplayName) }
                }
            }
        }
        viewModelScope.launch {
            partyDiscovery.state.collect {
                if (sessionGateway.session.value != null) applyPartyState()
            }
        }
        viewModelScope.launch { revisions.collect { drainPendingInvalidation() } }
    }

    private fun resetSession() {
        offlineJob = null
        refreshQueue.cancel()
        refreshQueue = ViewerTrailingRefresh(viewModelScope)
        consumedRevision = revisions.value
        partyJob = null
        loadSession()
    }

    private fun loadSession() {
        val session = sessionGateway.session.value
        mutableState.value = HomeUiState(displayName = session?.effectiveDisplayName.orEmpty())
        if (session == null) return
        // Home and Library share this eager load. A manual refresh may supersede it.
        initialLoad = requests.launch { performHomeLoad() }
    }

    fun onVisible() {
        visible = true
        partyDiscovery.onVisible(homeScreenKey)
        drainPendingInvalidation()
        observeOfflineResumes()
    }

    fun onHidden() {
        visible = false
        stopOfflineResumes()
        partyDiscovery.onHidden(homeScreenKey)
    }

    fun onForeground() {
        foreground = true
        partyDiscovery.onForeground()
        drainPendingInvalidation()
        observeOfflineResumes()
    }

    fun onBackground() {
        foreground = false
        stopOfflineResumes()
        partyDiscovery.onBackground()
    }

    fun refresh() {
        if (sessionGateway.session.value == null) return
        initialLoad?.cancel()
        initialLoad = null
        refreshQueue.request { performHomeLoad() }
    }

    fun retry() = refresh()

    private fun drainPendingInvalidation() {
        if (!foreground || !visible || mutableState.value.state is HomeState.Loading) return
        val revision = revisions.value
        if (revision == consumedRevision) return
        consumedRevision = revision
        refresh()
    }

    fun startParty() {
        val state = mutableState.value
        val invite = state.partyInvite ?: return
        if (state.partyInviteBusy) return
        mutableState.update {
            it.copy(partyInviteBusy = true, partyInviteError = null)
        }
        partyJob?.cancel()
        partyJob = requests.launch { isCurrent ->
            try {
                val created = partyGateway.createParty(invite.itemId)
                if (!isCurrent()) return@launch
                mutableState.update {
                    it.copy(
                        partyInviteBusy = false,
                        partyInviteError = null,
                        openPartyId = created.id
                    )
                }
                partyDiscovery.apply(created)
            } catch (error: MarinerError) {
                if (!isCurrent()) return@launch
                mutableState.update { it.copy(partyInviteBusy = false) }
                if (error is MarinerError.Unauthorized) {
                    requests.unauthorized()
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

    private fun applyPartyState(newContent: HomeContent? = null) {
        val discovery = partyDiscovery.state.value
        val current = mutableState.value
        val content = newContent ?: (current.state as? HomeState.Loaded)?.content
        val invite = content?.let { HomeTogetherSelection.invite(it, discovery) }
        val changed = current.partyInvite?.itemId != invite?.itemId
        if (changed) partyJob?.cancel()
        mutableState.update {
            it.copy(
                state = newContent?.let { feed -> HomeState.Loaded(feed) } ?: it.state,
                partySpotlight = discovery.activeRoom,
                partyInvite = invite,
                partyInviteError = it.partyInviteError.takeUnless { changed || newContent != null },
                partyInviteBusy = !changed && invite != null && it.partyInviteBusy
            )
        }
    }

    private suspend fun performHomeLoad() {
        requests.ensureCurrent()
        stopOfflineResumes()
        val retained = mutableState.value.state as? HomeState.Loaded
        val loading = retained?.copy(isRefreshing = true, refreshError = null) ?: HomeState.Loading
        mutableState.update { it.copy(state = loading) }
        try {
            val response = sessionGateway.authenticatedClient()?.home()
            requests.ensureCurrent()
            if (response == null) {
                finishWithError(retained, context.getString(R.string.errors_requestFailed))
            } else {
                applyPartyState(contentMapper.map(response))
            }
        } catch (error: MarinerError) {
            requests.ensureCurrent()
            if (error is MarinerError.Unauthorized) {
                requests.unauthorized()
                return
            }
            // Network also wraps TLS and unexpected client failures. Only offer local
            // progress for connection failures, never for a rejected server response.
            val disconnected = when ((error as? MarinerError.Network)?.cause) {
                is UnknownHostException, is SocketException, is SocketTimeoutException -> true
                else -> false
            }
            finishWithError(retained, errorMessages.homeMessage(error), disconnected)
        }
        drainPendingInvalidation()
    }

    private fun finishWithError(
        retained: HomeState.Loaded?,
        message: String,
        connectivityFailure: Boolean = false
    ) {
        val failed = retained?.copy(
            isRefreshing = false,
            refreshError = context.getString(R.string.home_refreshFailed)
        ) ?: HomeState.Error(message, connectivityFailure)
        mutableState.update { it.copy(state = failed) }
        observeOfflineResumes()
    }

    private fun observeOfflineResumes() {
        if (!visible || !foreground || offlineJob?.isActive == true) return
        val error = mutableState.value.state as? HomeState.Error ?: return
        if (!error.connectivityFailure) return
        val session = sessionGateway.session.value ?: return
        offlineJob = requests.launch { isCurrent ->
            downloads.get().homeOfflineResumes(session).collect { cards ->
                if (!isCurrent()) return@collect
                mutableState.update { it.copy(state = error.copy(offlineResumes = cards)) }
            }
        }
    }

    private fun stopOfflineResumes() {
        offlineJob?.cancel()
        offlineJob = null
        val error = mutableState.value.state as? HomeState.Error ?: return
        if (error.offlineResumes.isNotEmpty()) {
            mutableState.update { it.copy(state = error.copy(offlineResumes = emptyList())) }
        }
    }
}
