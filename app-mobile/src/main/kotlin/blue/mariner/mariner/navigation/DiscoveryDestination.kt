package blue.mariner.mariner.navigation

/** Auth-safe destinations reachable from the signed-in discovery shell. */
sealed interface DiscoveryDestination {
    /** Stable key used to scope each destination's view model store. */
    val key: String

    data object Home : DiscoveryDestination {
        override val key: String = "home"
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

    data class Playback(val itemId: String, val title: String) : DiscoveryDestination {
        override val key: String = "playback:$itemId"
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
}

/** Immutable discovery navigation stack with the current destination on top. */
data class DiscoveryNavigationState(
    val backStack: List<DiscoveryDestination> = listOf(DiscoveryDestination.Home),
    val sessionEpoch: Long = 0
) {
    val current: DiscoveryDestination
        get() = backStack.last()

    val canGoBack: Boolean
        get() = backStack.size > 1
}
