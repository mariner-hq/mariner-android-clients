package blue.mariner.mariner.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import blue.mariner.mariner.discovery.BrowseRoute
import blue.mariner.mariner.discovery.ItemDetailRoute
import blue.mariner.mariner.discovery.SearchRoute
import blue.mariner.mariner.discovery.SeasonDetailRoute
import blue.mariner.mariner.discovery.ShowDetailRoute
import blue.mariner.mariner.downloads.DownloadOptionsRoute
import blue.mariner.mariner.downloads.DownloadsRoute
import blue.mariner.mariner.home.HomeRoute
import blue.mariner.mariner.playback.PlaybackRoute
import blue.mariner.mariner.subtitles.SubtitleManagementRoute

/** Auth-safe discovery navigation shell hosting Home, browse, detail and search destinations. */
@Composable
fun DiscoveryRoot(
    onSignOut: () -> Unit,
    maintenanceNotice: String? = null,
    onDismissMaintenanceNotice: () -> Unit = {},
    navigationViewModel: DiscoveryNavigationViewModel = hiltViewModel()
) {
    val navigationState by navigationViewModel.uiState.collectAsStateWithLifecycle()
    val destination = navigationState.current
    val saveableStateHolder = rememberSaveableStateHolder()
    val trackedKeys = remember { mutableSetOf<String>() }
    var handledEpoch by remember { mutableLongStateOf(navigationState.sessionEpoch) }
    val activeKeys = navigationState.backStack.map { it.key }
    SideEffect {
        val activeKeySet = activeKeys.toSet()
        if (handledEpoch != navigationState.sessionEpoch) {
            trackedKeys.forEach(saveableStateHolder::removeState)
            trackedKeys.clear()
            handledEpoch = navigationState.sessionEpoch
        } else {
            (trackedKeys - activeKeySet).forEach(saveableStateHolder::removeState)
        }
        navigationViewModel.retainDestinations(activeKeySet)
        trackedKeys.clear()
        trackedKeys.addAll(activeKeys)
    }
    BackHandler(enabled = navigationState.canGoBack) {
        navigationViewModel.back()
    }
    CompositionLocalProvider(
        LocalViewModelStoreOwner provides navigationViewModel.ownerFor(destination.key)
    ) {
        saveableStateHolder.SaveableStateProvider(destination.key) {
            when (val current = destination) {
                DiscoveryDestination.Home -> HomeRoute(
                    onSignOut = onSignOut,
                    onOpenLibrary = { library ->
                        navigationViewModel.navigate(
                            DiscoveryDestination.Browse(
                                libraryId = library.id,
                                libraryName = library.name,
                                libraryType = library.type
                            )
                        )
                    },
                    onOpenItem = { itemId ->
                        navigationViewModel.navigate(DiscoveryDestination.ItemDetail(itemId))
                    },
                    onOpenShow = { showId ->
                        navigationViewModel.navigate(DiscoveryDestination.ShowDetail(showId))
                    },
                    onSearch = {
                        navigationViewModel.navigate(DiscoveryDestination.Search)
                    },
                    onOpenDownloads = {
                        navigationViewModel.navigate(DiscoveryDestination.Downloads)
                    },
                    maintenanceNotice = maintenanceNotice,
                    onDismissMaintenanceNotice = onDismissMaintenanceNotice
                )
                is DiscoveryDestination.Browse -> BrowseRoute(
                    libraryId = current.libraryId,
                    libraryName = current.libraryName,
                    libraryType = current.libraryType,
                    onBack = { navigationViewModel.back() },
                    onOpenItem = { itemId ->
                        navigationViewModel.navigate(DiscoveryDestination.ItemDetail(itemId))
                    },
                    onOpenShow = { showId ->
                        navigationViewModel.navigate(DiscoveryDestination.ShowDetail(showId))
                    }
                )
                is DiscoveryDestination.ItemDetail -> ItemDetailRoute(
                    itemId = current.itemId,
                    onBack = { navigationViewModel.back() },
                    onPlay = { itemId, title ->
                        navigationViewModel.navigate(DiscoveryDestination.Playback(itemId, title))
                    },
                    onDownload = { itemId, title ->
                        navigationViewModel.navigate(
                            DiscoveryDestination.DownloadOptions(itemId, title)
                        )
                    },
                    onSubtitles = { itemId, title ->
                        navigationViewModel.navigate(
                            DiscoveryDestination.SubtitleManagement(itemId, title)
                        )
                    }
                )
                is DiscoveryDestination.DownloadOptions -> DownloadOptionsRoute(
                    itemId = current.itemId,
                    title = current.title,
                    onBack = { navigationViewModel.back() },
                    onOpenDownloads = {
                        navigationViewModel.navigate(DiscoveryDestination.Downloads)
                    }
                )
                DiscoveryDestination.Downloads -> DownloadsRoute(
                    onBack = { navigationViewModel.back() },
                    onPlayLocal = { itemId, title ->
                        navigationViewModel.navigate(DiscoveryDestination.Playback(itemId, title))
                    }
                )
                is DiscoveryDestination.ShowDetail -> ShowDetailRoute(
                    showId = current.showId,
                    onBack = { navigationViewModel.back() },
                    onOpenSeason = { seasonId ->
                        navigationViewModel.navigate(DiscoveryDestination.SeasonDetail(seasonId))
                    }
                )
                is DiscoveryDestination.SeasonDetail -> SeasonDetailRoute(
                    seasonId = current.seasonId,
                    onBack = { navigationViewModel.back() },
                    onOpenEpisode = { itemId ->
                        navigationViewModel.navigate(DiscoveryDestination.ItemDetail(itemId))
                    }
                )
                is DiscoveryDestination.Playback -> PlaybackRoute(
                    itemId = current.itemId,
                    title = current.title,
                    onBack = { navigationViewModel.back() },
                    onManageSubtitles = { itemId, title ->
                        navigationViewModel.navigate(
                            DiscoveryDestination.SubtitleManagement(itemId, title)
                        )
                    },
                    onPlayNext = { itemId, title ->
                        navigationViewModel.replaceCurrent(
                            DiscoveryDestination.Playback(itemId, title)
                        )
                    }
                )
                is DiscoveryDestination.SubtitleManagement -> SubtitleManagementRoute(
                    itemId = current.itemId,
                    title = current.title,
                    onBack = { navigationViewModel.back() }
                )
                DiscoveryDestination.Search -> SearchRoute(
                    onBack = { navigationViewModel.back() },
                    onOpenItem = { itemId ->
                        navigationViewModel.navigate(DiscoveryDestination.ItemDetail(itemId))
                    },
                    onOpenShow = { showId ->
                        navigationViewModel.navigate(DiscoveryDestination.ShowDetail(showId))
                    }
                )
            }
        }
    }
}
