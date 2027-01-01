package blue.mariner.mariner.tv.navigation

/** Auth-safe TV destinations held in the signed-in navigation tab stacks. */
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

    data class PersonDetail(val personId: String) : TvDestination {
        override val key: String = "person:$personId"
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

/** The four persistent TV rail destinations in start-to-end order. */
enum class TvPrimaryDestination(val key: String) {
    Home("tv-tab-home"),
    Search("tv-tab-search"),
    Library("tv-tab-library"),
    Account("tv-tab-account");

    val root: TvDestination
        get() = when (this) {
            Home -> TvDestination.Home
            Search -> TvDestination.Search
            Library -> TvDestination.Browse
            Account -> TvDestination.Account
        }
}

/** The rail destination that owns a route, or null for active-tab routes. */
internal fun TvDestination.owningTab(): TvPrimaryDestination? = when (this) {
    TvDestination.Home -> TvPrimaryDestination.Home
    TvDestination.Search -> TvPrimaryDestination.Search
    TvDestination.Browse -> TvPrimaryDestination.Library
    TvDestination.Account -> TvPrimaryDestination.Account
    is TvDestination.ItemDetail,
    is TvDestination.ShowDetail,
    is TvDestination.SeasonDetail,
    is TvDestination.PersonDetail,
    is TvDestination.Playback -> null
}

/** Stable view-model scope key for one route inside one retained rail stack. */
internal fun TvPrimaryDestination.scopeKeyFor(destination: TvDestination): String =
    "$key:$SCOPE_KEY_SEPARATOR${destination.key}"

private const val SCOPE_KEY_SEPARATOR = ":"

/** Immutable TV navigation state with one retained stack per rail destination. */
data class TvNavigationState(
    val selected: TvPrimaryDestination = TvPrimaryDestination.Home,
    val tabStacks: Map<TvPrimaryDestination, List<TvDestination>> = defaultTabStacks(),
    val reselectTokens: Map<TvPrimaryDestination, Long> = emptyMap(),
    val sessionEpoch: Long = 0L,
    internal val saveableKeys: Map<String, String> = emptyMap()
) {
    val backStack: List<TvDestination>
        get() = stackFor(selected)

    val current: TvDestination
        get() = backStack.last()

    val canGoBack: Boolean
        get() = backStack.size > 1 || selected != TvPrimaryDestination.Home

    /** Immersive playback hides the persistent rail. */
    val showRail: Boolean
        get() = current !is TvDestination.Playback

    /** Every retained destination key scoped to the rail stack that owns it. */
    val allDestinationKeys: Set<String>
        get() = TvPrimaryDestination.entries.flatMapTo(mutableSetOf()) { tab ->
            val seen = mutableSetOf<String>()
            stackFor(tab).mapIndexed { index, destination ->
                val scope = tab.scopeKeyFor(destination)
                if (seen.add(scope)) scope else "repeat:$index:$scope"
            }
        }

    /** Scope key for the active destination in the selected rail stack. */
    val currentScopeKey: String
        get() {
            // A filmography can lead straight back into its source title. Keep each
            // visit's focus and saved state independent, including across recreation.
            val scope = selected.scopeKeyFor(current)
            return if (backStack.indexOfFirst { it.key == current.key } == backStack.lastIndex) {
                scope
            } else {
                "repeat:${backStack.lastIndex}:$scope"
            }
        }

    // Roots and stacks saved before entry keys were introduced use the original scope key.
    internal fun saveableKey(scopeKey: String): String = saveableKeys[scopeKey] ?: scopeKey

    fun stackFor(tab: TvPrimaryDestination): List<TvDestination> =
        tabStacks[tab]?.takeIf { it.isNotEmpty() } ?: listOf(tab.root)

    fun reselectTokenFor(tab: TvPrimaryDestination): Long = reselectTokens[tab] ?: 0L

    companion object {
        fun defaultTabStacks(): Map<TvPrimaryDestination, List<TvDestination>> =
            TvPrimaryDestination.entries.associateWith { listOf(it.root) }
    }
}
