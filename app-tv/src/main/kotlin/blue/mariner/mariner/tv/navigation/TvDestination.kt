package blue.mariner.mariner.tv.navigation

/** Auth-safe TV destinations held in the signed-in navigation back stack. */
sealed interface TvDestination {
    val key: String

    data object Home : TvDestination {
        override val key: String = "home"
    }

    data object Browse : TvDestination {
        override val key: String = "browse"
    }

    data class ItemDetail(val itemId: String) : TvDestination {
        override val key: String = "item:$itemId"
    }

    data class ShowDetail(val showId: String) : TvDestination {
        override val key: String = "show:$showId"
    }

    data class SeasonDetail(val seasonId: String) : TvDestination {
        override val key: String = "season:$seasonId"
    }

    data object Search : TvDestination {
        override val key: String = "search"
    }

    data object Account : TvDestination {
        override val key: String = "account"
    }

    data class Playback(val itemId: String, val title: String) : TvDestination {
        override val key: String = "playback:$itemId"
    }
}

/** Immutable TV navigation state with the current destination on top. */
data class TvNavigationState(
    val backStack: List<TvDestination> = listOf(TvDestination.Home),
    val sessionEpoch: Long = 0L
) {
    val current: TvDestination
        get() = backStack.last()

    val canGoBack: Boolean
        get() = backStack.size > 1
}
