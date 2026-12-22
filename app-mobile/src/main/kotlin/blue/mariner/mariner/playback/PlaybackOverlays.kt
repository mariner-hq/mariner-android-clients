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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
internal fun PlaybackLoadingOverlay(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(contentDescription = stringResource(R.string.playback_loadingAccessibility))
        Text(
            text = stringResource(R.string.playback_loading),
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun PlaybackBufferingOverlay(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(MarinerSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = MarinerSpacing.md,
            alignment = Alignment.CenterVertically
        )
    ) {
        MarinerLoading(
            contentDescription = stringResource(R.string.playback_bufferingAccessibility)
        )
        Text(
            text = stringResource(R.string.playback_buffering),
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun PlaybackEndedOverlay(
    onReplay: () -> Unit,
    modifier: Modifier = Modifier,
    nextUp: PlaybackNextUpUi? = null,
    onPlayNext: (PlaybackNextUpUi) -> Unit = {},
    onClose: () -> Unit = {},
    nextUpRemainingSeconds: Int? = null,
    onDismissNextUp: () -> Unit = {}
) {
    if (nextUp != null) {
        PlaybackNextUpCard(
            nextUp = nextUp,
            onPlayNext = onPlayNext,
            onReplay = onReplay,
            onClose = onClose,
            modifier = modifier,
            remainingSeconds = nextUpRemainingSeconds,
            onDismiss = onDismissNextUp
        )
        return
    }
    Surface(
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            Text(
                text = stringResource(R.string.playback_ended),
                style = MaterialTheme.typography.titleLarge,
                color = MarinerPalette.OnSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = stringResource(R.string.playback_endedMessage),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant,
                textAlign = TextAlign.Center
            )
            MarinerPrimaryButton(
                text = stringResource(R.string.playback_replay),
                onClick = onReplay
            )
        }
    }
}

@Composable
internal fun PlaybackResumePromptOverlay(
    prompt: PlaybackResumePromptUi,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val title = stringResource(R.string.playback_resumePromptTitle)
    val position = formatPlaybackTime(prompt.positionMs)
    Surface(
        modifier = modifier.semantics {
            paneTitle = title
            liveRegion = LiveRegionMode.Polite
        },
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MarinerPalette.OnSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = stringResource(R.string.playback_resumePromptMessage, position),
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
                    text = stringResource(R.string.playback_resumePromptResume),
                    onClick = onResume
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.playback_resumePromptRestart),
                    onClick = onRestart
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = onClose
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaybackErrorOverlay(
    message: String,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            Text(
                text = stringResource(R.string.playback_errorTitle),
                style = MaterialTheme.typography.titleLarge,
                color = MarinerPalette.OnSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = message,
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
                    text = stringResource(R.string.playback_retry),
                    onClick = onRetry
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.playback_close),
                    onClick = onClose
                )
            }
        }
    }
}
