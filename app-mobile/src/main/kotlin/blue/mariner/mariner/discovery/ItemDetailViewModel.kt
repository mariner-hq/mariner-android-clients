package blue.mariner.mariner.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.party.PartyDiscovery
import blue.mariner.mariner.party.PartyGateway
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.theme.shouldShowRatingText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Loads item detail with request fencing and session-aware reset. */
@HiltViewModel
class ItemDetailViewModel @Inject constructor(
    private val discoveryGateway: DiscoveryGateway,
    private val sessionGateway: SessionGateway,
    private val contentMapper: DiscoveryContentMapper,
    private val errorMessages: MarinerErrorMessages,
    private val partyGateway: PartyGateway,
    private val partyDiscovery: PartyDiscovery,
    private val discoveryBreadthGateway: DiscoveryBreadthGateway =
        DiscoveryBreadthGateway.Unavailable
) : ViewModel() {
    private val mutableState = MutableStateFlow(ItemDetailUiState())
    val uiState: StateFlow<ItemDetailUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var generation: Long = 0L
    private var currentId: String? = null
    private var loadJob: Job? = null
    private var partyJob: Job? = null
    private var favoriteJob: Job? = null
    private var unauthorizedHandled = false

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
        viewModelScope.launch {
            partyDiscovery.state.collect { discovery ->
                val itemId = currentId ?: return@collect
                val existing = discovery.partyForItem(itemId)?.id
                mutableState.update { state ->
                    state.copy(party = state.party.copy(existingPartyId = existing))
                }
            }
        }
    }

    fun load(itemId: String) {
        if (itemId == currentId && mutableState.value.state !is ItemDetailState.Error) return
        currentId = itemId
        loadDetail(itemId)
    }

    fun retry() {
        val itemId = currentId ?: return
        loadDetail(itemId)
    }

    fun openExistingParty() {
        val existing = mutableState.value.party.existingPartyId ?: return
        mutableState.update { it.copy(party = it.party.copy(openPartyId = existing)) }
    }

    fun startParty() {
        val loaded = mutableState.value.state as? ItemDetailState.Loaded ?: return
        if (!loaded.detail.canStartParty) return
        val state = mutableState.value
        if (state.party.isBusy || state.party.existingPartyId != null) return
        val itemId = currentId ?: return
        val operation = ++generation
        mutableState.update {
            it.copy(party = it.party.copy(isBusy = true, errorMessage = null))
        }
        partyJob?.cancel()
        partyJob = viewModelScope.launch {
            try {
                val created = partyGateway.createParty(itemId)
                if (operation != generation || currentId != itemId) return@launch
                partyDiscovery.apply(created)
                mutableState.update {
                    it.copy(
                        party = it.party.copy(
                            isBusy = false,
                            existingPartyId = created.id,
                            errorMessage = null,
                            openPartyId = created.id
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation || currentId != itemId) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    mutableState.update {
                        it.copy(party = it.party.copy(isBusy = false))
                    }
                } else {
                    mutableState.update {
                        it.copy(
                            party = it.party.copy(
                                isBusy = false,
                                errorMessage = errorMessages.partyMessage(error)
                            )
                        )
                    }
                }
            }
        }
    }

    fun consumeOpenParty() {
        mutableState.update { it.copy(party = it.party.copy(openPartyId = null)) }
    }

    /** Adds or removes the favorite; UI state changes only on confirmed success. */
    fun toggleFavorite() {
        val loaded = mutableState.value.state as? ItemDetailState.Loaded ?: return
        val itemId = currentId ?: return
        if (loaded.detail.id.isBlank() || mutableState.value.favorite.isBusy) return
        val operation = generation
        val account = sessionGateway.session.value?.let(AccountIdentity::from)
        val wasFavorited = loaded.detail.favorited
        mutableState.update {
            it.copy(favorite = ItemFavoriteUi(isBusy = true, errorMessage = null))
        }
        favoriteJob?.cancel()
        favoriteJob = viewModelScope.launch {
            try {
                if (wasFavorited) {
                    discoveryBreadthGateway.removeFavorite(itemId)
                } else {
                    discoveryBreadthGateway.addFavorite(itemId)
                }
                if (!isCurrentFavorite(operation, itemId, account)) return@launch
                mutableState.update { state ->
                    val current = state.state as? ItemDetailState.Loaded ?: return@update state
                    state.copy(
                        state = ItemDetailState.Loaded(
                            current.detail.copy(favorited = !wasFavorited)
                        ),
                        favorite = ItemFavoriteUi(isBusy = false, errorMessage = null)
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrentFavorite(operation, itemId, account)) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.update {
                        it.copy(favorite = ItemFavoriteUi(isBusy = false, errorMessage = null))
                    }
                } else {
                    mutableState.update {
                        it.copy(
                            favorite = ItemFavoriteUi(
                                isBusy = false,
                                errorMessage = errorMessages.favoriteMessage(error)
                            )
                        )
                    }
                }
            }
        }
    }

    private fun isCurrentFavorite(
        operation: Long,
        itemId: String,
        account: AccountIdentity?
    ): Boolean = operation == generation &&
        currentId == itemId &&
        sessionGateway.session.value?.let(AccountIdentity::from) == account

    private fun loadDetail(itemId: String) {
        val operation = ++generation
        loadJob?.cancel()
        partyJob?.cancel()
        favoriteJob?.cancel()
        mutableState.value = ItemDetailUiState(
            state = ItemDetailState.Loading,
            party = ItemDetailPartyUi(existingPartyId = null)
        )
        loadJob = viewModelScope.launch {
            try {
                val detail = discoveryGateway.item(itemId)
                if (operation != generation) return@launch
                val mapped = contentMapper.itemDetail(
                    detail,
                    showRatingText = shouldShowRatingText(
                        sessionGateway.session.value?.profileKind
                    )
                )
                mutableState.value = ItemDetailUiState(
                    state = ItemDetailState.Loaded(mapped),
                    party = ItemDetailPartyUi(
                        existingPartyId = partyDiscovery.state.value.partyForItem(itemId)?.id
                    )
                )
                resolveParty(itemId, operation)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != generation) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorized()
                    mutableState.value = ItemDetailUiState(ItemDetailState.Loading)
                } else {
                    mutableState.value = ItemDetailUiState(
                        ItemDetailState.Error(errorMessages.discoveryMessage(error))
                    )
                }
            }
        }
    }

    private suspend fun resolveParty(itemId: String, operation: Long) {
        try {
            val discovery = partyDiscovery.state.value
            if (discovery.hasLoaded) {
                partyDiscovery.refreshIfLoaded()
            } else {
                partyDiscovery.refresh()
            }
            if (operation != generation || currentId != itemId) return
            val existing = partyDiscovery.state.value.partyForItem(itemId)?.id
            mutableState.update { state ->
                state.copy(party = state.party.copy(existingPartyId = existing))
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: MarinerError) {
            // Party resolution never blocks item detail load or error states.
        }
    }

    private fun resetForSessionChange() {
        generation += 1
        loadJob?.cancel()
        loadJob = null
        partyJob?.cancel()
        partyJob = null
        favoriteJob?.cancel()
        favoriteJob = null
        currentId = null
        unauthorizedHandled = false
        mutableState.value = ItemDetailUiState()
    }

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
}
