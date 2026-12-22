package blue.mariner.mariner.tv.playback

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvNoticeBanner
import java.util.Locale

@Composable
fun TvPlaybackRoute(
    itemId: String,
    title: String,
    onBack: () -> Unit,
    viewModel: TvPlaybackViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(itemId, title) { viewModel.load(itemId, title) }
    val handleClose: () -> Unit = {
        viewModel.close()
        onBack()
    }
    BackHandler(onBack = handleClose)
    TvPlaybackScreen(
        state = state,
        onClose = handleClose,
        onRetry = viewModel::retry,
        onReplay = viewModel::replay,
        onTogglePlayPause = viewModel::togglePlayPause,
        onSeek = viewModel::seekTo,
        playerSurface = { modifier ->
            TvPlaybackSurface(engine = viewModel.playbackEngine, modifier = modifier)
        }
    )
}

@Composable
fun TvPlaybackScreen(
    state: TvPlaybackUiState,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onReplay: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    playerSurface: @Composable (Modifier) -> Unit = { surfaceModifier -> Box(surfaceModifier) }
) {
    val closeFocus = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }
    val replayFocus = remember { FocusRequester() }
    LaunchedEffect(state.phase) {
        when (state.phase) {
            TvPlaybackUiPhase.Idle,
            TvPlaybackUiPhase.Loading -> closeFocus.requestFocus()
            TvPlaybackUiPhase.Ready,
            TvPlaybackUiPhase.Buffering -> playPauseFocus.requestFocus()
            TvPlaybackUiPhase.Ended -> replayFocus.requestFocus()
            is TvPlaybackUiPhase.Failed -> Unit
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MarinerPalette.SurfaceContainerLowest)
            .safeDrawingPadding()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.MediaPlayPause -> {
                        onTogglePlayPause()
                        true
                    }
                    Key.MediaPlay -> {
                        if (!state.isPlaying) onTogglePlayPause()
                        true
                    }
                    Key.MediaPause -> {
                        if (state.isPlaying) onTogglePlayPause()
                        true
                    }
                    Key.MediaRewind -> {
                        onSeek((state.positionMs - SEEK_STEP_MS).coerceAtLeast(0L))
                        true
                    }
                    Key.MediaFastForward -> {
                        onSeek(state.positionMs + SEEK_STEP_MS)
                        true
                    }
                    else -> false
                }
            }
    ) {
        playerSurface(Modifier.matchParentSize())
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(MarinerSpacing.minTouchTarget * 3)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MarinerPalette.SurfaceContainerLowest.copy(alpha = 0.9f),
                            MarinerPalette.SurfaceContainerLowest.copy(alpha = 0f)
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(MarinerSpacing.minTouchTarget * 4)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MarinerPalette.SurfaceContainerLowest.copy(alpha = 0f),
                            MarinerPalette.SurfaceContainerLowest.copy(alpha = 0.9f)
                        )
                    )
                )
        )
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = MarinerSpacing.lg,
                        vertical = MarinerSpacing.md
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                Text(
                    text = state.title.ifBlank { stringResource(R.string.tvPlayback_title) },
                    style = MaterialTheme.typography.titleLarge,
                    color = MarinerPalette.TextFoam,
                    modifier = Modifier.weight(1f)
                )
                state.mode?.let { mode ->
                    Text(
                        text = stringResource(
                            if (mode == PlaybackMode.Hls) {
                                R.string.tvPlayback_modeAdaptive
                            } else {
                                R.string.tvPlayback_modeDirect
                            }
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MarinerPalette.PortLight
                    )
                }
                TvActionButton(
                    text = stringResource(R.string.tvCommon_close),
                    onClick = onClose,
                    modifier = Modifier.focusRequester(closeFocus),
                    primary = false,
                    onClickLabel = stringResource(R.string.tvPlayback_closePlayer)
                )
            }
            if (state.isFallback) {
                TvNoticeBanner(
                    message = stringResource(R.string.tvPlayback_fallbackNotice),
                    modifier = Modifier.padding(horizontal = MarinerSpacing.lg)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                when (val phase = state.phase) {
                    TvPlaybackUiPhase.Idle -> Unit
                    TvPlaybackUiPhase.Loading -> TvLoadingState(
                        message = stringResource(R.string.tvPlayback_loading),
                        contentDescription = stringResource(
                            R.string.tvPlayback_loadingAccessibility
                        )
                    )
                    TvPlaybackUiPhase.Buffering -> TvLoadingState(
                        message = stringResource(R.string.tvPlayback_buffering),
                        contentDescription = stringResource(
                            R.string.tvPlayback_bufferingAccessibility
                        )
                    )
                    TvPlaybackUiPhase.Ended -> Column(
                        modifier = Modifier.padding(MarinerSpacing.lg),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
                    ) {
                        Text(
                            text = stringResource(R.string.tvPlayback_ended),
                            style = MaterialTheme.typography.titleLarge,
                            color = MarinerPalette.TextFoam
                        )
                        Text(
                            text = stringResource(R.string.tvPlayback_endedMessage),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MarinerPalette.OnSurfaceVariant
                        )
                        TvActionButton(
                            text = stringResource(R.string.tvPlayback_replay),
                            onClick = onReplay,
                            modifier = Modifier.focusRequester(replayFocus)
                        )
                    }
                    is TvPlaybackUiPhase.Failed -> TvErrorState(
                        title = stringResource(R.string.tvPlayback_errorTitle),
                        message = phase.message,
                        onRetry = onRetry
                    )
                    TvPlaybackUiPhase.Ready -> Unit
                }
            }
            if (state.phase == TvPlaybackUiPhase.Ready ||
                state.phase == TvPlaybackUiPhase.Buffering
            ) {
                PlaybackControls(
                    state = state,
                    playPauseFocus = playPauseFocus,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeek = onSeek
                )
            }
        }
    }
}

@Composable
private fun PlaybackControls(
    state: TvPlaybackUiState,
    playPauseFocus: FocusRequester,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit
) {
    var scrubFraction by remember(state.itemId) { mutableStateOf<Float?>(null) }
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
            onValueChange = { value -> scrubFraction = value },
            onValueChangeFinished = {
                val target = scrubFraction
                if (target != null && durationMs > 0L) {
                    onSeek((target * durationMs).toLong())
                }
                scrubFraction = null
            },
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
                onClick = { onSeek((state.positionMs - SEEK_STEP_MS).coerceAtLeast(0L)) },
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
                onClick = { onSeek(state.positionMs + SEEK_STEP_MS) },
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

private const val SEEK_STEP_MS = 10_000L
