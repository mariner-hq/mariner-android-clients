package blue.mariner.mariner.tv.navigation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.navigation.DestinationEntryKeys
import blue.mariner.mariner.core.navigation.DestinationScopeStore
import blue.mariner.mariner.core.navigation.DestinationScopes
import blue.mariner.mariner.tv.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Owns the retained TV rail stacks and resets them on session/account changes. */
@HiltViewModel
class TvNavigationViewModel @Inject constructor(
    sessionGateway: SessionGateway,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val entryKeys = DestinationEntryKeys(savedStateHandle, ENTRY_KEYS)
    private val mutableState = MutableStateFlow(restoreState())
    val uiState: StateFlow<TvNavigationState> = mutableState.asStateFlow()

    private val destinationScopes: DestinationScopes = DestinationScopeStore(
        savedStateHandle = savedStateHandle,
        savedStateKey = DESTINATION_STATES_KEY
    )

    private val session = TvDestinationSession(viewModelScope, sessionGateway, ::reset)

    init {
        destinationScopes.retain(mutableState.value.allDestinationKeys)
    }

    /** Selects a rail destination, retaining its stack; reselecting pops it to root. */
    fun selectTab(tab: TvPrimaryDestination) {
        if (!session.checkCurrent()) return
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
        if (!session.checkCurrent()) return
        val current = mutableState.value
        val targetTab = destination.owningTab() ?: current.selected
        val targetStack = current.stackFor(targetTab)
        val nextStack = when {
            destination == targetTab.root -> listOf(destination)
            targetStack.last() == destination -> targetStack
            else -> targetStack + destination
        }
        if (current.selected == targetTab && nextStack == targetStack) return
        update(
            current.copy(
                selected = targetTab,
                tabStacks = current.tabStacks + (targetTab to nextStack)
            )
        )
    }

    fun replacePlayback(from: TvDestination.Playback, next: TvDestination.Playback) {
        if (!session.checkCurrent()) return
        val current = mutableState.value
        if (current.current != from || from.itemId == next.itemId) return
        val tab = current.selected
        val stack = current.stackFor(tab).dropLast(1) + next
        update(current.copy(tabStacks = current.tabStacks + (tab to stack)))
    }

    /** Pops the active stack, then returns to Home from a non-Home rail root. */
    fun back(): Boolean {
        if (!session.checkCurrent()) return true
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
        navigate(TvDestination.Home)
    }

    fun reset() {
        destinationScopes.clear()
        savedStateHandle.remove<ArrayList<String>>(LEGACY_BACK_STACK_KEY)
        update(TvNavigationState(sessionEpoch = mutableState.value.sessionEpoch + 1))
    }

    fun ownerFor(destinationKey: String): ViewModelStoreOwner =
        destinationScopes.ownerFor(destinationKey)

    fun ownerFor(tab: TvPrimaryDestination, destination: TvDestination): ViewModelStoreOwner =
        ownerFor(tab.scopeKeyFor(destination))

    fun retainDestinations(activeKeys: Set<String>) {
        destinationScopes.retain(activeKeys)
    }

    override fun onCleared() {
        destinationScopes.clear()
    }

    private fun update(requested: TvNavigationState) {
        val previous = mutableState.value
        val next = requested.reconcileDestinations(previous)
        persistState(next, previous.takeIf { it.sessionEpoch == next.sessionEpoch })
        mutableState.value = next
    }

    private fun TvNavigationState.reconcileDestinations(
        previous: TvNavigationState
    ): TvNavigationState {
        if (sessionEpoch != previous.sessionEpoch || tabStacks === previous.tabStacks) return this
        val keys = entryKeys.reconcile(
            saveableKeys,
            previous.stackFor(selected),
            stackFor(selected),
            currentScopeKey,
            { it.key }
        ) { allDestinationKeys.also(::retainDestinations) }
        return copy(saveableKeys = keys)
    }

    private fun persistState(state: TvNavigationState, previous: TvNavigationState? = null) {
        if (previous == null || !savedStateHandle.contains(SESSION_EPOCH_KEY)) {
            savedStateHandle[SESSION_EPOCH_KEY] = state.sessionEpoch
        }
        if (previous?.selected != state.selected || !savedStateHandle.contains(SELECTED_TAB_KEY)) {
            savedStateHandle[SELECTED_TAB_KEY] = state.selected.key
        }
        if (state.saveableKeys != previous?.saveableKeys) {
            entryKeys.save(state.saveableKeys)
        }
        TvPrimaryDestination.entries.forEach { tab ->
            val key = TAB_STACK_PREFIX + tab.key
            val stack = state.stackFor(tab)
            if (previous?.stackFor(tab) != stack || !savedStateHandle.contains(key)) {
                savedStateHandle[key] = ArrayList(stack.map(::encode))
            }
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
        return TvNavigationState(
            selected = selected,
            tabStacks = stacks,
            sessionEpoch = savedStateHandle[SESSION_EPOCH_KEY] ?: 0L,
            saveableKeys = entryKeys.restore()
        )
    }

    private fun migrateLegacy(decoded: List<TvDestination>): TvNavigationState {
        val stacks = TvPrimaryDestination.entries.associateWith {
            mutableListOf<TvDestination>(it.root)
        }
        var active = TvPrimaryDestination.Home
        decoded.forEach { destination ->
            val owning = destination.owningTab()
            if (owning != null) {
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
            selected = active,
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
        is TvDestination.PersonDetail ->
            "person$FIELD_SEPARATOR${encodeField(destination.personId)}"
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
            "person" -> parts.getOrNull(1)?.let { TvDestination.PersonDetail(decodeField(it)) }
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
        const val ENTRY_KEYS = "tv_entry_keys"
        const val SESSION_EPOCH_KEY = "tv_session_epoch"
        const val SELECTED_TAB_KEY = "tv_selected_tab"
        const val TAB_STACK_PREFIX = "tv_tab_stack_"
        const val LEGACY_BACK_STACK_KEY = "tv_back_stack"
        const val DESTINATION_STATES_KEY = "tv_destination_states"
        const val FIELD_SEPARATOR = "|"
    }
}
