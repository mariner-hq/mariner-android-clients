package blue.mariner.mariner.navigation

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.ViewModelStoreOwner as createDestinationOwner
import blue.mariner.mariner.core.design.DestinationSavedStateOwner
import blue.mariner.mariner.core.design.DestinationScopeStore
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Owns the discovery back stack, persists it and resets it on session changes. */
@HiltViewModel
class DiscoveryNavigationViewModel @Inject constructor(
    private val sessionGateway: SessionGateway,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val mutableState = MutableStateFlow(
        DiscoveryNavigationState(restoreBackStack())
    )
    val uiState: StateFlow<DiscoveryNavigationState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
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
                val account = session?.let(AccountIdentity::from)
                if (account != observedAccount) {
                    observedAccount = account
                    reset()
                }
            }
        }
    }

    fun navigate(destination: DiscoveryDestination) {
        val current = mutableState.value
        if (current.current == destination) return
        update(current.copy(backStack = current.backStack + destination))
    }

    /** Replaces the current destination, keeping the rest of the back stack intact. */
    fun replaceCurrent(destination: DiscoveryDestination) {
        val current = mutableState.value
        if (current.current == destination) return
        if (current.backStack.isEmpty()) {
            update(current.copy(backStack = listOf(destination)))
            return
        }
        update(current.copy(backStack = current.backStack.dropLast(1) + destination))
    }

    fun back(): Boolean {
        val current = mutableState.value
        if (!current.canGoBack) return false
        update(current.copy(backStack = current.backStack.dropLast(1)))
        return true
    }

    /** Returns to the Home root without changing the session epoch. */
    fun goHome() {
        val current = mutableState.value
        if (current.backStack == listOf(DiscoveryDestination.Home)) return
        update(current.copy(backStack = listOf(DiscoveryDestination.Home)))
    }

    /** Returns from playback to the current item's detail, replacing or popping cleanly. */
    fun goToItemDetail(itemId: String) {
        val current = mutableState.value
        val previous = current.backStack.dropLast(1).lastOrNull()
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
                backStack = listOf(DiscoveryDestination.Home),
                sessionEpoch = current.sessionEpoch + 1
            )
        )
    }

    /** Returns the retained store owner for a destination in the current back stack. */
    fun ownerFor(destinationKey: String): ViewModelStoreOwner =
        destinationScopes.getOrCreate(destinationKey).owner

    /** Clears stores for destinations that left the back stack. */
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

    private fun update(next: DiscoveryNavigationState) {
        mutableState.value = next
        val encoded = ArrayList(next.backStack.map(::encode))
        savedStateHandle[BACK_STACK_KEY] = encoded
    }

    private fun restoreBackStack(): List<DiscoveryDestination> {
        val encoded = savedStateHandle.get<ArrayList<String>>(BACK_STACK_KEY)
        val restored = encoded?.mapNotNull(::decode).orEmpty()
        if (restored.isEmpty() || restored.first() != DiscoveryDestination.Home) {
            return listOf(DiscoveryDestination.Home)
        }
        return restored
    }

    private fun encode(destination: DiscoveryDestination): String = when (destination) {
        DiscoveryDestination.Home -> "home"
        DiscoveryDestination.Search -> "search"
        is DiscoveryDestination.Browse -> listOf(
            "browse",
            encodeField(destination.libraryId),
            encodeField(destination.libraryName),
            encodeField(destination.libraryType)
        ).joinToString(FIELD_SEPARATOR)
        is DiscoveryDestination.ItemDetail ->
            "item$FIELD_SEPARATOR${encodeField(destination.itemId)}"
        is DiscoveryDestination.DownloadOptions -> listOf(
            "download-options",
            encodeField(destination.itemId),
            encodeField(destination.title)
        ).joinToString(FIELD_SEPARATOR)
        DiscoveryDestination.Downloads -> "downloads"
        is DiscoveryDestination.ShowDetail ->
            "show$FIELD_SEPARATOR${encodeField(destination.showId)}"
        is DiscoveryDestination.SeasonDetail ->
            "season$FIELD_SEPARATOR${encodeField(destination.seasonId)}"
        is DiscoveryDestination.Playback -> listOf(
            "playback",
            encodeField(destination.itemId),
            encodeField(destination.title)
        ).joinToString(FIELD_SEPARATOR)
        is DiscoveryDestination.SubtitleManagement -> listOf(
            "subtitles",
            encodeField(destination.itemId),
            encodeField(destination.title)
        ).joinToString(FIELD_SEPARATOR)
        DiscoveryDestination.Parties -> "parties"
        is DiscoveryDestination.PartyLobby ->
            "party$FIELD_SEPARATOR${encodeField(destination.partyId)}"
        is DiscoveryDestination.PartyLive ->
            "party-live$FIELD_SEPARATOR${encodeField(destination.partyId)}"
        DiscoveryDestination.Favorites -> "favorites"
        DiscoveryDestination.Collections -> "collections"
        is DiscoveryDestination.CollectionDetail -> listOf(
            "collection",
            encodeField(destination.collectionId),
            encodeField(destination.name)
        ).joinToString(FIELD_SEPARATOR)
        is DiscoveryDestination.AddToCollection -> listOf(
            "add-to-collection",
            encodeField(destination.kind.name),
            encodeField(destination.targetId),
            encodeField(destination.title)
        ).joinToString(FIELD_SEPARATOR)
        DiscoveryDestination.SmartPlaylists -> "smart-playlists"
        is DiscoveryDestination.SmartPlaylistDetail -> listOf(
            "smart-playlist",
            encodeField(destination.playlistId),
            encodeField(destination.name)
        ).joinToString(FIELD_SEPARATOR)
        is DiscoveryDestination.SmartPlaylistEditor -> listOf(
            "smart-playlist-editor",
            encodeOptional(destination.playlistId),
            encodeOptional(destination.name)
        ).joinToString(FIELD_SEPARATOR)
        DiscoveryDestination.Genres -> "genres"
        is DiscoveryDestination.GenreDetail -> listOf(
            "genre",
            encodeField(destination.genreId),
            encodeField(destination.name)
        ).joinToString(FIELD_SEPARATOR)
        DiscoveryDestination.People -> "people"
        is DiscoveryDestination.PersonDetail -> listOf(
            "person",
            encodeField(destination.personId),
            encodeField(destination.name)
        ).joinToString(FIELD_SEPARATOR)
        DiscoveryDestination.Account -> "account"
        DiscoveryDestination.Preferences -> "preferences"
    }

    private fun decode(value: String): DiscoveryDestination? {
        val parts = value.split(FIELD_SEPARATOR)
        return when (parts.firstOrNull()) {
            "home" -> DiscoveryDestination.Home
            "search" -> DiscoveryDestination.Search
            "browse" -> if (parts.size == 4) {
                DiscoveryDestination.Browse(
                    libraryId = decodeField(parts[1]),
                    libraryName = decodeField(parts[2]),
                    libraryType = decodeField(parts[3])
                )
            } else {
                null
            }
            "item" -> parts.getOrNull(1)?.let {
                DiscoveryDestination.ItemDetail(decodeField(it))
            }
            "download-options" -> if (parts.size == 3) {
                DiscoveryDestination.DownloadOptions(
                    itemId = decodeField(parts[1]),
                    title = decodeField(parts[2])
                )
            } else {
                null
            }
            "downloads" -> DiscoveryDestination.Downloads
            "show" -> parts.getOrNull(1)?.let {
                DiscoveryDestination.ShowDetail(decodeField(it))
            }
            "season" -> parts.getOrNull(1)?.let {
                DiscoveryDestination.SeasonDetail(decodeField(it))
            }
            "playback" -> if (parts.size == 3) {
                DiscoveryDestination.Playback(
                    itemId = decodeField(parts[1]),
                    title = decodeField(parts[2])
                )
            } else {
                null
            }
            "subtitles" -> if (parts.size == 3) {
                DiscoveryDestination.SubtitleManagement(
                    itemId = decodeField(parts[1]),
                    title = decodeField(parts[2])
                )
            } else {
                null
            }
            "parties" -> DiscoveryDestination.Parties
            "party" -> parts.getOrNull(1)?.let {
                DiscoveryDestination.PartyLobby(decodeField(it))
            }
            "party-live" -> parts.getOrNull(1)?.let {
                DiscoveryDestination.PartyLive(decodeField(it))
            }
            "favorites" -> DiscoveryDestination.Favorites
            "collections" -> DiscoveryDestination.Collections
            "collection" -> if (parts.size == 3) {
                DiscoveryDestination.CollectionDetail(
                    collectionId = decodeField(parts[1]),
                    name = decodeField(parts[2])
                )
            } else {
                null
            }
            "add-to-collection" -> if (parts.size == 4) {
                val kind = CollectionPickerTargetKind.entries.firstOrNull {
                    it.name == decodeField(parts[1])
                }
                kind?.let {
                    DiscoveryDestination.AddToCollection(
                        kind = it,
                        targetId = decodeField(parts[2]),
                        title = decodeField(parts[3])
                    )
                }
            } else {
                null
            }
            "smart-playlists" -> DiscoveryDestination.SmartPlaylists
            "smart-playlist" -> if (parts.size == 3) {
                DiscoveryDestination.SmartPlaylistDetail(
                    playlistId = decodeField(parts[1]),
                    name = decodeField(parts[2])
                )
            } else {
                null
            }
            "smart-playlist-editor" -> if (parts.size == 3) {
                DiscoveryDestination.SmartPlaylistEditor(
                    playlistId = decodeOptional(parts[1]),
                    name = decodeOptional(parts[2])
                )
            } else {
                null
            }
            "genres" -> DiscoveryDestination.Genres
            "genre" -> if (parts.size == 3) {
                DiscoveryDestination.GenreDetail(
                    genreId = decodeField(parts[1]),
                    name = decodeField(parts[2])
                )
            } else {
                null
            }
            "people" -> DiscoveryDestination.People
            "person" -> if (parts.size == 3) {
                DiscoveryDestination.PersonDetail(
                    personId = decodeField(parts[1]),
                    name = decodeField(parts[2])
                )
            } else {
                null
            }
            "account" -> DiscoveryDestination.Account
            "preferences" -> DiscoveryDestination.Preferences
            else -> null
        }
    }

    private fun encodeField(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun decodeField(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (_: IllegalArgumentException) {
        value
    }

    private fun encodeOptional(value: String?): String =
        if (value == null) "" else OPTIONAL_PREFIX + encodeField(value)

    private fun decodeOptional(value: String): String? {
        if (value.isEmpty()) return null
        val encoded = if (value.startsWith(OPTIONAL_PREFIX)) {
            value.removePrefix(OPTIONAL_PREFIX)
        } else {
            value
        }
        return decodeField(encoded)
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
        const val BACK_STACK_KEY = "discovery_back_stack"
        const val DESTINATION_STATES_KEY = "discovery_destination_states"
        const val FIELD_SEPARATOR = "|"
        const val OPTIONAL_PREFIX = "v"
    }
}
