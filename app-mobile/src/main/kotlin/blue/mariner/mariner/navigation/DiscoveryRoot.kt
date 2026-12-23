package blue.mariner.mariner.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import blue.mariner.mariner.account.AccountRoute
import blue.mariner.mariner.collections.AddToCollectionRoute
import blue.mariner.mariner.collections.CollectionDetailRoute
import blue.mariner.mariner.collections.CollectionTargetKind
import blue.mariner.mariner.collections.CollectionsRoute
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.discovery.BrowseRoute
import blue.mariner.mariner.discovery.ItemDetailRoute
import blue.mariner.mariner.discovery.SearchRoute
import blue.mariner.mariner.discovery.SeasonDetailRoute
import blue.mariner.mariner.discovery.ShowDetailRoute
import blue.mariner.mariner.downloads.DownloadOptionsRoute
import blue.mariner.mariner.downloads.DownloadsRoute
import blue.mariner.mariner.favorites.FavoritesRoute
import blue.mariner.mariner.genres.GenreDetailRoute
import blue.mariner.mariner.genres.GenresRoute
import blue.mariner.mariner.home.HomeRoute
import blue.mariner.mariner.home.HomeViewModel
import blue.mariner.mariner.library.LibraryRoute
import blue.mariner.mariner.party.PartiesRoute
import blue.mariner.mariner.party.PartyLiveRoute
import blue.mariner.mariner.party.PartyLobbyRoute
import blue.mariner.mariner.people.PeopleRoute
import blue.mariner.mariner.people.PersonDetailRoute
import blue.mariner.mariner.playback.PlaybackRoute
import blue.mariner.mariner.preferences.PreferencesRoute
import blue.mariner.mariner.realtime.ViewerEventsShellViewModel
import blue.mariner.mariner.smartplaylists.SmartPlaylistDetailRoute
import blue.mariner.mariner.smartplaylists.SmartPlaylistEditorRoute
import blue.mariner.mariner.smartplaylists.SmartPlaylistsRoute
import blue.mariner.mariner.subtitles.SubtitleManagementRoute

