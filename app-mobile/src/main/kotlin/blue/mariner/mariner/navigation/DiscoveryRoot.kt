package blue.mariner.mariner.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import blue.mariner.mariner.discovery.BrowseRoute
import blue.mariner.mariner.discovery.ItemDetailRoute
import blue.mariner.mariner.discovery.SearchRoute
import blue.mariner.mariner.discovery.SeasonDetailRoute
import blue.mariner.mariner.discovery.ShowDetailRoute
import blue.mariner.mariner.home.HomeRoute

/** Auth-safe discovery navigation shell hosting Home, browse, detail and search destinations. */
@Composable
fun DiscoveryRoot(
    onSignOut: () -> Unit,
    navigationViewModel: DiscoveryNavigationViewModel = hiltViewModel()
) {
    val navigationState by navigationViewModel.uiState.collectAsStateWithLifecycle()
    val destination = navigationState.current
    val destinationStores = remember { mutableMapOf<String, ViewModelStore>() }
    val activeKeys = navigationState.backStack.map { it.key }.toSet()
    SideEffect {
        val staleKeys = destinationStores.keys.filter { it !in activeKeys }
        staleKeys.forEach { key -> destinationStores.remove(key)?.clear() }
    }
    DisposableEffect(Unit) {
        onDispose {
            destinationStores.values.forEach { it.clear() }
            destinationStores.clear()
        }
    }
    BackHandler(enabled = navigationState.canGoBack) {
        navigationViewModel.back()
    }
    DestinationStore(
        destinationKey = destination.key,
        stores = destinationStores
    ) {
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
                }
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
                onBack = { navigationViewModel.back() }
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

/** Gives each destination in the back stack its own retained view model store. */
@Composable
private fun DestinationStore(
    destinationKey: String,
    stores: MutableMap<String, ViewModelStore>,
    content: @Composable () -> Unit
) {
    val owner = remember(destinationKey) {
        val store = stores.getOrPut(destinationKey) { ViewModelStore() }
        object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = store
        }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        content()
    }
}
