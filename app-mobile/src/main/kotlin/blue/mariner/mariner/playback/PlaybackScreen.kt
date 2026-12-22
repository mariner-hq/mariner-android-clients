package blue.mariner.mariner.playback

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar

/** Auth-safe playback destination; owns lifecycle cleanup and background saves. */
@Composable
fun PlaybackRoute(
    itemId: String,
    title: String,
    onBack: () -> Unit,
    onManageSubtitles: (String, String) -> Unit = { _, _ -> },
    onPlayNext: (String, String) -> Unit = { _, _ -> },
    onGoHome: () -> Unit = {},
    onOpenDetails: (String) -> Unit = {},
    viewModel: PlaybackViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(itemId, title) { viewModel.load(itemId, title) }
    LaunchedEffect(lifecycleOwner, viewModel, onPlayNext, onGoHome, onOpenDetails) {
        viewModel.events.collect { event ->
            if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                return@collect
            }
            when (event) {
                is PlaybackEvent.PlayNext -> {
                    viewModel.dismissNextUp()
                    onPlayNext(event.itemId, event.title)
                }
                PlaybackEvent.GoHome -> onGoHome()
                is PlaybackEvent.OpenDetails -> onOpenDetails(event.itemId)
            }
        }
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
        onReplay = viewModel::replay,
        onResumeFromPrompt = viewModel::resumeFromPrompt,
        onRestartFromPrompt = viewModel::restartFromPrompt,
        onDismissNextUp = viewModel::dismissNextUp,
        onSelectSubtitle = viewModel::selectSubtitle,
        onReloadSubtitles = viewModel::reloadSubtitles,
        onSkipMarker = viewModel::skipActiveMarker,
        onPreviousChapter = viewModel::previousChapter,
        onNextChapter = viewModel::nextChapter,
        onSeekChapter = viewModel::seekToChapter,
        onPreviewTrickplay = viewModel::previewTrickplay,
        onClearTrickplayPreview = viewModel::clearTrickplayPreview,
        onManageSubtitles = { onManageSubtitles(itemId, title) },
        onPlayNext = { nextId, nextTitle ->
            viewModel.dismissNextUp()
            onPlayNext(nextId, nextTitle)
        },
        playerSurface = { modifier ->
            PlaybackSurface(engine = viewModel.playbackEngine, modifier = modifier)
        }
    )
}

private class PlaybackScreenActions(
    val onClose: () -> Unit,
    val onRetry: () -> Unit,
    val onTogglePlayPause: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onReplay: () -> Unit,
    val onPreviewTrickplay: (Long) -> Unit,
    val onClearTrickplayPreview: () -> Unit,
    val onPlayNext: (String, String) -> Unit,
    val onResumeFromPrompt: () -> Unit,
    val onRestartFromPrompt: () -> Unit,
    val onDismissNextUp: () -> Unit,
    val extras: PlaybackExtrasActions
)

