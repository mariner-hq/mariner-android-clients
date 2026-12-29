package blue.mariner.mariner.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.discovery.DetailRequests.Action
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.party.PartyDiscovery
import blue.mariner.mariner.party.PartyGateway
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.theme.shouldShowRatingText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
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
    private val requests = DetailRequests(viewModelScope, sessionGateway, ItemDetailUiState()) {
        it.state is ItemDetailState.Error
    }
    val uiState: StateFlow<ItemDetailUiState> = requests.uiState

    init {
        viewModelScope.launch {
            partyDiscovery.state.collect { discovery ->
                val itemId = requests.currentId ?: return@collect
                val existing = discovery.partyForItem(itemId)?.id
                requests.state.update { state ->
                    state.copy(party = state.party.copy(existingPartyId = existing))
                }
            }
        }
    }

    fun load(itemId: String) = loadDetail(itemId, force = false)

    fun retry() {
        loadDetail(requests.currentId ?: return, force = true)
    }

    private fun loadDetail(itemId: String, force: Boolean) {
        requests.load(
            itemId,
            force,
            fetch = discoveryGateway::item,
            failure = {
                ItemDetailUiState(ItemDetailState.Error(errorMessages.discoveryMessage(it)))
            }
        ) { detail ->
            val mapped = contentMapper.itemDetail(
                detail,
                showRatingText = shouldShowRatingText(sessionGateway.session.value?.profileKind)
            )
            val existing = partyDiscovery.state.value.partyForItem(itemId)?.id
            requests.state.value = ItemDetailUiState(
                state = ItemDetailState.Loaded(mapped),
                party = ItemDetailPartyUi(existingPartyId = existing)
            )
            if (isActive && requests.currentId == itemId) refreshParties()
        }
    }

    private suspend fun refreshParties() {
        try {
            if (partyDiscovery.state.value.hasLoaded) {
                partyDiscovery.refreshIfLoaded()
            } else {
                partyDiscovery.refresh()
            }
        } catch (_: MarinerError) {
            // Party discovery owns its errors and never blocks the item detail.
        }
    }

    fun openExistingParty() {
        val existing = uiState.value.party.existingPartyId ?: return
        requests.state.update { it.copy(party = it.party.copy(openPartyId = existing)) }
    }

    fun consumeOpenParty() {
        requests.state.update { it.copy(party = it.party.copy(openPartyId = null)) }
    }

    fun startParty() {
        val state = uiState.value
        val loaded = state.state as? ItemDetailState.Loaded ?: return
        if (!loaded.detail.canStartParty) return
        if (state.party.isBusy || state.party.existingPartyId != null) return
        val itemId = requests.currentId ?: return
        requests.request(
            Action.Party,
            start = { it.copy(party = it.party.copy(isBusy = true, errorMessage = null)) },
            fetch = partyGateway::createParty,
            failure = { error ->
                requests.state.update {
                    it.copy(
                        party = it.party.copy(
                            isBusy = false,
                            errorMessage = errorMessages.partyMessage(error)
                        )
                    )
                }
            }
        ) { created ->
            partyDiscovery.apply(created)
            if (isActive && requests.currentId == itemId) {
                requests.state.update {
                    it.copy(
                        party = ItemDetailPartyUi(
                            existingPartyId = created.id,
                            openPartyId = created.id
                        )
                    )
                }
            }
        }
    }

    /** Adds or removes the favorite; UI state changes only on confirmed success. */
    fun toggleFavorite() {
        val loaded = uiState.value.state as? ItemDetailState.Loaded ?: return
        if (loaded.detail.id.isBlank() || uiState.value.favorite.isBusy) return
        val wasFavorited = loaded.detail.favorited
        requests.request(
            Action.Favorite,
            start = { it.copy(favorite = ItemFavoriteUi(isBusy = true)) },
            fetch = { itemId ->
                if (wasFavorited) {
                    discoveryBreadthGateway.removeFavorite(itemId)
                } else {
                    discoveryBreadthGateway.addFavorite(itemId)
                }
            },
            failure = { error ->
                val message = errorMessages.favoriteMessage(error)
                requests.state.update { it.copy(favorite = ItemFavoriteUi(errorMessage = message)) }
            }
        ) {
            requests.state.update {
                it.copy(
                    state = ItemDetailState.Loaded(loaded.detail.copy(favorited = !wasFavorited)),
                    favorite = ItemFavoriteUi()
                )
            }
        }
    }
}
