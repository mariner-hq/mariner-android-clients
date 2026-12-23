package blue.mariner.mariner.tv.playback

import android.content.Context
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvErrorState
import blue.mariner.mariner.tv.components.TvLoadingState
import blue.mariner.mariner.tv.components.TvNoticeBanner
import kotlinx.coroutines.delay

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
    val context = LocalContext.current
    val accessibilityManager = remember(context) {
        context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    }
    val controls = remember {
        TvPlaybackControlsHolder(clockMs = { SystemClock.elapsedRealtime() })
    }
    TvPlaybackScreenContent(
        state = state,
        onClose = onClose,
        onRetry = onRetry,
        onReplay = onReplay,
        onTogglePlayPause = onTogglePlayPause,
        onSeek = onSeek,
        controls = controls,
        touchExplorationEnabled = accessibilityManager?.isTouchExplorationEnabled == true,
        modifier = modifier,
        playerSurface = playerSurface
    )
}

@Composable
internal fun TvPlaybackScreenContent(
    state: TvPlaybackUiState,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onReplay: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    controls: TvPlaybackControlsHolder,
    touchExplorationEnabled: Boolean,
    modifier: Modifier = Modifier,
    playerSurface: @Composable (Modifier) -> Unit = { surfaceModifier -> Box(surfaceModifier) }
) {
    val closeFocus = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }
    val replayFocus = remember { FocusRequester() }
    val rootFocus = remember { FocusRequester() }
    var scrubFraction by remember(state.itemId) { mutableStateOf<Float?>(null) }
    var pendingRevealKey by remember { mutableStateOf<Key?>(null) }
    val autoHideEligible = state.phase == TvPlaybackUiPhase.Ready &&
        state.isPlaying &&
        !state.isFallback &&
        scrubFraction == null

    LaunchedEffect(autoHideEligible, touchExplorationEnabled) {
        controls.updateEligibility(autoHideEligible, touchExplorationEnabled)
    }
    LaunchedEffect(controls.revision) {
        while (controls.visible && controls.isEligible) {
            val remaining = controls.remainingIdleMs()
            if (remaining > 0L) {
                delay(remaining)
            } else {
                controls.onIdleTimeout()
                if (controls.visible) break
            }
        }
    }
    LaunchedEffect(controls.visible, state.phase) {
        if (!controls.visible) {
            if (state.phase == TvPlaybackUiPhase.Ready) {
                rootFocus.requestFocus()
            }
            return@LaunchedEffect
        }
        when (state.phase) {
            TvPlaybackUiPhase.Idle,
            TvPlaybackUiPhase.Loading -> closeFocus.requestFocus()
            TvPlaybackUiPhase.Ready,
            TvPlaybackUiPhase.Buffering -> playPauseFocus.requestFocus()
            TvPlaybackUiPhase.Ended -> replayFocus.requestFocus()
            is TvPlaybackUiPhase.Failed -> Unit
        }
    }
    val interact: () -> Unit = { controls.onInteraction() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MarinerPalette.SurfaceContainerLowest)
            .safeDrawingPadding()
            .focusRequester(rootFocus)
            .onPreviewKeyEvent { keyEvent ->
                val key = keyEvent.key
                if (keyEvent.type == KeyEventType.KeyUp) {
                    if (pendingRevealKey == key) {
                        pendingRevealKey = null
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (pendingRevealKey == key) {
                    return@onPreviewKeyEvent true
                }
                pendingRevealKey = null
                when (key) {
                    Key.MediaPlayPause -> {
                        controls.onInteraction()
                        onTogglePlayPause()
                        true
                    }
                    Key.MediaPlay -> {
                        controls.onInteraction()
                        if (!state.isPlaying) onTogglePlayPause()
                        true
                    }
                    Key.MediaPause -> {
                        controls.onInteraction()
                        if (state.isPlaying) onTogglePlayPause()
                        true
                    }
                    Key.MediaRewind -> {
                        controls.onInteraction()
                        onSeek((state.positionMs - TV_PLAYBACK_SEEK_STEP_MS).coerceAtLeast(0L))
                        true
                    }
                    Key.MediaFastForward -> {
                        controls.onInteraction()
                        onSeek(state.positionMs + TV_PLAYBACK_SEEK_STEP_MS)
                        true
                    }
                    else -> {
                        if (!controls.visible && key.revealsTvPlaybackControlBar()) {
                            pendingRevealKey = key
                            controls.onInteraction()
                            true
                        } else {
                            if (controls.visible) controls.onInteraction()
                            false
                        }
                    }
                }
            }
            .focusable(enabled = !controls.visible)
    ) {
        playerSurface(Modifier.matchParentSize())
        if (controls.visible) {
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
        }
        Column(modifier = Modifier.fillMaxSize()) {
            if (controls.visible) {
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
                        onClick = {
                            interact()
                            onClose()
                        },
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
            val showTransportControls = when (state.phase) {
                TvPlaybackUiPhase.Ready,
                TvPlaybackUiPhase.Buffering -> true
                else -> false
            }
            if (controls.visible && showTransportControls) {
                TvPlaybackControlBar(
                    state = state,
                    scrubFraction = scrubFraction,
                    onScrub = { fraction ->
                        scrubFraction = fraction
                        interact()
                    },
                    onScrubFinished = {
                        val target = scrubFraction
                        val durationMs = state.durationMs
                        scrubFraction = null
                        if (target != null && durationMs > 0L) {
                            val targetMs = (target * durationMs).toLong()
                            onSeek(targetMs.coerceIn(0L, durationMs))
                        }
                        interact()
                    },
                    playPauseFocus = playPauseFocus,
                    onTogglePlayPause = {
                        interact()
                        onTogglePlayPause()
                    },
                    onSeek = { positionMs ->
                        interact()
                        onSeek(positionMs)
                    }
                )
            }
        }
    }
}

private fun Key.revealsTvPlaybackControlBar(): Boolean = this == Key.DirectionUp ||
    this == Key.DirectionDown ||
    this == Key.DirectionLeft ||
    this == Key.DirectionRight ||
    this == Key.DirectionCenter ||
    this == Key.Enter ||
    this == Key.NumPadEnter
