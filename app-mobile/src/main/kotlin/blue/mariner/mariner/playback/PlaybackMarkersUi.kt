package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.Arrangement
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
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.PlaybackMarkerKind

@Composable
internal fun PlaybackSkipPrompt(
    marker: PlaybackSkipUi,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = skipLabel(marker.kind) ?: return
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
