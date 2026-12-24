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
import blue.mariner.mariner.tv.account.TvAccountRoute
import blue.mariner.mariner.tv.browse.TvBrowseRoute
import blue.mariner.mariner.tv.components.TvSignedInNoticeBanner
import blue.mariner.mariner.tv.discovery.TvItemDetailRoute
import blue.mariner.mariner.tv.discovery.TvSearchRoute
import blue.mariner.mariner.tv.discovery.TvSeasonDetailRoute
import blue.mariner.mariner.tv.discovery.TvShowDetailRoute
import blue.mariner.mariner.tv.home.TvHomeRoute
import blue.mariner.mariner.tv.playback.TvPlaybackRoute

/** Hosts the signed-in TV rail shell with retained per-destination stores. */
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
    val destinationScopeKey = navigationState.currentScopeKey
    val saveableStateHolder = rememberSaveableStateHolder()
    val focusState = remember { TvNavigationFocusState() }
    val trackedKeys = remember { mutableSetOf<String>() }
    var handledEpoch by remember { mutableLongStateOf(navigationState.sessionEpoch) }
    val destinationKeys = navigationState.allDestinationKeys
    val navigateBack: () -> Unit = {
        val currentState = navigationViewModel.uiState.value
        val previousDestination = currentState.backStack.getOrNull(
            currentState.backStack.lastIndex - 1
        )
        val railOwnsDeliberateFocus =
            focusState.railOwnsDeliberateFocus(currentState.selected)
        if (
            shouldRestoreContentFocusOnBack(
                previousDestination = previousDestination,
                selected = currentState.selected,
                railOwnsDeliberateFocus = railOwnsDeliberateFocus
            )
        ) {
            focusState.expectContentFocusOnReturn()
        }
        navigationViewModel.back()
    }
    SideEffect {
        if (handledEpoch != navigationState.sessionEpoch) {
            trackedKeys.forEach(saveableStateHolder::removeState)
            trackedKeys.clear()
            handledEpoch = navigationState.sessionEpoch
            focusState.clearDeliberateFocus()
            focusState.clearPendingContentRestore()
        } else {
            (trackedKeys - destinationKeys).forEach(saveableStateHolder::removeState)
        }
        navigationViewModel.retainDestinations(destinationKeys)
        trackedKeys.clear()
        trackedKeys.addAll(destinationKeys)
    }
    BackHandler(
        enabled = navigationState.canGoBack && destination !is TvDestination.Playback
    ) {
        navigateBack()
    }
    TvSignedInShellFrame(
        noticeMessage = noticeMessage,
        onDismissNotice = onDismissNotice
    ) {
        TvNavigationShell(
            selected = navigationState.selected,
            showRail = navigationState.showRail,
            onSelectTab = navigationViewModel::selectTab,
            focusState = focusState,
            bleedContent = destination == TvDestination.Home
        ) {
            CompositionLocalProvider(
                LocalViewModelStoreOwner provides
                    navigationViewModel.ownerFor(destinationScopeKey)
            ) {
                saveableStateHolder.SaveableStateProvider(destinationScopeKey) {
                    when (val current = destination) {
                        TvDestination.Home -> TvHomeRoute(
                            onOpenItem = { itemId ->
                                navigationViewModel.navigate(TvDestination.ItemDetail(itemId))
                            },
                            onOpenShow = { showId ->
                                navigationViewModel.navigate(TvDestination.ShowDetail(showId))
                            },
                            onPlay = { itemId, title ->
                                navigationViewModel.navigate(
                                    TvDestination.Playback(itemId, title)
                                )
                            }
                        )
                        TvDestination.Browse -> TvBrowseRoute(
                            onBack = navigateBack,
                            onOpenItem = { itemId ->
                                navigationViewModel.navigate(TvDestination.ItemDetail(itemId))
                            },
                            onOpenShow = { showId ->
                                navigationViewModel.navigate(TvDestination.ShowDetail(showId))
                            }
                        )
                        is TvDestination.ItemDetail -> TvItemDetailRoute(
                            itemId = current.itemId,
                            onBack = navigateBack,
                            onPlay = { itemId, title ->
                                navigationViewModel.navigate(TvDestination.Playback(itemId, title))
                            }
                        )
                        is TvDestination.ShowDetail -> TvShowDetailRoute(
                            showId = current.showId,
                            onBack = navigateBack,
                            onOpenSeason = { seasonId ->
                                navigationViewModel.navigate(TvDestination.SeasonDetail(seasonId))
                            }
                        )
                        is TvDestination.SeasonDetail -> TvSeasonDetailRoute(
                            seasonId = current.seasonId,
                            onBack = navigateBack,
                            onOpenEpisode = { itemId ->
                                navigationViewModel.navigate(TvDestination.ItemDetail(itemId))
                            }
                        )
                        TvDestination.Search -> TvSearchRoute(
                            onBack = navigateBack,
                            onOpenItem = { itemId ->
                                navigationViewModel.navigate(TvDestination.ItemDetail(itemId))
                            },
                            onOpenShow = { showId ->
                                navigationViewModel.navigate(TvDestination.ShowDetail(showId))
                            }
                        )
                        TvDestination.Account -> TvAccountRoute(
                            profile = profile,
                            onSignOut = onSignOut,
                            onBack = navigateBack
                        )
                        is TvDestination.Playback -> TvPlaybackRoute(
                            itemId = current.itemId,
                            title = current.title,
                            onBack = navigateBack
                        )
                    }
                }
            }
        }
    }
}

/**
 * Back to content restores the previous route's saved focus unless the viewer
 * deliberately parked focus on the rail. Nested detail routes restore their own
 * stable season or episode identity on any owning tab; Home still restores
 * only when returning to the Home tab.
 */
internal fun shouldRestoreContentFocusOnBack(
    previousDestination: TvDestination?,
    selected: TvPrimaryDestination,
    railOwnsDeliberateFocus: Boolean
): Boolean {
    if (previousDestination == null || railOwnsDeliberateFocus) return false
    return when (previousDestination) {
        TvDestination.Home -> selected == TvPrimaryDestination.Home
        is TvDestination.ItemDetail,
        is TvDestination.ShowDetail,
        is TvDestination.SeasonDetail -> true
        TvDestination.Browse,
        TvDestination.Search,
        TvDestination.Account,
        is TvDestination.Playback -> false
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
