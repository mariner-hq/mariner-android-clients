package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.playbackMediaColors
import blue.mariner.mariner.core.playback.PlaybackMarkerKind

@Composable
internal fun PlaybackSkipPrompt(
    marker: PlaybackSkipUi,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = skipLabel(marker.kind) ?: return
    val displayText = marker.title?.trim()?.takeIf { it.isNotEmpty() } ?: label
    val media = playbackMediaColors()
    Surface(
        modifier = modifier
            .padding(horizontal = MarinerSpacing.xs)
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(50),
        color = media.scrim.copy(alpha = 0.8f)
    ) {
        Row(
            modifier = Modifier.padding(start = MarinerSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = displayText,
                modifier = Modifier.weight(1f, fill = false),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge,
                color = media.content
            )
            PlaybackSkipAction(marker, onSkip)
        }
    }
}

@Composable
internal fun PlaybackSkipAction(
    marker: PlaybackSkipUi,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = skipLabel(marker.kind) ?: return
    val displayText = marker.title?.trim()?.takeIf { it.isNotEmpty() } ?: label
    val description = stringResource(R.string.playback_skipDescription, displayText)
    MarinerPrimaryButton(
        text = stringResource(R.string.playback_skipAction),
        onClick = onSkip,
        modifier = modifier.semantics { contentDescription = description }
    )
}

@Composable
private fun skipLabel(kind: PlaybackMarkerKind): String? = when (kind) {
    PlaybackMarkerKind.Intro -> stringResource(R.string.playback_skipIntro)
    PlaybackMarkerKind.Credits -> stringResource(R.string.playback_skipCredits)
    PlaybackMarkerKind.Chapter -> null
}
