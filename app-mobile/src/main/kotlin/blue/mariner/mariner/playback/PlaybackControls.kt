package blue.mariner.mariner.playback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import java.util.Locale

@Composable
internal fun PlaybackControls(
    state: PlaybackUiState,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekPreview: (Long) -> Unit = {},
    onClearSeekPreview: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        val durationMs = state.durationMs
        val positionText = formatPlaybackTime(state.positionMs)
        if (durationMs > 0L) {
            val durationText = formatPlaybackTime(durationMs)
            val fraction = (state.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            val sliderState = rememberSliderState(
                value = fraction,
                steps = 0,
                trackRange = 0f..1f
            )
            LaunchedEffect(fraction) {
                if (!sliderState.isDragging) {
                    sliderState.value = fraction
                }
            }
            if (state.extras.available) {
                state.extras.trickplayPreview?.let { preview ->
                    PlaybackTrickplayPreviewCard(preview = preview)
                }
            }
            val seekDescription = stringResource(
                R.string.playback_seekDescription,
                positionText,
                durationText
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MarinerSpacing.minTouchTarget)
                    .semantics {
                        contentDescription = seekDescription
                        progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                        setProgress { value ->
                            val clamped = value.coerceIn(0f, 1f)
                            sliderState.value = clamped
                            onClearSeekPreview()
                            onSeek((clamped * durationMs).toLong())
                            true
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Slider(
                    state = sliderState,
                    onValueChange = { value ->
                        sliderState.value = value
                        if (state.extras.available && state.extras.trickplayAvailable) {
                            onSeekPreview((value.coerceIn(0f, 1f) * durationMs).toLong())
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clearAndSetSemantics {},
                    onValueChangeFinished = {
                        onClearSeekPreview()
                        onSeek((sliderState.value * durationMs).toLong())
                    }
                )
            }
            Text(
                text = stringResource(
                    R.string.playback_timePosition,
                    positionText,
                    durationText
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        } else {
            Text(
                text = stringResource(
                    R.string.playback_timePosition,
                    positionText,
                    stringResource(R.string.playback_durationUnknown)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            val isPlaying = state.isPlaying
            val label = stringResource(
                if (isPlaying) R.string.playback_pause else R.string.playback_play
            )
            val descriptionResource = if (isPlaying) {
                R.string.playback_pauseDescription
            } else {
                R.string.playback_playDescription
            }
            val description = stringResource(descriptionResource)
            MarinerPrimaryButton(
                text = label,
                onClick = onTogglePlayPause,
                modifier = Modifier.semantics { contentDescription = description }
            )
        }
    }
}

internal fun formatPlaybackTime(positionMs: Long): String {
    val totalSeconds = positionMs.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
    }
}
