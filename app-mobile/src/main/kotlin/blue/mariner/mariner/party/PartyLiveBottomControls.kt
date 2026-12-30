package blue.mariner.mariner.party

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.playback.formatPlaybackTime

@Composable
internal fun PartyLiveBottomControls(
    state: PartyLiveUiState,
    onTogglePlayPause: () -> Unit,
    onSeek: (Double) -> Unit,
    onSkip: (Double) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MarinerPalette.SurfaceContainerLow)
            .padding(horizontal = MarinerSpacing.md)
            .padding(bottom = MarinerSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        val duration = state.durationSeconds
        val position = state.positionSeconds.coerceIn(
            0.0,
            if (duration > 0.0) duration else state.positionSeconds
        )
        val fraction = if (duration > 0.0) {
            (position / duration).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
        val positionText = formatPlaybackTime((position * 1000.0).toLong())
        val durationText = if (duration > 0.0) {
            formatPlaybackTime((duration * 1000.0).toLong())
        } else {
            stringResource(R.string.playback_durationUnknown)
        }
        val seekDescription = stringResource(
            R.string.playback_seekDescription,
            positionText,
            durationText
        )
        var scrubFraction by remember(state.partyId) { mutableStateOf<Float?>(null) }
        val sliderState = rememberSliderState(
            value = scrubFraction ?: fraction,
            steps = 0,
            trackRange = 0f..1f
        )
        LaunchedEffect(fraction, scrubFraction) {
            if (!sliderState.isDragging && scrubFraction == null) {
                sliderState.value = fraction
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = MarinerSpacing.minTouchTarget)
                    .semantics {
                        contentDescription = seekDescription
                        progressBarRangeInfo =
                            ProgressBarRangeInfo(scrubFraction ?: fraction, 0f..1f)
                        if (duration > 0.0 && !state.controlPending) {
                            setProgress { value ->
                                val clamped = value.coerceIn(0f, 1f)
                                scrubFraction = null
                                sliderState.value = clamped
                                onSeek(clamped * duration)
                                true
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Slider(
                    state = sliderState,
                    enabled = duration > 0.0 && !state.controlPending,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clearAndSetSemantics {},
                    onValueChange = { value ->
                        scrubFraction = value
                        sliderState.value = value
                    },
                    onValueChangeFinished = {
                        val target = scrubFraction ?: sliderState.value
                        scrubFraction = null
                        if (duration > 0.0) onSeek(target * duration)
                    }
                )
            }
            Text(
                text = stringResource(R.string.playback_timePosition, positionText, durationText),
                modifier = Modifier.widthIn(max = MarinerSpacing.minTouchTarget * 3),
                style = MaterialTheme.typography.labelLarge,
                color = MarinerPalette.OnSurface
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = LocalDensity.current.fontScale
            val stacked = maxWidth < MarinerSpacing.listRowInlineMinWidth * scale
            val singleColumn = maxWidth < MarinerSpacing.minTouchTarget * 4 * scale
            val play: @Composable (Modifier) -> Unit = { modifier ->
                MarinerPrimaryButton(
                    text = stringResource(
                        if (state.isPlaying) R.string.playback_pause else R.string.playback_play
                    ),
                    leadingIcon = if (state.isPlaying) MarinerIcon.Pause else MarinerIcon.Play,
                    onClick = onTogglePlayPause,
                    enabled = !state.controlPending,
                    loading = state.controlPending,
                    modifier = modifier
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
                if (stacked) play(Modifier.fillMaxWidth())
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    maxItemsInEachRow = if (singleColumn) 1 else 3,
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    MarinerSecondaryButton(
                        text = stringResource(R.string.party_goBack10),
                        onClick = { onSkip(-10.0) },
                        enabled = !state.controlPending,
                        modifier = Modifier.weight(1f)
                    )
                    if (!stacked) play(Modifier.weight(1f))
                    MarinerSecondaryButton(
                        text = stringResource(R.string.party_goForward10),
                        onClick = { onSkip(10.0) },
                        enabled = !state.controlPending,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
