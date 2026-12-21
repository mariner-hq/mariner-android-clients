package blue.mariner.mariner.playback

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerLoading
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackReason
import java.util.Locale

/** Auth-safe playback destination; owns lifecycle cleanup and background saves. */
@Composable
fun PlaybackRoute(
    itemId: String,
    title: String,
    onBack: () -> Unit,
    viewModel: PlaybackViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(itemId, title) { viewModel.load(itemId, title) }
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && activity?.isChangingConfigurations != true) {
                viewModel.onBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val handleClose: () -> Unit = {
        viewModel.close()
        onBack()
    }
    BackHandler(onBack = handleClose)
    PlaybackScreen(
        state = state,
        onClose = handleClose,
        onRetry = viewModel::retry,
        onTogglePlayPause = viewModel::togglePlayPause,
        onSeek = viewModel::seekTo,
        onReplay = viewModel::retry,
        playerSurface = { modifier ->
            PlaybackSurface(engine = viewModel.playbackEngine, modifier = modifier)
        }
    )
}

@Composable
fun PlaybackScreen(
    state: PlaybackUiState,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onReplay: () -> Unit,
    modifier: Modifier = Modifier,
    playerSurface: @Composable (Modifier) -> Unit = { surfaceModifier -> Box(surfaceModifier) }
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        MarinerTopBar(
            title = state.title.trim().ifEmpty { stringResource(R.string.playback_title) },
            backContentDescription = stringResource(R.string.playback_close),
            onBack = onClose
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(MarinerPalette.SurfaceContainerLowest)
            ) {
                playerSurface(Modifier.fillMaxSize())
                when (val phase = state.phase) {
                    PlaybackUiPhase.Idle, PlaybackUiPhase.Ready -> Unit
                    PlaybackUiPhase.Loading -> PlaybackLoadingOverlay()
                    PlaybackUiPhase.Buffering -> PlaybackBufferingOverlay()
                    PlaybackUiPhase.Ended -> PlaybackEndedOverlay(
                        onReplay = onReplay,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    is PlaybackUiPhase.Failed -> PlaybackErrorOverlay(
                        message = phase.message,
                        onRetry = onRetry,
                        onClose = onClose,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(MarinerSpacing.lg)
                    )
                }
            }
            PlaybackModeSummary(state)
            if (state.phase == PlaybackUiPhase.Ready || state.phase == PlaybackUiPhase.Buffering) {
                PlaybackControls(
                    state = state,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeek = onSeek
                )
            }
        }
    }
}

@Composable
private fun PlaybackLoadingOverlay() {
    Column(
        modifier = Modifier.fillMaxSize(),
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
private fun PlaybackBufferingOverlay() {
    Column(
        modifier = Modifier.fillMaxSize(),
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
private fun PlaybackEndedOverlay(onReplay: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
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
private fun PlaybackErrorOverlay(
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
            Row(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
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

@Composable
private fun PlaybackModeSummary(state: PlaybackUiState) {
    val mode = state.mode ?: return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MarinerSpacing.lg, vertical = MarinerSpacing.md)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        Text(
            text = stringResource(R.string.playback_modeLabel),
            style = MaterialTheme.typography.labelMedium,
            color = MarinerPalette.TextMuted
        )
        Text(
            text = stringResource(modeLabelResource(mode)),
            style = MaterialTheme.typography.labelLarge,
            color = MarinerPalette.PortLight
        )
        if (state.isFallback) {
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

@Composable
private fun PlaybackControls(
    state: PlaybackUiState,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(MarinerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        val durationMs = state.durationMs
        val positionText = formatPlaybackTime(state.positionMs)
        val durationText = formatPlaybackTime(durationMs)
        if (durationMs > 0L) {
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
                            onSeek((clamped * durationMs).toLong())
                            true
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Slider(
                    state = sliderState,
                    onValueChange = { value -> sliderState.value = value },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clearAndSetSemantics {},
                    onValueChangeFinished = {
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
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            val isPlaying = state.isPlaying
            val label = stringResource(
                if (isPlaying) R.string.playback_pause else R.string.playback_play
            )
            val description = stringResource(
                if (isPlaying) {
                    R.string.playback_pauseDescription
                } else {
                    R.string.playback_playDescription
                }
            )
            MarinerPrimaryButton(
                text = label,
                onClick = onTogglePlayPause,
                modifier = Modifier.semantics { contentDescription = description }
            )
        }
    }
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

private fun formatPlaybackTime(positionMs: Long): String {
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

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current != null) {
        if (current is Activity) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}
