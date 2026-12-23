package blue.mariner.mariner.tv.playback

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import java.util.Locale

@Composable
internal fun TvPlaybackControlBar(
    state: TvPlaybackUiState,
    scrubFraction: Float?,
    onScrub: (Float?) -> Unit,
    onScrubFinished: () -> Unit,
    playPauseFocus: FocusRequester,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit
) {
    val durationMs = state.durationMs
    val currentPositionMs = state.positionMs.coerceAtLeast(0L)
    val progress = if (durationMs > 0L) {
        (currentPositionMs.toDouble() / durationMs.toDouble()).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val currentLabel = formatPlaybackTime(currentPositionMs)
    val durationLabel = if (durationMs > 0L) {
        formatPlaybackTime(durationMs)
    } else {
        stringResource(R.string.tvPlayback_timeUnknown)
    }
    val seekDescription = stringResource(
        R.string.tvPlayback_seekBarDescription,
        currentLabel,
        durationLabel
    )
    val sliderInteraction = remember { MutableInteractionSource() }
    val sliderFocused by sliderInteraction.collectIsFocusedAsState()
    val sliderBorder = if (sliderFocused) {
        BorderStroke(MarinerSpacing.xs, MarinerPalette.PortLight)
    } else {
        BorderStroke(MarinerSpacing.xs / 2, MarinerPalette.OutlineVariant)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = MarinerSpacing.lg,
                vertical = MarinerSpacing.md
            ),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Text(
            text = stringResource(
                R.string.tvPlayback_positionOfDuration,
                currentLabel,
                durationLabel
            ),
            style = MaterialTheme.typography.labelLarge,
            color = MarinerPalette.OnSurface
        )
        Slider(
            value = scrubFraction ?: progress,
            onValueChange = { value -> onScrub(value) },
            onValueChangeFinished = onScrubFinished,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .border(sliderBorder, RoundedCornerShape(MarinerRadius.medium))
                .semantics { contentDescription = seekDescription },
            enabled = durationMs > 0L,
            interactionSource = sliderInteraction,
            colors = SliderDefaults.colors(
                thumbColor = MarinerPalette.PortLight,
                activeTrackColor = MarinerPalette.PortLight,
                inactiveTrackColor = MarinerPalette.SurfaceContainerHigh,
                disabledThumbColor = MarinerPalette.TextMuted,
                disabledActiveTrackColor = MarinerPalette.OutlineVariant,
                disabledInactiveTrackColor = MarinerPalette.SurfaceContainerHigh
            )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvActionButton(
                text = stringResource(R.string.tvPlayback_seekBackward),
                onClick = {
                    onSeek((state.positionMs - TV_PLAYBACK_SEEK_STEP_MS).coerceAtLeast(0L))
                },
                primary = false
            )
            TvActionButton(
                text = stringResource(
                    if (state.isPlaying) R.string.tvPlayback_pause else R.string.tvPlayback_play
                ),
                onClick = onTogglePlayPause,
                modifier = Modifier.focusRequester(playPauseFocus),
                onClickLabel = stringResource(
                    if (state.isPlaying) {
                        R.string.tvPlayback_pauseDescription
                    } else {
                        R.string.tvPlayback_playDescription
                    }
                )
            )
            TvActionButton(
                text = stringResource(R.string.tvPlayback_seekForward),
                onClick = { onSeek(state.positionMs + TV_PLAYBACK_SEEK_STEP_MS) },
                primary = false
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
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}

internal const val TV_PLAYBACK_SEEK_STEP_MS = 10_000L
