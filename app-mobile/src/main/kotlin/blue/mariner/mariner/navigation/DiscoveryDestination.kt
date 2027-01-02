package blue.mariner.mariner.navigation

import blue.mariner.mariner.core.playback.MusicQueue

/** Which collection member target the add-to-collection picker edits. */
enum class CollectionPickerTargetKind {
    Item,
    Show
}

/** Auth-safe destinations reachable from the signed-in discovery shell. */
sealed interface DiscoveryDestination {
    /** Stable key used to scope each destination's view model store. */
    val key: String

    data object Home : DiscoveryDestination {
        override val key: String = "home"
    }

    /** Library hub root: libraries plus every discovery destination. */
    data object Library : DiscoveryDestination {
        override val key: String = "library"
    }

    data class Browse(val libraryId: String, val libraryName: String, val libraryType: String) :
        DiscoveryDestination {
        override val key: String = "browse:$libraryId"
    }

    data class ItemDetail(val itemId: String) : DiscoveryDestination {
        override val key: String = "item:$itemId"
    }

    data class DownloadOptions(val itemId: String, val title: String) : DiscoveryDestination {
        override val key: String = "download-options:$itemId"
    }

    data object Downloads : DiscoveryDestination {
        override val key: String = "downloads"
    }

    data class ShowDetail(val showId: String) : DiscoveryDestination {
        override val key: String = "show:$showId"
    }

    data class SeasonDetail(val seasonId: String) : DiscoveryDestination {
        override val key: String = "season:$seasonId"
    }

    data class Playback(
        val itemId: String,
        val title: String,
        val musicQueue: MusicQueue? = null,
        val startPlaying: Boolean = true
    ) : DiscoveryDestination {
        override val key: String = musicQueue?.let { "music:${it.index}:$itemId" }
            ?: "playback:$itemId"
    }

    data class SubtitleManagement(val itemId: String, val title: String) : DiscoveryDestination {
        override val key: String = "subtitles:$itemId"
    }

    data object Search : DiscoveryDestination {
        override val key: String = "search"
    }

    data object Parties : DiscoveryDestination {
        override val key: String = "parties"
    }

    data class PartyLobby(val partyId: String) : DiscoveryDestination {
        override val key: String = "party:$partyId"
    }

    data class PartyLive(val partyId: String) : DiscoveryDestination {
        override val key: String = "party-live:$partyId"
    }

    data object Favorites : DiscoveryDestination {
        override val key: String = "favorites"
    }

    data object Collections : DiscoveryDestination {
        override val key: String = "collections"
    }

    data class CollectionDetail(val collectionId: String, val name: String) :
        DiscoveryDestination {
        override val key: String = "collection:$collectionId"
    }

    data class AddToCollection(
        val kind: CollectionPickerTargetKind,
        val targetId: String,
        val title: String
    ) : DiscoveryDestination {
        override val key: String = "add-to-collection:${kind.name}:$targetId"
    }

    data object SmartPlaylists : DiscoveryDestination {
        override val key: String = "smart-playlists"
    }

    data class SmartPlaylistDetail(val playlistId: String, val name: String) :
        DiscoveryDestination {
        override val key: String = "smart-playlist:$playlistId"
    }

    data class SmartPlaylistEditor(val playlistId: String?, val name: String?) :
        DiscoveryDestination {
        override val key: String = "smart-playlist-editor:${playlistId ?: "new"}"
    }

    data object Genres : DiscoveryDestination {
        override val key: String = "genres"
    }

    data class GenreDetail(val genreId: String, val name: String) : DiscoveryDestination {
        override val key: String = "genre:$genreId"
    }

    data object People : DiscoveryDestination {
        override val key: String = "people"
    }

    data class PersonDetail(val personId: String, val name: String) : DiscoveryDestination {
        override val key: String = "person:$personId"
    }

    data object Account : DiscoveryDestination {
        override val key: String = "account"
    }

    data object ActivityFeed : DiscoveryDestination {
        override val key: String = "activity"
    }

    data object Preferences : DiscoveryDestination {
        override val key: String = "preferences"
    }
}

/** Immutable multi-tab navigation state with one retained stack per primary destination. */
data class DiscoveryNavigationState(
    val selected: PrimaryDestination = PrimaryDestination.Home,
    val tabStacks: Map<PrimaryDestination, List<DiscoveryDestination>> = defaultTabStacks(),
    val reselectTokens: Map<PrimaryDestination, Long> = emptyMap(),
    val sessionEpoch: Long = 0,
    internal val saveableKeys: Map<String, String> = emptyMap(),
    // Retained across configuration changes only. Process restoration must never start a mini.
    internal val minimized: DiscoveryDestination.Playback? = null
) {
    val backStack: List<DiscoveryDestination>
        get() = stackFor(selected)

    val current: DiscoveryDestination
        get() = backStack.last()

    val canGoBack: Boolean
        get() = backStack.size > 1 || selected != PrimaryDestination.Home

    /** Every retained destination key scoped to the tab stack that owns it. */
    val allDestinationKeys: Set<String>
        get() = PrimaryDestination.entries.flatMapTo(mutableSetOf()) { tab ->
            stackFor(tab).map { destination -> tab.scopeKeyFor(destination) }
        }.apply {
            minimized?.let { add(it.key) }
        }

    /** Scope key for the active destination in the selected tab. */
    val currentScopeKey: String
        get() = selected.scopeKeyFor(current)

    // Roots and stacks saved before entry keys were introduced use the original scope key.
    internal fun saveableKey(scopeKey: String): String = saveableKeys[scopeKey] ?: scopeKey

    fun stackFor(tab: PrimaryDestination): List<DiscoveryDestination> =
        tabStacks[tab]?.takeIf { it.isNotEmpty() } ?: listOf(tab.root)

    fun reselectTokenFor(tab: PrimaryDestination): Long = reselectTokens[tab] ?: 0L

    companion object {
        fun defaultTabStacks(): Map<PrimaryDestination, List<DiscoveryDestination>> =
            PrimaryDestination.entries.associateWith { listOf(it.root) }
    }
}
