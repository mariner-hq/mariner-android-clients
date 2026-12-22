package blue.mariner.mariner.tv.navigation

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.ViewModelStoreOwner as createDestinationOwner
import blue.mariner.mariner.core.design.DestinationSavedStateOwner
import blue.mariner.mariner.core.design.DestinationScopeStore
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.TvAccountIdentity
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Owns the TV back stack, persists it and resets it on session/account changes. */
@HiltViewModel
class TvNavigationViewModel @Inject constructor(
    private val sessionGateway: SessionGateway,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val mutableState = MutableStateFlow(TvNavigationState(restoreBackStack()))
    val uiState: StateFlow<TvNavigationState> = mutableState.asStateFlow()

    private var observedAccount: TvAccountIdentity? =
        sessionGateway.session.value?.let(TvAccountIdentity::from)
    private val destinationScopes = DestinationScopeStore<DestinationScope>(
        restoredState = consumeRestoredDestinationStates(),
        createScope = ::DestinationScope,
        saveScope = DestinationScope::saveState,
        clearScope = DestinationScope::clear
    )

    init {
        savedStateHandle.setSavedStateProvider(DESTINATION_STATES_KEY) {
            destinationScopes.saveState()
        }
        viewModelScope.launch {
            sessionGateway.session.collect { session ->
                val account = session?.let(TvAccountIdentity::from)
                if (account != observedAccount) {
                    observedAccount = account
                    reset()
                }
            }
        }
    }

    fun navigate(destination: TvDestination) {
        val current = mutableState.value
        if (current.current == destination) return
        update(current.copy(backStack = current.backStack + destination))
    }

    fun back(): Boolean {
        val current = mutableState.value
        if (!current.canGoBack) return false
        update(current.copy(backStack = current.backStack.dropLast(1)))
        return true
    }

    fun reset() {
        clearDestinationStores()
        val current = mutableState.value
        update(
            TvNavigationState(
                backStack = listOf(TvDestination.Home),
                sessionEpoch = current.sessionEpoch + 1
            )
        )
    }

    fun ownerFor(destinationKey: String): ViewModelStoreOwner =
        destinationScopes.getOrCreate(destinationKey).owner

    fun retainDestinations(activeKeys: Set<String>) {
        destinationScopes.retain(activeKeys)
    }

    override fun onCleared() {
        clearDestinationStores()
    }

    private fun clearDestinationStores() {
        destinationScopes.clearAll()
    }

    private fun consumeRestoredDestinationStates(): Bundle? =
        savedStateHandle.get<Bundle>(DESTINATION_STATES_KEY)?.also {
            savedStateHandle.remove<Bundle>(DESTINATION_STATES_KEY)
        }

    private fun update(next: TvNavigationState) {
        mutableState.value = next
        savedStateHandle[BACK_STACK_KEY] = ArrayList(next.backStack.map(::encode))
    }

    private fun restoreBackStack(): List<TvDestination> {
        val encoded = savedStateHandle.get<ArrayList<String>>(BACK_STACK_KEY)
        val restored = encoded?.mapNotNull(::decode).orEmpty()
        if (restored.isEmpty() || restored.first() != TvDestination.Home) {
            return listOf(TvDestination.Home)
        }
        return restored
    }

    private fun encode(destination: TvDestination): String = when (destination) {
        TvDestination.Home -> "home"
        TvDestination.Browse -> "browse"
        TvDestination.Search -> "search"
        TvDestination.Account -> "account"
        is TvDestination.ItemDetail -> "item$FIELD_SEPARATOR${encodeField(destination.itemId)}"
        is TvDestination.ShowDetail -> "show$FIELD_SEPARATOR${encodeField(destination.showId)}"
        is TvDestination.SeasonDetail ->
            "season$FIELD_SEPARATOR${encodeField(destination.seasonId)}"
        is TvDestination.Playback -> listOf(
            "playback",
            encodeField(destination.itemId),
            encodeField(destination.title)
        ).joinToString(FIELD_SEPARATOR)
    }

    private fun decode(value: String): TvDestination? {
        val parts = value.split(FIELD_SEPARATOR)
        return when (parts.firstOrNull()) {
            "home" -> TvDestination.Home
            "browse" -> TvDestination.Browse
            "search" -> TvDestination.Search
            "account" -> TvDestination.Account
            "item" -> parts.getOrNull(1)?.let { TvDestination.ItemDetail(decodeField(it)) }
            "show" -> parts.getOrNull(1)?.let { TvDestination.ShowDetail(decodeField(it)) }
            "season" -> parts.getOrNull(1)?.let { TvDestination.SeasonDetail(decodeField(it)) }
            "playback" -> if (parts.size == 3) {
                TvDestination.Playback(
                    itemId = decodeField(parts[1]),
                    title = decodeField(parts[2])
                )
            } else {
                null
            }
            else -> null
        }
    }

    private fun encodeField(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun decodeField(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (_: IllegalArgumentException) {
        value
    }

    private class DestinationScope(restoredState: Bundle?) {
        private val savedStateOwner = DestinationSavedStateOwner(restoredState)
        private val viewModelStore = ViewModelStore()
        val owner: ViewModelStoreOwner = createDestinationOwner(viewModelStore, savedStateOwner)

        init {
            savedStateOwner.onOwnerAttached()
        }

        fun saveState(): Bundle = savedStateOwner.saveState()

        fun clear() {
            viewModelStore.clear()
            savedStateOwner.clear()
        }
    }

    private companion object {
        const val BACK_STACK_KEY = "tv_back_stack"
        const val DESTINATION_STATES_KEY = "tv_destination_states"
        const val FIELD_SEPARATOR = "|"
    }
}
