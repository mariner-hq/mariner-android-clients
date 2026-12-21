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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaybackNextUpCard(
    nextUp: PlaybackNextUpUi,
    onPlayNext: (PlaybackNextUpUi) -> Unit,
    onReplay: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val title = nextUp.title?.trim()?.takeIf { it.isNotEmpty() }
        ?: stringResource(R.string.playback_nextUpUntitled)
    val playDescription = stringResource(R.string.playback_nextUpPlayDescription, title)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            Text(
                text = stringResource(R.string.playback_nextUpTitle),
                style = MaterialTheme.typography.titleLarge,
                color = MarinerPalette.OnSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.PortLight,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.playback_nextUpMetadata),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(
                    MarinerSpacing.sm,
                    Alignment.CenterHorizontally
                ),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                MarinerPrimaryButton(
                    text = stringResource(R.string.playback_nextUpPlay),
                    onClick = { onPlayNext(nextUp) },
                    modifier = Modifier.semantics { contentDescription = playDescription }
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.playback_replay),
                    onClick = onReplay
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.playback_close),
                    onClick = onClose
                )
            }
        }
    }
}
