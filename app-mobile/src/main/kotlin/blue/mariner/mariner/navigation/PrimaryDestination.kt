package blue.mariner.mariner.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon

/** The five persistent phone and tablet destinations in left-to-right order. */
enum class PrimaryDestination(val key: String) {
    Home("tab-home"),
    Search("tab-search"),
    Library("tab-library"),
    Downloads("tab-downloads"),
    Account("tab-account");

    val root: DiscoveryDestination
        get() = when (this) {
            Home -> DiscoveryDestination.Home
            Search -> DiscoveryDestination.Search
            Library -> DiscoveryDestination.Library
            Downloads -> DiscoveryDestination.Downloads
            Account -> DiscoveryDestination.Account
        }
}

/** The tab that owns a destination, or null when the active tab owns it. */
fun DiscoveryDestination.owningTab(): PrimaryDestination? = when (this) {
    DiscoveryDestination.Home -> PrimaryDestination.Home
    DiscoveryDestination.Search -> PrimaryDestination.Search
    DiscoveryDestination.Library -> PrimaryDestination.Library
    DiscoveryDestination.Downloads -> PrimaryDestination.Downloads
    DiscoveryDestination.Account -> PrimaryDestination.Account
    DiscoveryDestination.ActivityFeed -> PrimaryDestination.Account
    DiscoveryDestination.Preferences -> PrimaryDestination.Account
    is DiscoveryDestination.Browse,
    DiscoveryDestination.Favorites,
    DiscoveryDestination.Collections,
    is DiscoveryDestination.CollectionDetail,
    DiscoveryDestination.SmartPlaylists,
    is DiscoveryDestination.SmartPlaylistDetail,
    is DiscoveryDestination.SmartPlaylistEditor,
    DiscoveryDestination.Genres,
    is DiscoveryDestination.GenreDetail,
    DiscoveryDestination.People,
    is DiscoveryDestination.PersonDetail,
    DiscoveryDestination.Parties -> PrimaryDestination.Library
    is DiscoveryDestination.ItemDetail,
    is DiscoveryDestination.DownloadOptions,
    is DiscoveryDestination.ShowDetail,
    is DiscoveryDestination.SeasonDetail,
    is DiscoveryDestination.Playback,
    is DiscoveryDestination.SubtitleManagement,
    is DiscoveryDestination.AddToCollection,
    is DiscoveryDestination.PartyLobby,
    is DiscoveryDestination.PartyLive -> null
}

internal fun PrimaryDestination.owns(destination: DiscoveryDestination): Boolean =
    destination.owningTab() == this

internal const val SHARED_HOME_SCOPE_KEY = "shell-home"

/** Stable scope key for a destination retained in this tab's independent stack. */
internal fun PrimaryDestination.scopeKeyFor(destination: DiscoveryDestination): String =
    if (destination is DiscoveryDestination.Playback) {
        // The same solo session can expand over any tab.
        destination.key
    } else {
        "$key$SCOPE_KEY_SEPARATOR${destination.key}"
    }

private const val SCOPE_KEY_SEPARATOR = ":"

@Composable
internal fun PrimaryDestination.label(): String = when (this) {
    PrimaryDestination.Home -> stringResource(R.string.home_title)
    PrimaryDestination.Search -> stringResource(R.string.search_title)
    PrimaryDestination.Library -> stringResource(R.string.navigation_library)
    PrimaryDestination.Downloads -> stringResource(R.string.downloads_title)
    PrimaryDestination.Account -> stringResource(R.string.account_title)
}

internal fun PrimaryDestination.icon(): MarinerIcon = when (this) {
    PrimaryDestination.Home -> MarinerIcon.Home
    PrimaryDestination.Search -> MarinerIcon.Search
    PrimaryDestination.Library -> MarinerIcon.Library
    PrimaryDestination.Downloads -> MarinerIcon.Downloads
    PrimaryDestination.Account -> MarinerIcon.Account
}
