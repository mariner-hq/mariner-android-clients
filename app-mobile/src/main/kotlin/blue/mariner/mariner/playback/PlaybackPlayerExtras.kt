package blue.mariner.mariner.playback

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

internal class PlaybackExtrasActions(
    val onOpenSettings: () -> Unit,
    val onSelectSubtitle: (String?) -> Unit,
    val onReloadSubtitles: () -> Unit,
    val onManageSubtitles: () -> Unit,
    val onSkipMarker: () -> Unit,
    val onPreviousChapter: () -> Unit,
    val onNextChapter: () -> Unit,
    val onSeekChapter: (Int) -> Unit
)

@Composable
internal fun PlaybackPlayerExtras(
    state: PlaybackUiState,
    actions: PlaybackExtrasActions,
    modifier: Modifier = Modifier
) {
    val extras = state.extras
    if (!extras.available) return
    val active = state.phase == PlaybackUiPhase.Ready ||
        state.phase == PlaybackUiPhase.Buffering
    if (!active) return
    extras.activeSkipMarker?.let { marker ->
        PlaybackSkipPrompt(marker = marker, onSkip = actions.onSkipMarker, modifier = modifier)
    }
}
