package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

internal class PlaybackExtrasActions(
    val onOpenSettings: () -> Unit,
    val onCloseSettings: () -> Unit,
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
    showSettings: Boolean,
    actions: PlaybackExtrasActions,
    modifier: Modifier = Modifier
) {
    val extras = state.extras
    if (!extras.available) return
    val active = state.phase == PlaybackUiPhase.Ready ||
        state.phase == PlaybackUiPhase.Buffering
    if (active) {
        extras.activeSkipMarker?.let { marker ->
            PlaybackSkipPrompt(marker = marker, onSkip = actions.onSkipMarker)
        }
        val chapters = (extras.chapters as? PlaybackChaptersUi.Loaded)?.chapters.orEmpty()
        if (chapters.isNotEmpty()) {
            PlaybackChapterControls(
                chapters = chapters,
                currentIndex = extras.currentChapterIndex,
                onPrevious = actions.onPreviousChapter,
                onNext = actions.onNextChapter,
                onOpenChapters = actions.onOpenSettings
            )
        }
        if (!showSettings) {
            val description = stringResource(R.string.playback_settingsOpenDescription)
            MarinerSecondaryButton(
                text = stringResource(R.string.playback_settingsTitle),
                onClick = actions.onOpenSettings,
                modifier = modifier
                    .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.xs)
                    .semantics { contentDescription = description }
            )
        }
    }
    if (showSettings) {
        val displayTitle = state.title.trim().ifEmpty {
            stringResource(R.string.detail_untitled)
        }
        PlaybackSettingsPanel(
            extras = extras,
            itemTitle = displayTitle,
            controlsEnabled = active,
            onClose = actions.onCloseSettings,
            onSelectSubtitle = actions.onSelectSubtitle,
            onReloadSubtitles = actions.onReloadSubtitles,
            onManageSubtitles = actions.onManageSubtitles,
            onSeekChapter = actions.onSeekChapter,
            modifier = modifier
        )
    }
}
