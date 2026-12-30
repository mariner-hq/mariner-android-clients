package blue.mariner.mariner.playback

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconButton
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PlaybackJumpGlyph
import blue.mariner.mariner.core.design.PlaybackSeekThumb
import blue.mariner.mariner.core.design.PlaybackSeekTrack
import blue.mariner.mariner.core.design.playbackMediaColors
import java.util.Locale

@Composable
internal fun PlaybackControls(
    state: PlaybackUiState,
    scrubFraction: Float?,
    onScrubStart: () -> Unit,
    onScrubChange: (Float) -> Unit,
    onScrubCommit: (Float) -> Unit,
    onScrubCancel: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onClearSeekPreview: () -> Unit = {},
    onPreviousChapter: () -> Unit = {},
    onNextChapter: () -> Unit = {},
    playPauseFocusRequester: FocusRequester? = null,
    onSkipMarker: () -> Unit = {},
    inlineSkip: Boolean = false
) {
    val media = playbackMediaColors()
    var playPauseFocused by remember { mutableStateOf(false) }
    val durationMs = state.durationMs
    val positionMs = if (scrubFraction != null && durationMs > 0L) {
        (scrubFraction * durationMs).toLong()
    } else {
        state.positionMs
    }
    val positionText = formatPlaybackTime(positionMs)
    val chapters = if (state.extras.available) {
        (state.extras.chapters as? PlaybackChaptersUi.Loaded)?.chapters.orEmpty()
    } else {
        emptyList()
    }
    val marker = state.extras.activeSkipMarker.takeIf { state.extras.available }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MarinerSpacing.xl)
    ) {
        if (marker != null && !inlineSkip) {
            PlaybackSkipPrompt(marker, onSkipMarker, Modifier.align(Alignment.End))
        }
        val durationText = if (durationMs > 0L) {
            formatPlaybackTime(durationMs)
        } else {
            stringResource(R.string.playback_durationUnknown)
        }
        if (durationMs > 0L) {
            val fraction = (state.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            val displayedFraction = scrubFraction ?: fraction
            val seekDescription = stringResource(
                R.string.playback_seekDescription,
                positionText,
                durationText
            )
            val sliderState = rememberSliderState(
                value = displayedFraction,
                steps = 0,
                trackRange = 0f..1f
            )
            LaunchedEffect(displayedFraction) {
                if (!sliderState.isDragging && sliderState.value != displayedFraction) {
                    sliderState.value = displayedFraction
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MarinerSpacing.minTouchTarget)
                    .onPointerCancel(onScrubCancel)
                    .semantics {
                        contentDescription = seekDescription
                        progressBarRangeInfo = ProgressBarRangeInfo(displayedFraction, 0f..1f)
                        setProgress { value ->
                            val clamped = value.coerceIn(0f, 1f)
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
                        val clamped = value.coerceIn(0f, 1f)
                        sliderState.value = clamped
                        if (scrubFraction == null) {
                            onScrubStart()
                        }
                        onScrubChange(clamped)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MarinerSpacing.minTouchTarget)
                        .clearAndSetSemantics {},
                    onValueChangeFinished = {
                        onScrubCommit(sliderState.value.coerceIn(0f, 1f))
                    },
                    thumb = { PlaybackSeekThumb(active = scrubFraction != null) },
                    track = { trackState ->
                        PlaybackSeekTrack(trackState.value, active = scrubFraction != null)
                    }
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val clock = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")
            Text(positionText, style = clock, color = media.content)
            Text(durationText, style = clock, color = media.mutedContent)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = MarinerSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayPauseButton(
                isPlaying = state.isPlaying,
                onTogglePlayPause = onTogglePlayPause,
                focusRequester = playPauseFocusRequester,
                focused = playPauseFocused,
                onFocusChanged = { playPauseFocused = it }
            )
            if (durationMs > 0L) {
                val seekBy: (Long) -> Unit = { delta ->
                    onClearSeekPreview()
                    onSeek((positionMs + delta).coerceIn(0L, durationMs))
                }
                JumpButton(forward = false, onClick = { seekBy(-10_000L) })
                JumpButton(forward = true, onClick = { seekBy(10_000L) })
            }
            if (marker != null && inlineSkip) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    PlaybackSkipPrompt(marker, onSkipMarker)
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (chapters.isNotEmpty()) {
                MarinerIconButton(
                    icon = MarinerIcon.Previous,
                    contentDescription = stringResource(R.string.playback_chapterPrevious),
                    onClick = onPreviousChapter,
                    enabled = state.extras.currentChapterIndex > 0,
                    tint = media.content,
                    disabledTint = media.mutedContent
                )
                MarinerIconButton(
                    icon = MarinerIcon.Next,
                    contentDescription = stringResource(R.string.playback_chapterNext),
                    onClick = onNextChapter,
                    enabled = state.extras.currentChapterIndex < chapters.lastIndex,
                    tint = media.content,
                    disabledTint = media.mutedContent
                )
            }
        }
    }
}

@Composable
private fun JumpButton(forward: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (forward) R.string.party_goForward10 else R.string.party_goBack10)
    val tint = playbackMediaColors().content
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(MarinerSpacing.minTouchTarget)
    ) {
        PlaybackJumpGlyph(forward = forward, label = label, tint = tint)
    }
}

@Composable
private fun PlayPauseButton(
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    focusRequester: FocusRequester?,
    focused: Boolean,
    onFocusChanged: (Boolean) -> Unit
) {
    val media = playbackMediaColors()
    val icon = if (isPlaying) MarinerIcon.Pause else MarinerIcon.Play
    val descriptionResource = if (isPlaying) {
        R.string.playback_pauseDescription
    } else {
        R.string.playback_playDescription
    }
    val description = stringResource(descriptionResource)
    val buttonModifier = Modifier
        .then(
            if (focusRequester != null) {
                Modifier
                    .focusRequester(focusRequester)
                    .onKeyEvent { event ->
                        if (
                            event.type == KeyEventType.KeyUp &&
                            isPlayPauseActivationKey(event.key)
                        ) {
                            onTogglePlayPause()
                            true
                        } else {
                            false
                        }
                    }
                    .focusable()
            } else {
                Modifier
            }
        )
        .onFocusChanged { onFocusChanged(it.isFocused) }
        .semantics { contentDescription = description }
        .then(
            if (focused) {
                Modifier.border(
                    border = BorderStroke(
                        width = MarinerSpacing.xs / 2,
                        color = media.content
                    ),
                    shape = CircleShape
                )
            } else {
                Modifier
            }
        )
    IconButton(
        onClick = onTogglePlayPause,
        modifier = buttonModifier.size(PLAY_PAUSE_SIZE),
        shape = CircleShape,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (isPlaying) {
                media.content.copy(alpha = 0.18f).compositeOver(media.backdrop)
            } else {
                MarinerPalette.PortLightActionContainer
            },
            contentColor = if (isPlaying) media.content else MarinerPalette.PortLightActionContent
        )
    ) {
        Icon(
            painter = painterResource(icon.resourceId),
            contentDescription = null,
            modifier = Modifier.size(MarinerSpacing.xxl + MarinerSpacing.sm)
        )
    }
}

private fun isPlayPauseActivationKey(key: Key): Boolean =
    key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

private val PLAY_PAUSE_SIZE = MarinerSpacing.minTouchTarget + MarinerSpacing.sm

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
