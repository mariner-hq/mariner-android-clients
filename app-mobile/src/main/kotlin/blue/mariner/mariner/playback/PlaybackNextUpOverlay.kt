package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaybackNextUpCard(
    nextUp: PlaybackNextUpUi,
    onPlayNext: (PlaybackNextUpUi) -> Unit,
    onReplay: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    remainingSeconds: Int? = null,
    onDismiss: () -> Unit = {}
) {
    val title = nextUp.title?.trim()?.takeIf { it.isNotEmpty() }
        ?: stringResource(R.string.playback_nextUpUntitled)
    val playDescription = stringResource(R.string.playback_nextUpPlayDescription, title)
    val contextParts = buildList {
        nextUp.episodeNumber?.let { add(stringResource(R.string.detail_episodeNumber, it)) }
        nextUp.runtimeMinutes?.let { add(stringResource(R.string.detail_runtimeMinutes, it)) }
    }
    val metadata = if (contextParts.isEmpty()) {
        stringResource(R.string.playback_nextUpMetadata)
    } else {
        contextParts.joinToString(separator = stringResource(R.string.common_listSeparator))
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(MarinerRadius.medium),
        color = MarinerPalette.SurfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            if (nextUp.hasArtwork) {
                val artworkDescription = stringResource(
                    R.string.playback_nextUpArtworkDescription,
                    title
                )
                Surface(
                    modifier = Modifier
                        .width(MarinerSpacing.minTouchTarget * 4)
                        .aspectRatio(16f / 9f),
                    shape = RoundedCornerShape(MarinerRadius.small),
                    color = MarinerPalette.MaritimeInner
                ) {
                    MarinerRemoteImage(
                        path = nextUp.artworkPath,
                        contentDescription = artworkDescription,
                        rendition = MarinerImageRendition.Backdrop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Text(
                text = stringResource(R.string.playback_nextUpTitle),
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurfaceVariant,
                modifier = Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                }
            )
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = MarinerPalette.OnSurface
            )
            Text(
                text = metadata,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant,
                modifier = Modifier.padding(bottom = MarinerSpacing.sm)
            )
            remainingSeconds?.let { seconds ->
                val countdownText = stringResource(R.string.playback_nextUpCountdown, seconds)
                Text(
                    text = countdownText,
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.PortLightForeground,
                    modifier = Modifier.semantics {
                        stateDescription = countdownText
                    }
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                MarinerPrimaryButton(
                    text = stringResource(R.string.playback_nextUpPlay),
                    onClick = { onPlayNext(nextUp) },
                    modifier = Modifier.semantics { contentDescription = playDescription }
                )
                MarinerSecondaryButton(
                    text = stringResource(R.string.playback_nextUpStay),
                    onClick = onDismiss
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                TextButton(
                    onClick = onReplay,
                    modifier = Modifier.heightIn(min = MarinerSpacing.minTouchTarget)
                ) {
                    Text(stringResource(R.string.playback_replay), color = MarinerPalette.OnSurface)
                }
                TextButton(
                    onClick = onClose,
                    modifier = Modifier.heightIn(min = MarinerSpacing.minTouchTarget)
                ) {
                    Text(stringResource(R.string.playback_close), color = MarinerPalette.OnSurface)
                }
            }
        }
    }
}