/** Auth-safe discovery navigation shell hosting Home, browse, detail and search destinations. */
@Composable
fun DiscoveryRoot(
    onSignOut: (SessionSignOutFence) -> Boolean,
    maintenanceNotice: String? = null,
    onDismissMaintenanceNotice: () -> Unit = {},
    onReplayTour: () -> Unit = {},
    navigationViewModel: DiscoveryNavigationViewModel = hiltViewModel(),
    viewerEventsViewModel: ViewerEventsShellViewModel = hiltViewModel()
) {
    val navigationState by navigationViewModel.uiState.collectAsStateWithLifecycle()
    val sharedHomeOwner = remember(navigationViewModel, navigationState.sessionEpoch) {
        navigationViewModel.ownerFor(SHARED_HOME_SCOPE_KEY)
    }
    val sharedHomeViewModel: HomeViewModel = hiltViewModel(
        viewModelStoreOwner = sharedHomeOwner
    )
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewerEventsViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewerEventsViewModel.onForeground()
                Lifecycle.Event.ON_STOP -> viewerEventsViewModel.onBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        viewerEventsViewModel.onForeground()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewerEventsViewModel.onBackground()
        }
    }
    val destination = navigationState.current
    val destinationScopeKey = navigationState.currentScopeKey
    val saveableStateHolder = rememberSaveableStateHolder()
    val trackedKeys = remember { mutableSetOf<String>() }
    var handledEpoch by remember { mutableLongStateOf(navigationState.sessionEpoch) }
    val destinationKeys = navigationState.allDestinationKeys
    SideEffect {
        if (handledEpoch != navigationState.sessionEpoch) {
            trackedKeys.forEach(saveableStateHolder::removeState)
            trackedKeys.clear()
            handledEpoch = navigationState.sessionEpoch
        } else {
            (trackedKeys - destinationKeys).forEach(saveableStateHolder::removeState)
        }
        navigationViewModel.retainDestinations(destinationKeys + SHARED_HOME_SCOPE_KEY)
        trackedKeys.clear()
        trackedKeys.addAll(destinationKeys)
    }
    BackHandler(enabled = navigationState.canGoBack) {
        navigationViewModel.back()
    }
    DiscoveryShell(
        state = navigationState,
        onSelectTab = navigationViewModel::selectTab
    ) {
        CompositionLocalProvider(
            LocalViewModelStoreOwner provides navigationViewModel.ownerFor(destinationScopeKey)
        ) {
            saveableStateHolder.SaveableStateProvider(destinationScopeKey) {
                when (val current = destination) {
                    DiscoveryDestination.Home -> HomeRoute(
                        onOpenLibrary = { library ->
                            navigationViewModel.openInTab(
                                PrimaryDestination.Library,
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
                        onPlay = { itemId, title ->
                            navigationViewModel.navigate(
                                DiscoveryDestination.Playback(itemId, title)
                            )
                        },
                        onSearch = {
                            navigationViewModel.selectTab(PrimaryDestination.Search)
                        },
                        onOpenDownloads = {
                            navigationViewModel.navigate(DiscoveryDestination.Downloads)
                        },
                        onOpenParties = {
                            navigationViewModel.navigate(DiscoveryDestination.Parties)
                        },
                        onOpenParty = { partyId ->
                            navigationViewModel.navigate(DiscoveryDestination.PartyLobby(partyId))
                        },
                        onOpenFavorites = {
                            navigationViewModel.navigate(DiscoveryDestination.Favorites)
                        },
                        onOpenCollections = {
                            navigationViewModel.navigate(DiscoveryDestination.Collections)
                        },
                        onOpenSmartPlaylists = {
                            navigationViewModel.navigate(DiscoveryDestination.SmartPlaylists)
                        },
                        onOpenGenres = {
                            navigationViewModel.navigate(DiscoveryDestination.Genres)
                        },
                        onOpenPeople = {
                            navigationViewModel.navigate(DiscoveryDestination.People)
                        },
                        onOpenAccount = {
                            navigationViewModel.navigate(DiscoveryDestination.Account)
                        },
                        maintenanceNotice = maintenanceNotice,
                        onDismissMaintenanceNotice = onDismissMaintenanceNotice,
                        reselectToken = navigationState.reselectTokenFor(PrimaryDestination.Home),
                        viewModel = sharedHomeViewModel
                    )
                    DiscoveryDestination.Library -> LibraryRoute(
                        viewModel = sharedHomeViewModel,
                        onOpenLibrary = { library ->
                            navigationViewModel.navigate(
                                DiscoveryDestination.Browse(
                                    libraryId = library.id,
                                    libraryName = library.name,
                                    libraryType = library.type
                                )
                            )
                        },
                        onOpenFavorites = {
                            navigationViewModel.navigate(DiscoveryDestination.Favorites)
                        },
                        onOpenCollections = {
                            navigationViewModel.navigate(DiscoveryDestination.Collections)
                        },
                        onOpenSmartPlaylists = {
                            navigationViewModel.navigate(DiscoveryDestination.SmartPlaylists)
                        },
                        onOpenGenres = {
                            navigationViewModel.navigate(DiscoveryDestination.Genres)
                        },
                        onOpenPeople = {
                            navigationViewModel.navigate(DiscoveryDestination.People)
                        },
                        onOpenParties = {
                            navigationViewModel.navigate(DiscoveryDestination.Parties)
                        },
                        reselectToken = navigationState.reselectTokenFor(PrimaryDestination.Library)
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
                            navigationViewModel.navigate(
                                DiscoveryDestination.Playback(itemId, title)
                            )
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
                        },
                        onOpenParty = { partyId ->
                            navigationViewModel.navigate(DiscoveryDestination.PartyLobby(partyId))
                        },
                        onAddToCollection = { itemId, title ->
                            navigationViewModel.navigate(
                                DiscoveryDestination.AddToCollection(
                                    kind = CollectionPickerTargetKind.Item,
                                    targetId = itemId,
                                    title = title
                                )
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
                        onBack = null,
                        onPlayLocal = { itemId, title ->
                            navigationViewModel.navigate(
                                DiscoveryDestination.Playback(itemId, title)
                            )
                        },
                        reselectToken = navigationState.reselectTokenFor(
                            PrimaryDestination.Downloads
                        )
                    )
                    is DiscoveryDestination.ShowDetail -> ShowDetailRoute(
                        showId = current.showId,
                        onBack = { navigationViewModel.back() },
                        onOpenSeason = { seasonId ->
                            navigationViewModel.navigate(
                                DiscoveryDestination.SeasonDetail(seasonId)
                            )
                        },
                        onAddToCollection = { showId, title ->
                            navigationViewModel.navigate(
                                DiscoveryDestination.AddToCollection(
                                    kind = CollectionPickerTargetKind.Show,
                                    targetId = showId,
                                    title = title
                                )
                            )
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
                        },
                        onGoHome = { navigationViewModel.goHome() },
                        onOpenDetails = { itemId ->
                            navigationViewModel.goToItemDetail(itemId)
                        }
                    )
                    is DiscoveryDestination.SubtitleManagement -> SubtitleManagementRoute(
                        itemId = current.itemId,
                        title = current.title,
                        onBack = { navigationViewModel.back() }
                    )
                    DiscoveryDestination.Search -> SearchRoute(
                        onBack = null,
                        onOpenItem = { itemId ->
                            navigationViewModel.navigate(DiscoveryDestination.ItemDetail(itemId))
                        },
                        onOpenShow = { showId ->
                            navigationViewModel.navigate(DiscoveryDestination.ShowDetail(showId))
                        },
                        onOpenPerson = { personId, personName ->
                            navigationViewModel.navigate(
                                DiscoveryDestination.PersonDetail(personId, personName)
                            )
                        },
                        reselectToken = navigationState.reselectTokenFor(
                            PrimaryDestination.Search
                        )
                    )
                    DiscoveryDestination.Parties -> PartiesRoute(
                        onBack = { navigationViewModel.back() },
                        onOpenParty = { partyId ->
                            navigationViewModel.navigate(DiscoveryDestination.PartyLobby(partyId))
                        }
                    )
                    is DiscoveryDestination.PartyLobby -> PartyLobbyRoute(
                        partyId = current.partyId,
                        onBack = { navigationViewModel.back() },
                        onWatchLive = { partyId ->
                            navigationViewModel.navigate(DiscoveryDestination.PartyLive(partyId))
                        },
                        onOpenItem = { itemId ->
                            navigationViewModel.navigate(DiscoveryDestination.ItemDetail(itemId))
                        }
                    )
                    is DiscoveryDestination.PartyLive -> PartyLiveRoute(
                        partyId = current.partyId,
                        onBack = { navigationViewModel.back() }
                    )
                    DiscoveryDestination.Favorites -> FavoritesRoute(
                        onBack = { navigationViewModel.back() },
                        onOpenItem = { itemId ->
                            navigationViewModel.navigate(DiscoveryDestination.ItemDetail(itemId))
                        }
                    )
                    DiscoveryDestination.Collections -> CollectionsRoute(
                        onBack = { navigationViewModel.back() },
                        onOpenCollection = { collectionId, name ->
                            navigationViewModel.navigate(
                                DiscoveryDestination.CollectionDetail(collectionId, name)
                            )
                        }
                    )
                    is DiscoveryDestination.CollectionDetail -> CollectionDetailRoute(
                        collectionId = current.collectionId,
                        name = current.name,
                        onBack = { navigationViewModel.back() },
                        onOpenItem = { itemId ->
                            navigationViewModel.navigate(DiscoveryDestination.ItemDetail(itemId))
                        },
                        onOpenShow = { showId ->
                            navigationViewModel.navigate(DiscoveryDestination.ShowDetail(showId))
                        }
                    )
                    is DiscoveryDestination.AddToCollection -> AddToCollectionRoute(
                        targetKind = when (current.kind) {
                            CollectionPickerTargetKind.Item -> CollectionTargetKind.Item
                            CollectionPickerTargetKind.Show -> CollectionTargetKind.Show
                        },
                        targetId = current.targetId,
                        targetTitle = current.title,
                        onBack = { navigationViewModel.back() }
                    )
                    DiscoveryDestination.SmartPlaylists -> SmartPlaylistsRoute(
                        onBack = { navigationViewModel.back() },
                        onCreate = {
                            navigationViewModel.navigate(
                                DiscoveryDestination.SmartPlaylistEditor(null, null)
                            )
                        },
                        onOpenPlaylist = { playlistId, name ->
                            navigationViewModel.navigate(
                                DiscoveryDestination.SmartPlaylistDetail(playlistId, name)
                            )
                        },
                        onEditPlaylist = { playlistId, name ->
                            navigationViewModel.navigate(
                                DiscoveryDestination.SmartPlaylistEditor(playlistId, name)
                            )
                        }
                    )
                    is DiscoveryDestination.SmartPlaylistDetail -> SmartPlaylistDetailRoute(
                        playlistId = current.playlistId,
                        name = current.name,
                        onBack = { navigationViewModel.back() },
                        onEdit = { playlistId, name ->
                            navigationViewModel.navigate(
                                DiscoveryDestination.SmartPlaylistEditor(playlistId, name)
                            )
                        },
                        onOpenItem = { itemId ->
                            navigationViewModel.navigate(DiscoveryDestination.ItemDetail(itemId))
                        },
                        onOpenShow = { showId ->
                            navigationViewModel.navigate(DiscoveryDestination.ShowDetail(showId))
                        }
                    )
                    is DiscoveryDestination.SmartPlaylistEditor -> SmartPlaylistEditorRoute(
                        playlistId = current.playlistId,
                        name = current.name,
                        onBack = { navigationViewModel.back() },
                        onSaved = { navigationViewModel.back() }
                    )
                    DiscoveryDestination.Genres -> GenresRoute(
                        onBack = { navigationViewModel.back() },
                        onOpenGenre = { genreId, name ->
                            navigationViewModel.navigate(
                                DiscoveryDestination.GenreDetail(genreId, name)
                            )
                        }
                    )
                    is DiscoveryDestination.GenreDetail -> GenreDetailRoute(
                        genreId = current.genreId,
                        name = current.name,
                        onBack = { navigationViewModel.back() },
                        onOpenItem = { itemId ->
                            navigationViewModel.navigate(DiscoveryDestination.ItemDetail(itemId))
                        },
                        onOpenShow = { showId ->
                            navigationViewModel.navigate(DiscoveryDestination.ShowDetail(showId))
                        }
                    )
                    DiscoveryDestination.People -> PeopleRoute(
                        onBack = { navigationViewModel.back() },
                        onOpenPerson = { personId, name ->
                            navigationViewModel.navigate(
                                DiscoveryDestination.PersonDetail(personId, name)
                            )
                        }
                    )
                    is DiscoveryDestination.PersonDetail -> PersonDetailRoute(
                        personId = current.personId,
                        name = current.name,
                        onBack = { navigationViewModel.back() },
                        onOpenItem = { itemId ->
                            navigationViewModel.navigate(DiscoveryDestination.ItemDetail(itemId))
                        },
                        onOpenShow = { showId ->
                            navigationViewModel.navigate(DiscoveryDestination.ShowDetail(showId))
                        }
                    )
                    DiscoveryDestination.Account -> AccountRoute(
                        onBack = null,
                        onSignOut = onSignOut,
                        onReplayTour = onReplayTour,
                        onOpenPreferences = {
                            navigationViewModel.navigate(DiscoveryDestination.Preferences)
                        },
                        reselectToken = navigationState.reselectTokenFor(
                            PrimaryDestination.Account
                        )
                    )
                    DiscoveryDestination.Preferences -> PreferencesRoute(
                        onBack = { navigationViewModel.back() }
                    )
                }
            }
        }
    }
}
