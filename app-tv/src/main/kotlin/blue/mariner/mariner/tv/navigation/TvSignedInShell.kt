package blue.mariner.mariner.tv.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.TvSignedInProfile
import blue.mariner.mariner.tv.account.TvAccountScreen
import blue.mariner.mariner.tv.browse.TvBrowseRoute
import blue.mariner.mariner.tv.components.TvSignedInNoticeBanner
import blue.mariner.mariner.tv.discovery.TvItemDetailRoute
import blue.mariner.mariner.tv.discovery.TvSearchRoute
import blue.mariner.mariner.tv.discovery.TvSeasonDetailRoute
import blue.mariner.mariner.tv.discovery.TvShowDetailRoute
import blue.mariner.mariner.tv.home.TvHomeRoute
import blue.mariner.mariner.tv.playback.TvPlaybackRoute

/** Hosts the signed-in TV navigation stack with retained per-destination stores. */
@Composable
fun TvSignedInShell(
    profile: TvSignedInProfile,
    noticeMessage: String?,
    onDismissNotice: () -> Unit,
    onSignOut: () -> Unit,
    navigationViewModel: TvNavigationViewModel = hiltViewModel()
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
    BackHandler(
        enabled = navigationState.canGoBack && destination !is TvDestination.Playback
    ) {
        navigationViewModel.back()
    }
    TvSignedInShellFrame(
        noticeMessage = noticeMessage,
        onDismissNotice = onDismissNotice
    ) {
        CompositionLocalProvider(
            LocalViewModelStoreOwner provides navigationViewModel.ownerFor(destination.key)
        ) {
            saveableStateHolder.SaveableStateProvider(destination.key) {
                when (val current = destination) {
                    TvDestination.Home -> TvHomeRoute(
                        onOpenBrowse = { navigationViewModel.navigate(TvDestination.Browse) },
                        onOpenSearch = { navigationViewModel.navigate(TvDestination.Search) },
                        onOpenAccount = { navigationViewModel.navigate(TvDestination.Account) },
                        onOpenItem = { itemId ->
                            navigationViewModel.navigate(TvDestination.ItemDetail(itemId))
                        },
                        onOpenShow = { showId ->
                            navigationViewModel.navigate(TvDestination.ShowDetail(showId))
                        }
                    )
                    TvDestination.Browse -> TvBrowseRoute(
                        onBack = { navigationViewModel.back() },
                        onOpenItem = { itemId ->
                            navigationViewModel.navigate(TvDestination.ItemDetail(itemId))
                        },
                        onOpenShow = { showId ->
                            navigationViewModel.navigate(TvDestination.ShowDetail(showId))
                        }
                    )
                    is TvDestination.ItemDetail -> TvItemDetailRoute(
                        itemId = current.itemId,
                        onBack = { navigationViewModel.back() },
                        onPlay = { itemId, title ->
                            navigationViewModel.navigate(TvDestination.Playback(itemId, title))
                        }
                    )
                    is TvDestination.ShowDetail -> TvShowDetailRoute(
                        showId = current.showId,
                        onBack = { navigationViewModel.back() },
                        onOpenSeason = { seasonId ->
                            navigationViewModel.navigate(TvDestination.SeasonDetail(seasonId))
                        }
                    )
                    is TvDestination.SeasonDetail -> TvSeasonDetailRoute(
                        seasonId = current.seasonId,
                        onBack = { navigationViewModel.back() },
                        onOpenEpisode = { itemId ->
                            navigationViewModel.navigate(TvDestination.ItemDetail(itemId))
                        }
                    )
                    TvDestination.Search -> TvSearchRoute(
                        onBack = { navigationViewModel.back() },
                        onOpenItem = { itemId ->
                            navigationViewModel.navigate(TvDestination.ItemDetail(itemId))
                        },
                        onOpenShow = { showId ->
                            navigationViewModel.navigate(TvDestination.ShowDetail(showId))
                        }
                    )
                    TvDestination.Account -> TvAccountScreen(
                        profile = profile,
                        onSignOut = onSignOut,
                        onBack = { navigationViewModel.back() }
                    )
                    is TvDestination.Playback -> TvPlaybackRoute(
                        itemId = current.itemId,
                        title = current.title,
                        onBack = { navigationViewModel.back() }
                    )
                }
            }
        }
    }
}

/** Shell frame that renders the global signed-in notice above destination content. */
@Composable
internal fun TvSignedInShellFrame(
    noticeMessage: String?,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(modifier = modifier.fillMaxSize()) {
        noticeMessage?.let { message ->
            TvSignedInNoticeBanner(
                message = message,
                onDismiss = onDismissNotice,
                modifier = Modifier.padding(
                    horizontal = MarinerSpacing.lg,
                    vertical = MarinerSpacing.sm
                )
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            content()
        }
    }
}
