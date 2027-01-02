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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.TvSignedInProfile
import blue.mariner.mariner.tv.account.TvAccountRoute
import blue.mariner.mariner.tv.browse.TvBrowseRoute
import blue.mariner.mariner.tv.components.TvSignedInNoticeBanner
import blue.mariner.mariner.tv.discovery.LocalTvOpenPerson
import blue.mariner.mariner.tv.discovery.TvItemDetailRoute
import blue.mariner.mariner.tv.discovery.TvPersonDetailRoute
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
    // Drop queued focus work and saved content together, even when Home stays visible.
    key(navigationState.sessionEpoch) {
        SignedInDestinations(
            profile,
            noticeMessage,
            onDismissNotice,
            onSignOut,
            navigationViewModel,
            navigationState
        )
    }
}

@Composable
private fun SignedInDestinations(
    profile: TvSignedInProfile,
    noticeMessage: String?,
    onDismissNotice: () -> Unit,
    onSignOut: () -> Unit,
    navigationViewModel: TvNavigationViewModel,
    navigationState: TvNavigationState
) {
    val destination = navigationState.current
    val destinationScopeKey = navigationState.currentScopeKey
    val saveableStateHolder = rememberSaveableStateHolder()
    val focusState = remember { TvNavigationFocusState() }
    val trackedKeys = remember { mutableSetOf<String>() }
    val destinationKeys = remember(navigationState.tabStacks, navigationState.saveableKeys) {
        navigationState.allDestinationKeys.mapTo(mutableSetOf(), navigationState::saveableKey)
    }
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
            focusState.expectContentFocus()
        }
        navigationViewModel.back()
        if (previousDestination == null && railOwnsDeliberateFocus) {
            focusState.retainRailFocusOnBack(navigationViewModel.uiState.value.selected)
        }
    }
    SideEffect {
        (trackedKeys - destinationKeys).forEach(saveableStateHolder::removeState)
        trackedKeys.clear()
        trackedKeys.addAll(destinationKeys)
    }
    BackHandler(
        enabled = navigationState.canGoBack && destination !is TvDestination.Playback
    ) {
        navigateBack()
    }
    fun openDetail(detail: TvDestination) {
        // Disposing focused content can briefly move focus to the selected rail.
        if (!focusState.railOwnsDeliberateFocus(navigationState.selected)) {
            focusState.expectContentFocus()
        }
        navigationViewModel.navigate(detail)
    }
    val openItem: (String) -> Unit = { openDetail(TvDestination.ItemDetail(it)) }
    val openShow: (String) -> Unit = { openDetail(TvDestination.ShowDetail(it)) }
    val play: (String, String) -> Unit = { id, title ->
        navigationViewModel.navigate(TvDestination.Playback(id, title))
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
            contentFrame = destination.contentFrame
        ) {
            CompositionLocalProvider(
                LocalTvOpenPerson provides { id -> openDetail(TvDestination.PersonDetail(id)) },
                LocalViewModelStoreOwner provides
                    navigationViewModel.ownerFor(destinationScopeKey)
            ) {
                val contentKey = navigationState.saveableKey(destinationScopeKey)
                saveableStateHolder.SaveableStateProvider(contentKey) {
                    when (val current = destination) {
                        TvDestination.Home -> TvHomeRoute(
                            onOpenItem = openItem,
                            onOpenShow = openShow,
                            onPlay = play
                        )
                        TvDestination.Browse -> TvBrowseRoute(
                            onBack = navigateBack,
                            onOpenItem = openItem,
                            onOpenShow = openShow
                        )
                        is TvDestination.ItemDetail -> TvItemDetailRoute(
                            itemId = current.itemId,
                            onBack = navigateBack,
                            onPlay = play
                        )
                        is TvDestination.PersonDetail -> TvPersonDetailRoute(
                            personId = current.personId,
                            onBack = navigateBack,
                            onOpenItem = openItem,
                            onOpenShow = openShow
                        )
                        is TvDestination.ShowDetail -> TvShowDetailRoute(
                            showId = current.showId,
                            onBack = navigateBack,
                            onOpenSeason = { seasonId ->
                                openDetail(TvDestination.SeasonDetail(seasonId))
                            }
                        )
                        is TvDestination.SeasonDetail -> TvSeasonDetailRoute(
                            seasonId = current.seasonId,
                            onBack = navigateBack,
                            onOpenEpisode = openItem
                        )
                        TvDestination.Search -> TvSearchRoute(
                            onBack = navigateBack,
                            onOpenItem = openItem,
                            onOpenShow = openShow
                        )
                        TvDestination.Account -> TvAccountRoute(
                            profile = profile,
                            onSignOut = onSignOut,
                            onBack = navigateBack
                        )
                        is TvDestination.Playback -> TvPlaybackRoute(
                            itemId = current.itemId,
                            title = current.title,
                            onEpisode = { id, title ->
                                navigationViewModel.replacePlayback(
                                    current,
                                    TvDestination.Playback(id, title)
                                )
                            },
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
        is TvDestination.PersonDetail,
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
