package blue.mariner.mariner.navigation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.navigation.DestinationEntryKeys
import blue.mariner.mariner.core.navigation.DestinationScopeStore
import blue.mariner.mariner.core.navigation.DestinationScopes
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Owns the five retained destination stacks, their scopes and session fences. */
@HiltViewModel
class DiscoveryNavigationViewModel @Inject constructor(
    private val sessionGateway: SessionGateway,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val entryKeys = DestinationEntryKeys(savedStateHandle, ENTRY_KEYS)
    private val mutableState = MutableStateFlow(restoreState())
    val uiState: StateFlow<DiscoveryNavigationState> = mutableState.asStateFlow()

    private var observedAccount = currentAccount()
    private val playedEpisodes = mutableMapOf<String, MutableSet<String>>()
    private val destinationScopes: DestinationScopes = DestinationScopeStore(
        savedStateHandle = savedStateHandle,
        savedStateKey = DESTINATION_STATES_KEY
    )

    init {
        retainDestinations(mutableState.value.allDestinationKeys)
        viewModelScope.launch {
            combine(sessionGateway.session, sessionGateway.signOutFence) { _, _ -> Unit }
                .collect { checkSession() }
        }
    }

    private fun currentAccount() = sessionGateway.session.value?.let(AccountIdentity::from) to
        sessionGateway.currentSignOutFence()

    // A navigation action can arrive before the login change reaches the collector.
    private fun checkSession(): Boolean {
        val account = currentAccount()
        if (account == observedAccount) return true
        observedAccount = account
        reset()
        return false
    }

    /** Switches tabs, retaining every tab stack; reselecting active pops it to root. */
    fun selectTab(tab: PrimaryDestination) {
        if (!checkSession()) return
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

    /** Pushes a destination onto its owning tab stack and selects that tab. */
    fun navigate(destination: DiscoveryDestination) {
        if (!checkSession()) return
        val current = mutableState.value
        val targetTab = destination.owningTab() ?: current.selected
        if (destination == targetTab.root) {
            val nextStacks = current.tabStacks + (targetTab to listOf(destination))
            if (current.selected != targetTab ||
                current.stackFor(targetTab) != listOf(destination)
            ) {
                update(current.copy(selected = targetTab, tabStacks = nextStacks))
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

    /** A credit belongs to the title's stack, even outside the People directory. */
    internal fun openCredit(personId: String, name: String) {
        openInTab(uiState.value.selected, DiscoveryDestination.PersonDetail(personId, name))
    }

    /** Switches to [tab] and opens [destination] on top of its retained stack. */
    fun openInTab(tab: PrimaryDestination, destination: DiscoveryDestination) {
        if (!checkSession()) return
        val current = mutableState.value
        val stack = current.stackFor(tab)
        val nextStack = if (stack.lastOrNull() == destination) {
            stack
        } else {
            stack + destination
        }
        update(
            current.copy(
                selected = tab,
                tabStacks = current.tabStacks + (tab to nextStack)
            )
        )
    }

    /** Replaces the current destination, keeping the rest of the active tab stack. */
    fun replaceCurrent(destination: DiscoveryDestination) {
        if (!checkSession()) return
        val current = mutableState.value
        val tab = current.selected
        val stack = current.stackFor(tab)
        if (stack.lastOrNull() == destination) return
        val nextStack = if (stack.isEmpty()) {
            listOf(destination)
        } else {
            stack.dropLast(1) + destination
        }
        update(current.copy(tabStacks = current.tabStacks + (tab to nextStack)))
    }

    internal fun minimize(player: DiscoveryDestination.Playback) {
        if (!checkSession()) return
        val state = uiState.value
        if (state.current !== player || state.backStack.size < 2) return
        update(
            state.copy(
                minimized = player,
                tabStacks = state.tabStacks + (state.selected to state.backStack.dropLast(1))
            )
        )
    }

    internal fun restore(player: DiscoveryDestination.Playback) {
        if (uiState.value.minimized === player) navigate(player)
    }

    internal fun closeMini(player: DiscoveryDestination.Playback) {
        if (!checkSession() || uiState.value.minimized !== player) return
        update(uiState.value.copy(minimized = null))
    }

    /** Pops the active stack, then returns to Home from a non-Home root. */
    fun back(): Boolean {
        if (!checkSession()) return false
        val current = mutableState.value
        val tab = current.selected
        val stack = current.stackFor(tab)
        if (stack.size > 1) {
            update(
                current.copy(
                    tabStacks = current.tabStacks + (tab to stack.dropLast(1))
                )
            )
            return true
        }
        if (tab != PrimaryDestination.Home) {
            update(current.copy(selected = PrimaryDestination.Home))
            return true
        }
        return false
    }

    /** Returns to the Home root without changing the session epoch. */
    fun goHome() {
        if (!checkSession()) return
        val current = mutableState.value
        val stacks = if (current.current is DiscoveryDestination.Playback) {
            current.tabStacks + (current.selected to current.backStack.dropLast(1))
        } else {
            current.tabStacks
        }
        update(
            current.copy(
                selected = PrimaryDestination.Home,
                tabStacks = stacks + (PrimaryDestination.Home to listOf(DiscoveryDestination.Home))
            )
        )
    }

    /** Returns from playback to the current item's detail, replacing or popping cleanly. */
    fun goToItemDetail(itemId: String) {
        val current = mutableState.value
        val previous = current.stackFor(current.selected).dropLast(1).lastOrNull()
        if (previous == DiscoveryDestination.ItemDetail(itemId)) {
            back()
            return
        }
        replaceCurrent(DiscoveryDestination.ItemDetail(itemId))
    }

    fun reset() {
        clearDestinationStores()
        val current = mutableState.value
        update(
            DiscoveryNavigationState(
                sessionEpoch = current.sessionEpoch + 1
            )
        )
    }

    /** Returns the retained store owner for a destination in any tab stack. */
    fun ownerFor(destinationKey: String): ViewModelStoreOwner =
        destinationScopes.ownerFor(destinationKey)

    /** Returns the retained store owner for [destination] within [tab]'s stack. */
    fun ownerFor(tab: PrimaryDestination, destination: DiscoveryDestination): ViewModelStoreOwner =
        ownerFor(tab.scopeKeyFor(destination))

    /** Clears stores for destinations that left every retained tab stack. */
    fun retainDestinations(activeKeys: Set<String>) {
        playedEpisodes.keys.retainAll(activeKeys)
        destinationScopes.retain(activeKeys + SHARED_HOME_SCOPE_KEY)
    }

    internal fun takePlayedEpisodes(state: DiscoveryNavigationState): Set<String> {
        if (!checkSession() || state != uiState.value) return emptySet()
        return playedEpisodes.remove(state.currentScopeKey).orEmpty()
    }

    /** Each retained season will refresh only the pages that contain this item. */
    internal fun progressChanged(itemId: String) {
        if (!checkSession()) return
        markPlayed(uiState.value, itemId)
    }

    private fun markPlayed(state: DiscoveryNavigationState, itemId: String) {
        PrimaryDestination.entries.forEach { tab ->
            state.stackFor(tab).filterIsInstance<DiscoveryDestination.SeasonDetail>()
                .forEach { season ->
                    playedEpisodes.getOrPut(tab.scopeKeyFor(season)) { mutableSetOf() }.add(itemId)
                }
        }
    }

    override fun onCleared() {
        clearDestinationStores()
    }

    private fun clearDestinationStores() {
        playedEpisodes.clear()
        destinationScopes.clear()
    }

    private fun update(requested: DiscoveryNavigationState) {
        val previous = mutableState.value
        if (requested == previous) return
        val next = requested.exclusivePlayback().reconcileDestinations(previous)
        if (previous.sessionEpoch == next.sessionEpoch) {
            val player = previous.minimized ?: previous.current as? DiscoveryDestination.Playback
            if (player != null &&
                player.musicQueue == null &&
                player.key !in next.allDestinationKeys
            ) {
                markPlayed(next, player.itemId)
            }
        }
        persistState(next, previous)
        mutableState.value = next
    }

    private fun DiscoveryNavigationState.reconcileDestinations(
        previous: DiscoveryNavigationState
    ): DiscoveryNavigationState {
        if (sessionEpoch != previous.sessionEpoch) return this
        if (tabStacks === previous.tabStacks && minimized == previous.minimized) return this
        // A mini close or replacement can leave the active stack unchanged or grow it.
        // Retire removed owners even then, before another player can be created.
        val retained = allDestinationKeys
        retainDestinations(retained)
        val keys = entryKeys.reconcile(
            saveableKeys.filterKeys { it in retained },
            previous.stackFor(selected),
            stackFor(selected),
            currentScopeKey,
            { it.key }
        ) { retained }
        return copy(saveableKeys = keys)
    }

    private fun persistState(
        state: DiscoveryNavigationState,
        previous: DiscoveryNavigationState? = null
    ) {
        savedStateHandle[SESSION_EPOCH_KEY] = state.sessionEpoch
        savedStateHandle[SELECTED_TAB_KEY] = state.selected.key
        if (state.saveableKeys != previous?.saveableKeys) {
            entryKeys.save(state.saveableKeys)
        }
        PrimaryDestination.entries.forEach { tab ->
            val key = TAB_STACK_PREFIX + tab.key
            val stack = state.stackFor(tab)
            if (previous?.stackFor(tab) !== stack || !savedStateHandle.contains(key)) {
                // A cold launch returns to Browse without serializing or restarting a queue.
                val restorable = stack.filterNot {
                    it is DiscoveryDestination.Playback && it.musicQueue != null
                }
                savedStateHandle[key] = ArrayList(restorable.map(DiscoveryDestinationCodec::encode))
            }
        }
    }

    private fun restoreState(): DiscoveryNavigationState {
        if (hasTabSavedState()) return restoreTabState()
        val legacy = savedStateHandle.get<ArrayList<String>>(LEGACY_BACK_STACK_KEY)
        if (!legacy.isNullOrEmpty()) {
            savedStateHandle.remove<ArrayList<String>>(LEGACY_BACK_STACK_KEY)
            val migrated = migrateLegacy(legacy.mapNotNull(DiscoveryDestinationCodec::decode))
            persistState(migrated)
            return migrated
        }
        return DiscoveryNavigationState()
    }

    private fun hasTabSavedState(): Boolean = savedStateHandle.contains(SELECTED_TAB_KEY) ||
        PrimaryDestination.entries.any { savedStateHandle.contains(TAB_STACK_PREFIX + it.key) }

    private fun restoreTabState(): DiscoveryNavigationState {
        val selected = savedStateHandle.get<String>(SELECTED_TAB_KEY)
            ?.let { key -> PrimaryDestination.entries.firstOrNull { it.key == key } }
            ?: PrimaryDestination.Home
        val stacks = PrimaryDestination.entries.associateWith { tab ->
            val encoded = savedStateHandle.get<ArrayList<String>>(TAB_STACK_PREFIX + tab.key)
            val decoded = encoded?.mapNotNull(DiscoveryDestinationCodec::decode).orEmpty()
            if (decoded.isEmpty() || decoded.first() != tab.root) {
                listOf(tab.root)
            } else {
                decoded
            }
        }
        return DiscoveryNavigationState(
            selected = selected,
            tabStacks = stacks,
            sessionEpoch = savedStateHandle[SESSION_EPOCH_KEY] ?: 0L,
            saveableKeys = entryKeys.restore()
        )
    }

    private fun migrateLegacy(decoded: List<DiscoveryDestination>): DiscoveryNavigationState {
        val stacks = PrimaryDestination.entries.associateWith { mutableListOf(it.root) }
        var selected = PrimaryDestination.Home
        var active = PrimaryDestination.Home
        decoded.forEach { destination ->
            val owning = destination.owningTab()
            if (owning != null) {
                selected = owning
                active = owning
                if (destination != owning.root) {
                    val stack = stacks.getValue(owning)
                    if (stack.lastOrNull() != destination) stack += destination
                }
            } else {
                val stack = stacks.getValue(active)
                if (stack.lastOrNull() != destination) stack += destination
            }
        }
        return DiscoveryNavigationState(
            selected = selected,
            tabStacks = stacks.mapValues { it.value.toList() }
        )
    }

    private companion object {
        const val ENTRY_KEYS = "discovery_entry_keys"
        const val SESSION_EPOCH_KEY = "discovery_session_epoch"
        const val SELECTED_TAB_KEY = "discovery_selected_tab"
        const val TAB_STACK_PREFIX = "discovery_tab_stack_"
        const val LEGACY_BACK_STACK_KEY = "discovery_back_stack"
        const val DESTINATION_STATES_KEY = "discovery_destination_states"
    }
}
