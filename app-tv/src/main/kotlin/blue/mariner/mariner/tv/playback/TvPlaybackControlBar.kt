package blue.mariner.mariner.tv.playback

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PlaybackJumpGlyph
import blue.mariner.mariner.core.design.PlaybackSeekThumb
import blue.mariner.mariner.core.design.PlaybackSeekTrack
import blue.mariner.mariner.core.design.playbackMediaColors
import blue.mariner.mariner.core.design.videoShade
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvFocusRingStyle
import blue.mariner.mariner.tv.components.TvFocusableSurface
import blue.mariner.mariner.tv.components.tvActionFocusRing
import java.util.Locale

@Composable
internal fun TvPlaybackControlBar(
    state: TvPlaybackUiState,
    scrubFraction: Float?,
    onScrub: (Float?) -> Unit,
    onScrubFinished: () -> Unit,
    playPauseFocus: FocusRequester,
    markerFocus: FocusRequester = FocusRequester.Default,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    horizontalInset: Dp,
    bottomInset: Dp
) {
    val durationMs = state.durationMs
    val media = playbackMediaColors()
    val positionMs = scrubFraction?.let { (it * durationMs).toLong() } ?: state.positionMs
    val elapsed = formatPlaybackTime(positionMs)
    val duration = if (durationMs > 0) {
        formatPlaybackTime(durationMs)
    } else {
        stringResource(R.string.tvPlayback_timeUnknown)
    }
    Column(
        modifier = Modifier.fillMaxWidth().videoShade(media, top = false)
            .padding(start = horizontalInset, end = horizontalInset, bottom = bottomInset),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            val clock = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum")
            Text(elapsed, color = media.content, style = clock)
            TvSeekBar(
                fraction = scrubFraction ?: if (durationMs > 0) {
                    (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                } else {
                    0f
                },
                enabled = durationMs > 0,
                description = stringResource(
                    R.string.tvPlayback_seekBarDescription,
                    elapsed,
                    duration
                ),
                onScrub = onScrub,
                onScrubFinished = onScrubFinished,
                modifier = Modifier.weight(1f).focusProperties { up = markerFocus }
            )
            Text(duration, color = media.mutedContent, style = clock)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.xxl),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvMediaButton(
                label = stringResource(R.string.tvPlayback_seekBackward),
                onClick = {
                    onSeek((state.positionMs - TV_PLAYBACK_SEEK_STEP_MS).coerceAtLeast(0L))
                }
            ) { tint -> PlaybackJumpGlyph(forward = false, label = null, tint = tint) }
            TvMediaButton(
                label = stringResource(
                    if (state.isPlaying) {
                        R.string.tvPlayback_pauseDescription
                    } else {
                        R.string.tvPlayback_playDescription
                    }
                ),
                onClick = onTogglePlayPause,
                primary = true,
                modifier = Modifier.weight(1f, fill = false).focusRequester(playPauseFocus)
                    .focusProperties { if (durationMs <= 0L) up = markerFocus }
            ) { tint ->
                MarinerIconGlyph(
                    if (state.isPlaying) MarinerIcon.Pause else MarinerIcon.Play,
                    modifier = Modifier.size(MarinerSpacing.xxl + MarinerSpacing.sm),
                    tint = tint
                )
            }
            TvMediaButton(
                label = stringResource(R.string.tvPlayback_seekForward),
                onClick = { onSeek(state.positionMs + TV_PLAYBACK_SEEK_STEP_MS) }
            ) { tint -> PlaybackJumpGlyph(forward = true, label = null, tint = tint) }
        }
    }
}

@Composable
internal fun TvMediaButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    visibleLabel: String? = if (primary) label else null,
    glyph: @Composable (Color) -> Unit
) {
    val media = playbackMediaColors()
    val diameter = MarinerSpacing.minTouchTarget +
        if (primary) MarinerSpacing.xl else MarinerSpacing.sm
    TvFocusableSurface(
        onClick = onClick,
        onClickLabel = label,
        modifier = modifier.heightIn(min = diameter).widthIn(min = diameter),
        shape = CircleShape,
        idleBorder = null,
        scaleOnFocus = visibleLabel == null,
        focusRingStyle = TvFocusRingStyle.Action,
        containerColor = if (primary) {
            MarinerPalette.PortLightActionContainer
        } else {
            media.scrim.copy(alpha = 0.52f)
        }
    ) {
        val tint = if (primary) MarinerPalette.PortLightActionContent else media.content
        Row(
            Modifier.align(Alignment.Center)
                .padding(
                    horizontal = if (visibleLabel == null) MarinerSpacing.sm else MarinerSpacing.xl
                ),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            glyph(tint)
            if (visibleLabel != null) {
                Text(visibleLabel, color = tint, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun TvSeekBar(
    fraction: Float,
    enabled: Boolean,
    description: String,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val state = rememberSliderState(value = fraction, steps = 0, trackRange = 0f..1f)
    LaunchedEffect(fraction) {
        if (!state.isDragging) state.value = fraction
    }
    Slider(
        state = state,
        enabled = enabled,
        interactionSource = interaction,
        onValueChange = {
            state.value = it
            onScrub(it)
        },
        onValueChangeFinished = onScrubFinished,
        modifier = modifier.heightIn(min = MarinerSpacing.minTouchTarget)
            .tvActionFocusRing(
                focused,
                CircleShape,
                MarinerPalette.FocusRing,
                MarinerPalette.FocusRingSeparator
            )
            .padding(horizontal = MarinerSpacing.lg)
            .semantics { contentDescription = description },
        thumb = { PlaybackSeekThumb(active = focused) },
        track = { PlaybackSeekTrack(it.value, active = focused) }
    )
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