@Composable
fun PlaybackScreen(
    state: PlaybackUiState,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onReplay: () -> Unit,
    modifier: Modifier = Modifier,
    onResumeFromPrompt: () -> Unit = {},
    onRestartFromPrompt: () -> Unit = {},
    onDismissNextUp: () -> Unit = {},
    onSelectSubtitle: (String?) -> Unit = {},
    onReloadSubtitles: () -> Unit = {},
    onSkipMarker: () -> Unit = {},
    onPreviousChapter: () -> Unit = {},
    onNextChapter: () -> Unit = {},
    onSeekChapter: (Int) -> Unit = {},
    onPreviewTrickplay: (Long) -> Unit = {},
    onClearTrickplayPreview: () -> Unit = {},
    onManageSubtitles: () -> Unit = {},
    onPlayNext: (String, String) -> Unit = { _, _ -> },
    playerSurface: @Composable (Modifier) -> Unit = { surfaceModifier -> Box(surfaceModifier) }
) {
    var showSettings by rememberSaveable(state.itemId) { mutableStateOf(false) }
    val actions = PlaybackScreenActions(
        onClose = onClose,
        onRetry = onRetry,
        onTogglePlayPause = onTogglePlayPause,
        onSeek = onSeek,
        onReplay = onReplay,
        onPreviewTrickplay = onPreviewTrickplay,
        onClearTrickplayPreview = onClearTrickplayPreview,
        onPlayNext = onPlayNext,
        onResumeFromPrompt = onResumeFromPrompt,
        onRestartFromPrompt = onRestartFromPrompt,
        onDismissNextUp = onDismissNextUp,
        extras = PlaybackExtrasActions(
            onOpenSettings = { showSettings = true },
            onCloseSettings = { showSettings = false },
            onSelectSubtitle = onSelectSubtitle,
            onReloadSubtitles = onReloadSubtitles,
            onManageSubtitles = onManageSubtitles,
            onSkipMarker = onSkipMarker,
            onPreviousChapter = onPreviousChapter,
            onNextChapter = onNextChapter,
            onSeekChapter = onSeekChapter
        )
    )
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        val landscape = maxWidth > maxHeight
        val portraitPlayerMinHeight = minOf(maxWidth * 9f / 16f, maxHeight * 0.45f)
        Column(modifier = Modifier.fillMaxSize()) {
            MarinerTopBar(
                title = state.title.trim().ifEmpty { stringResource(R.string.playback_title) },
                backContentDescription = stringResource(R.string.playback_close),
                onBack = onClose
            )
            if (landscape) {
                LandscapePlaybackBody(
                    state = state,
                    actions = actions,
                    showSettings = showSettings,
                    playerSurface = playerSurface
                )
            } else {
                PortraitPlaybackBody(
                    state = state,
                    actions = actions,
                    showSettings = showSettings,
                    playerSurface = playerSurface,
                    playerMinHeight = portraitPlayerMinHeight
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.LandscapePlaybackBody(
    state: PlaybackUiState,
    actions: PlaybackScreenActions,
    showSettings: Boolean,
    playerSurface: @Composable (Modifier) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
    ) {
        Box(
            modifier = Modifier
                .weight(1.2f)
                .fillMaxHeight()
                .background(MarinerPalette.SurfaceContainerLowest),
            contentAlignment = Alignment.Center
        ) {
            playerSurface(Modifier.matchParentSize())
            PlaybackPlayerOverlay(
                state = state,
                actions = actions,
                landscape = true
            )
            PlaybackSubtitleOverlay(
                text = state.extras.subtitleOverlayText,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
        Column(
            modifier = Modifier
                .weight(0.8f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
        ) {
            PlaybackModeSummary(state, compact = true)
            PlaybackPlayerExtras(
                state = state,
                showSettings = showSettings,
                actions = actions.extras
            )
            PlaybackControlsIfActive(state, actions)
        }
    }
}

@Composable
private fun ColumnScope.PortraitPlaybackBody(
    state: PlaybackUiState,
    actions: PlaybackScreenActions,
    showSettings: Boolean,
    playerSurface: @Composable (Modifier) -> Unit,
    playerMinHeight: Dp
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState())
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = playerMinHeight)
                .background(MarinerPalette.SurfaceContainerLowest),
            contentAlignment = Alignment.Center
        ) {
            playerSurface(Modifier.matchParentSize())
            PlaybackPlayerOverlay(
                state = state,
                actions = actions,
                landscape = false
            )
            PlaybackSubtitleOverlay(
                text = state.extras.subtitleOverlayText,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
        PlaybackModeSummary(state)
        PlaybackPlayerExtras(state = state, showSettings = showSettings, actions = actions.extras)
        PlaybackControlsIfActive(state, actions)
    }
}

@Composable
private fun BoxScope.PlaybackPlayerOverlay(
    state: PlaybackUiState,
    actions: PlaybackScreenActions,
    landscape: Boolean
) {
    val resumePrompt = state.resumePrompt
    if (resumePrompt != null) {
        ScrollingOverlayHost(landscape) {
            PlaybackResumePromptOverlay(
                prompt = resumePrompt,
                onResume = actions.onResumeFromPrompt,
                onRestart = actions.onRestartFromPrompt,
                onClose = actions.onClose,
                modifier = Modifier.padding(MarinerSpacing.lg)
            )
        }
        return
    }
    val phase = state.phase
    when (phase) {
        PlaybackUiPhase.Idle, PlaybackUiPhase.Ready -> Unit
        PlaybackUiPhase.Loading -> PlaybackLoadingOverlay(
            if (landscape) Modifier.fillMaxSize() else Modifier
        )
        PlaybackUiPhase.Buffering -> PlaybackBufferingOverlay(
            if (landscape) Modifier.fillMaxSize() else Modifier
        )
        PlaybackUiPhase.Ended -> ScrollingOverlayHost(landscape) {
            PlaybackEndedOverlay(
                onReplay = actions.onReplay,
                modifier = Modifier.padding(MarinerSpacing.lg),
                nextUp = state.extras.nextUp.takeIf { state.extras.available },
                onPlayNext = { next ->
                    actions.onPlayNext(next.itemId, next.title.orEmpty())
                },
                onClose = actions.onClose,
                nextUpRemainingSeconds = state.extras.nextUpRemainingSeconds,
                onDismissNextUp = actions.onDismissNextUp
            )
        }
        is PlaybackUiPhase.Failed -> ScrollingOverlayHost(landscape) {
            PlaybackErrorOverlay(
                message = phase.message,
                onRetry = actions.onRetry,
                onClose = actions.onClose,
                modifier = Modifier.padding(MarinerSpacing.lg)
            )
        }
    }
}

@Composable
private fun BoxScope.ScrollingOverlayHost(landscape: Boolean, content: @Composable () -> Unit) {
    if (landscape) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    } else {
        content()
    }
}

@Composable
private fun PlaybackControlsIfActive(state: PlaybackUiState, actions: PlaybackScreenActions) {
    if (state.phase == PlaybackUiPhase.Ready || state.phase == PlaybackUiPhase.Buffering) {
        PlaybackControls(
            state = state,
            onTogglePlayPause = actions.onTogglePlayPause,
            onSeek = actions.onSeek,
            onSeekPreview = actions.onPreviewTrickplay,
            onClearSeekPreview = actions.onClearTrickplayPreview
        )
    }
}
