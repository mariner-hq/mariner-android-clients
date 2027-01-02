package blue.mariner.mariner.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import blue.mariner.mariner.core.playback.MusicQueue
import blue.mariner.mariner.playback.MiniPlayerRoute
import blue.mariner.mariner.playback.MusicQueueRoute
import blue.mariner.mariner.playback.PlaybackRoute

// Subtitle management can cover a retained player while tabs are available. Starting
// another video or entering a party must also retire that covered playback route.
internal fun DiscoveryNavigationState.exclusivePlayback(): DiscoveryNavigationState {
    val visible = current
    if (!visible.hidesPrimaryNavigation()) return this
    val stacks = tabStacks.mapValues { (tab, stack) ->
        stack.filterIndexed { index, destination ->
            destination !is DiscoveryDestination.Playback ||
                (tab == selected && index == stack.lastIndex)
        }
    }
    return copy(minimized = null, tabStacks = stacks)
}

internal fun MusicQueue.destination(play: Boolean = true) =
    DiscoveryDestination.Playback(current.id, current.title, this, play)

internal fun DiscoveryNavigationViewModel.changeTrack(
    player: DiscoveryDestination.Playback,
    next: MusicQueue,
    play: Boolean
) {
    // A delayed end from an old occurrence must never replace a newer choice or undo Back.
    if (uiState.value.current === player && player.musicQueue?.tracks === next.tracks) {
        replaceCurrent(next.destination(play))
    }
}

@Composable
internal fun DiscoveryNavigationViewModel.PlaybackDestination(
    player: DiscoveryDestination.Playback
) {
    if (player.musicQueue != null) {
        MusicQueueRoute(
            queue = player.musicQueue,
            startPlaying = player.startPlaying,
            onChange = { next, play -> changeTrack(player, next, play) },
            onBack = { if (uiState.value.current === player) back() }
        )
        return
    }
    PlaybackRoute(
        itemId = player.itemId,
        title = player.title,
        onMinimize = { minimize(player) },
        onBack = { back() },
        onManageSubtitles = { id, title ->
            navigate(DiscoveryDestination.SubtitleManagement(id, title))
        },
        onPlayNext = { id, title -> replaceCurrent(DiscoveryDestination.Playback(id, title)) },
        onGoHome = ::goHome,
        onOpenDetails = ::goToItemDetail
    )
}

@Composable
internal fun DiscoveryNavigationViewModel.MinimizedDestination(
    player: DiscoveryDestination.Playback
) {
    val owner = ownerFor(player.key)
    key(owner) {
        MiniPlayerRoute(
            viewModel = hiltViewModel(viewModelStoreOwner = owner),
            onRestore = { restore(player) },
            onClose = { closeMini(player) }
        )
    }
}
