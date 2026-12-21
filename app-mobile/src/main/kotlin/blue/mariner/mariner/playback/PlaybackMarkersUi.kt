package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.PlaybackMarkerKind

@Composable
internal fun PlaybackSkipPrompt(
    marker: PlaybackSkipUi,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = when (marker.kind) {
        PlaybackMarkerKind.Intro -> stringResource(R.string.playback_skipIntro)
        PlaybackMarkerKind.Credits -> stringResource(R.string.playback_skipCredits)
        PlaybackMarkerKind.Chapter -> return
    }
    val displayText = marker.title?.trim()?.takeIf { it.isNotEmpty() } ?: label
    val description = stringResource(R.string.playback_skipDescription, displayText)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.xs)
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainer
    ) {
        FlowRow(
            modifier = Modifier.padding(MarinerSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = displayText,
                style = MaterialTheme.typography.bodyLarge,
                color = MarinerPalette.OnSurface
            )
            MarinerPrimaryButton(
                text = stringResource(R.string.playback_skipAction),
                onClick = onSkip,
                modifier = Modifier.semantics { contentDescription = description }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaybackChapterControls(
    chapters: List<PlaybackChapterUi>,
    currentIndex: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenChapters: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (chapters.isEmpty()) return
    val current = chapters.getOrNull(currentIndex)
    val currentTitle = current?.let { chapter ->
        chapter.title?.trim()?.takeIf { it.isNotEmpty() }
            ?: stringResource(R.string.playback_chapterNumber, currentIndex + 1)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        if (currentTitle != null) {
            Text(
                text = stringResource(R.string.playback_chapterCurrent, currentTitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            MarinerSecondaryButton(
                text = stringResource(R.string.playback_chapterPrevious),
                onClick = onPrevious,
                enabled = currentIndex > 0
            )
            MarinerSecondaryButton(
                text = stringResource(R.string.playback_chapterNext),
                onClick = onNext,
                enabled = currentIndex < chapters.lastIndex
            )
            MarinerSecondaryButton(
                text = stringResource(R.string.playback_chaptersTitle),
                onClick = onOpenChapters
            )
        }
    }
}
