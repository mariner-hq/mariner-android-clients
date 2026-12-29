package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.playbackMediaColors
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason

/** Compact in-player notice shown only while adaptive fallback is active. */
@Composable
internal fun PlaybackFallbackNotice(state: PlaybackUiState, modifier: Modifier = Modifier) {
    if (!state.isFallback) return
    val media = playbackMediaColors()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.xs)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        Text(
            text = stringResource(R.string.playback_fallbackTitle),
            style = MaterialTheme.typography.titleMedium,
            color = media.content
        )
        Text(
            text = stringResource(R.string.playback_fallbackMessage),
            style = MaterialTheme.typography.bodySmall,
            color = media.mutedContent
        )
    }
}

/** Technical playback mode details shown inside player settings. */
@Composable
internal fun PlaybackModeDetails(state: PlaybackUiState, modifier: Modifier = Modifier) {
    val mode = state.mode ?: return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = stringResource(R.string.playback_modeLabel),
                style = MaterialTheme.typography.labelMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
            Text(
                text = stringResource(modeLabelResource(mode)),
                style = MaterialTheme.typography.labelLarge,
                color = MarinerPalette.OnSurface
            )
        }
        if (isToneMappedFallback(state)) {
            Text(
                text = stringResource(R.string.playback_hdrToneMapped),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        if (state.isFallback) {
            Column(
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
            ) {
                Text(
                    text = stringResource(R.string.playback_fallbackTitle),
                    style = MaterialTheme.typography.titleMedium,
                    color = MarinerPalette.OnSurface
                )
                Text(
                    text = stringResource(R.string.playback_fallbackMessage),
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        } else if (state.isLocal) {
            Text(
                text = stringResource(R.string.playback_localSource),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        } else {
            state.reason?.let { reason ->
                Text(
                    text = stringResource(reasonMessageResource(reason)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
    }
}

internal fun isToneMappedFallback(state: PlaybackUiState): Boolean {
    if (!state.hdrRequested) return false
    val delivered = state.deliveredMode?.trim()?.lowercase() ?: return false
    return delivered == "sdr_tone_mapped" || delivered == "sdr"
}

private fun modeLabelResource(mode: PlaybackMode): Int = when (mode) {
    PlaybackMode.Direct -> R.string.playback_modeDirect
    PlaybackMode.Hls -> R.string.playback_modeAdaptive
}

private fun reasonMessageResource(reason: PlaybackReason): Int = when (reason) {
    PlaybackReason.DirectSupported -> R.string.playback_reasonDirectSupported
    PlaybackReason.ProbeUnavailable -> R.string.playback_reasonProbeUnavailable
    PlaybackReason.ProbePending -> R.string.playback_reasonProbePending
    PlaybackReason.ProbeFailed -> R.string.playback_reasonProbeFailed
    PlaybackReason.ProbeIncomplete -> R.string.playback_reasonProbeIncomplete
    PlaybackReason.ContainerUnsupported -> R.string.playback_reasonContainerUnsupported
    PlaybackReason.VideoCodecUnsupported -> R.string.playback_reasonVideoCodecUnsupported
    PlaybackReason.AudioCodecUnsupported -> R.string.playback_reasonAudioCodecUnsupported
    PlaybackReason.HighBitDepth -> R.string.playback_reasonHighBitDepth
    PlaybackReason.HdrUnsupported -> R.string.playback_reasonHdrUnsupported
    PlaybackReason.PlaybackError -> R.string.playback_fallbackMessage
}
