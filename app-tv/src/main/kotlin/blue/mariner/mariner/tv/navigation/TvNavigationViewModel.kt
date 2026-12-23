package blue.mariner.mariner.tv.navigation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.navigation.DestinationScopeStore
import blue.mariner.mariner.core.navigation.DestinationScopes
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

/** Owns the retained TV rail stacks and resets them on session/account changes. */
@HiltViewModel
class TvNavigationViewModel @Inject constructor(
    private val sessionGateway: SessionGateway,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val mutableState = MutableStateFlow(restoreState())
    val uiState: StateFlow<TvNavigationState> = mutableState.asStateFlow()

    private var observedAccount: TvAccountIdentity? =
        sessionGateway.session.value?.let(TvAccountIdentity::from)
    private val destinationScopes: DestinationScopes = DestinationScopeStore(
        savedStateHandle = savedStateHandle,
        savedStateKey = DESTINATION_STATES_KEY
    )

    init {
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

    /** Selects a rail destination, retaining its stack; reselecting pops it to root. */
    fun selectTab(tab: TvPrimaryDestination) {
        val current = mutableState.value
        if (tab != current.selected) {
            update(current.copy(selected = tab))
            return
        }
        val stack = current.stackFor(tab)
        val nextStack = if (stack.size > 1) stack.take(1) else stack
        update(
            current.copy(
                tabStacks = current.tabStacks + (tab to nextStack),
                reselectTokens = current.reselectTokens +
                    (tab to current.reselectTokenFor(tab) + 1)
            )
        )
    }

    /** Pushes a route onto the owning rail stack and selects that rail destination. */
    fun navigate(destination: TvDestination) {
        val current = mutableState.value
        val targetTab = destination.owningTab() ?: current.selected
        if (destination == targetTab.root) {
            val nextStack = listOf(destination)
            if (current.selected != targetTab || current.stackFor(targetTab) != nextStack) {
                update(
                    current.copy(
                        selected = targetTab,
                        tabStacks = current.tabStacks + (targetTab to nextStack)
                    )
                )
            }
            return
        }
        val targetStack = current.stackFor(targetTab)
        if (targetStack.lastOrNull() == destination) {
            if (current.selected != targetTab) {
                update(current.copy(selected = targetTab))
            }
            return
        }
        update(
            current.copy(
                selected = targetTab,
                tabStacks = current.tabStacks + (targetTab to (targetStack + destination))
            )
        )
    }

    /** Pops the active stack, then returns to Home from a non-Home rail root. */
    fun back(): Boolean {
        val current = mutableState.value
        val tab = current.selected
        val stack = current.stackFor(tab)
        if (stack.size > 1) {
            update(current.copy(tabStacks = current.tabStacks + (tab to stack.dropLast(1))))
            return true
        }
        if (tab != TvPrimaryDestination.Home) {
            update(current.copy(selected = TvPrimaryDestination.Home))
            return true
        }
        return false
    }

    /** Returns to the Home rail root without changing the session epoch. */
    fun goHome() {
        val current = mutableState.value
        update(
            current.copy(
                selected = TvPrimaryDestination.Home,
                tabStacks = current.tabStacks +
                    (TvPrimaryDestination.Home to listOf(TvDestination.Home))
            )
        )
    }

    fun reset() {
        clearDestinationStores()
        savedStateHandle.remove<ArrayList<String>>(LEGACY_BACK_STACK_KEY)
        val current = mutableState.value
        update(
            TvNavigationState(
                sessionEpoch = current.sessionEpoch + 1
            )
        )
    }

    fun ownerFor(destinationKey: String): ViewModelStoreOwner =
        destinationScopes.ownerFor(destinationKey)

    fun ownerFor(tab: TvPrimaryDestination, destination: TvDestination): ViewModelStoreOwner =
        ownerFor(tab.scopeKeyFor(destination))

    fun retainDestinations(activeKeys: Set<String>) {
        destinationScopes.retain(activeKeys)
    }

    override fun onCleared() {
        clearDestinationStores()
    }

    private fun clearDestinationStores() {
        destinationScopes.clear()
    }

    private fun update(next: TvNavigationState) {
        mutableState.value = next
        persistState(next)
    }

    private fun persistState(state: TvNavigationState) {
        savedStateHandle[SELECTED_TAB_KEY] = state.selected.key
        TvPrimaryDestination.entries.forEach { tab ->
            savedStateHandle[TAB_STACK_PREFIX + tab.key] =
                ArrayList(state.stackFor(tab).map(::encode))
        }
    }

    private fun restoreState(): TvNavigationState {
        if (hasTabSavedState()) return restoreTabState()
        val legacy = savedStateHandle.get<ArrayList<String>>(LEGACY_BACK_STACK_KEY)
        if (!legacy.isNullOrEmpty()) {
            val migrated = migrateLegacy(legacy.mapNotNull(::decode))
            savedStateHandle.remove<ArrayList<String>>(LEGACY_BACK_STACK_KEY)
            persistState(migrated)
            return migrated
        }
        return TvNavigationState()
    }

    private fun hasTabSavedState(): Boolean = savedStateHandle.contains(SELECTED_TAB_KEY) ||
        TvPrimaryDestination.entries.any { savedStateHandle.contains(TAB_STACK_PREFIX + it.key) }

    private fun restoreTabState(): TvNavigationState {
        val selected = savedStateHandle.get<String>(SELECTED_TAB_KEY)
            ?.let { key -> TvPrimaryDestination.entries.firstOrNull { it.key == key } }
            ?: TvPrimaryDestination.Home
        val stacks = TvPrimaryDestination.entries.associateWith { tab ->
            val encoded = savedStateHandle.get<ArrayList<String>>(TAB_STACK_PREFIX + tab.key)
            val decoded = encoded?.mapNotNull(::decode).orEmpty()
            if (decoded.isEmpty() || decoded.first() != tab.root) {
                listOf(tab.root)
            } else {
                decoded
            }
        }
        return TvNavigationState(selected = selected, tabStacks = stacks)
    }

    private fun migrateLegacy(decoded: List<TvDestination>): TvNavigationState {
        val stacks = TvPrimaryDestination.entries.associateWith {
            mutableListOf<TvDestination>(it.root)
        }
        var selected = TvPrimaryDestination.Home
        var active = TvPrimaryDestination.Home
        decoded.forEach { destination ->
            val owning = destination.owningTab()
            if (owning != null) {
                selected = owning
                active = owning
                val stack = stacks.getValue(owning)
                if (destination == owning.root) {
                    stack.clear()
                    stack += owning.root
                } else if (stack.lastOrNull() != destination) {
                    stack += destination
                }
            } else {
                val stack = stacks.getValue(active)
                if (stack.lastOrNull() != destination) stack += destination
            }
        }
        return TvNavigationState(
            selected = selected,
            tabStacks = stacks.mapValues { it.value.toList() }
        )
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

    private companion object {
        const val SELECTED_TAB_KEY = "tv_selected_tab"
        const val TAB_STACK_PREFIX = "tv_tab_stack_"
        const val LEGACY_BACK_STACK_KEY = "tv_back_stack"
        const val DESTINATION_STATES_KEY = "tv_destination_states"
        const val FIELD_SEPARATOR = "|"
    }
}
