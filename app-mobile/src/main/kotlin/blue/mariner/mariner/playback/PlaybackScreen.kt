package blue.mariner.mariner.playback

import android.content.Context
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle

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
    var videoBounds by remember { mutableStateOf<Rect?>(null) }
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
            PlaybackSurface(
                engine = viewModel.playbackEngine,
                modifier = modifier,
                onVideoBoundsChanged = { videoBounds = it }
            )
        },
        videoBounds = videoBounds
    )
}

internal class PlaybackScreenCallbacks(
    val onClose: () -> Unit,
    val onRetry: () -> Unit,
    val onTogglePlayPause: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onReplay: () -> Unit,
    val onResumeFromPrompt: () -> Unit,
    val onRestartFromPrompt: () -> Unit,
    val onDismissNextUp: () -> Unit,
    val onSelectSubtitle: (String?) -> Unit,
    val onReloadSubtitles: () -> Unit,
    val onSkipMarker: () -> Unit,
    val onPreviousChapter: () -> Unit,
    val onNextChapter: () -> Unit,
    val onSeekChapter: (Int) -> Unit,
    val onPreviewTrickplay: (Long) -> Unit,
    val onClearTrickplayPreview: () -> Unit,
    val onManageSubtitles: () -> Unit,
    val onPlayNext: (String, String) -> Unit
)

internal class PlaybackScreenActions(
    val onClose: () -> Unit,
    val onRetry: () -> Unit,
    val onTogglePlayPause: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onReplay: () -> Unit,
    val onClearTrickplayPreview: () -> Unit,
    val onPlayNext: (String, String) -> Unit,
    val onResumeFromPrompt: () -> Unit,
    val onRestartFromPrompt: () -> Unit,
    val onDismissNextUp: () -> Unit,
    val extras: PlaybackExtrasActions
)

internal fun playbackScreenActions(
    callbacks: PlaybackScreenCallbacks,
    controls: PlaybackControlsVisibility,
    onOpenSettings: () -> Unit
): PlaybackScreenActions = PlaybackScreenActions(
    onClose = callbacks.onClose,
    onRetry = {
        controls.onInteraction()
        callbacks.onRetry()
    },
    onTogglePlayPause = {
        controls.onInteraction()
        callbacks.onTogglePlayPause()
    },
    onSeek = { positionMs ->
        controls.onInteraction()
        callbacks.onSeek(positionMs)
    },
    onReplay = {
        controls.onInteraction()
        callbacks.onReplay()
    },
    onClearTrickplayPreview = callbacks.onClearTrickplayPreview,
    onPlayNext = callbacks.onPlayNext,
    onResumeFromPrompt = {
        controls.onInteraction()
        callbacks.onResumeFromPrompt()
    },
    onRestartFromPrompt = {
        controls.onInteraction()
        callbacks.onRestartFromPrompt()
    },
    onDismissNextUp = callbacks.onDismissNextUp,
    extras = PlaybackExtrasActions(
        onOpenSettings = {
            onOpenSettings()
            controls.onInteraction()
        },
        onSelectSubtitle = callbacks.onSelectSubtitle,
        onReloadSubtitles = callbacks.onReloadSubtitles,
        onManageSubtitles = callbacks.onManageSubtitles,
        onSkipMarker = {
            controls.onInteraction()
            callbacks.onSkipMarker()
        },
        onPreviousChapter = {
            controls.onInteraction()
            callbacks.onPreviousChapter()
        },
        onNextChapter = {
            controls.onInteraction()
            callbacks.onNextChapter()
        },
        onSeekChapter = { index ->
            controls.onInteraction()
            callbacks.onSeekChapter(index)
        }
    )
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
    playerSurface: @Composable (Modifier) -> Unit = { surfaceModifier -> Box(surfaceModifier) },
    videoBounds: Rect? = null
) {
    val context = LocalContext.current
    val accessibilityManager = remember(context) {
        context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    }
    var touchExplorationEnabled by remember {
        mutableStateOf(accessibilityManager?.isTouchExplorationEnabled == true)
    }
    DisposableEffect(accessibilityManager) {
        val listener = object : AccessibilityManager.TouchExplorationStateChangeListener {
            override fun onTouchExplorationStateChanged(enabled: Boolean) {
                touchExplorationEnabled = enabled
            }
        }
        accessibilityManager?.addTouchExplorationStateChangeListener(listener)
        touchExplorationEnabled = accessibilityManager?.isTouchExplorationEnabled == true
        onDispose {
            accessibilityManager?.removeTouchExplorationStateChangeListener(listener)
        }
    }
    val controls = remember(state.itemId) {
        PlaybackControlsVisibility(clockMs = { SystemClock.elapsedRealtime() })
    }
    PlaybackScreenContent(
        state = state,
        callbacks = PlaybackScreenCallbacks(
            onClose = onClose,
            onRetry = onRetry,
            onTogglePlayPause = onTogglePlayPause,
            onSeek = onSeek,
            onReplay = onReplay,
            onResumeFromPrompt = onResumeFromPrompt,
            onRestartFromPrompt = onRestartFromPrompt,
            onDismissNextUp = onDismissNextUp,
            onSelectSubtitle = onSelectSubtitle,
            onReloadSubtitles = onReloadSubtitles,
            onSkipMarker = onSkipMarker,
            onPreviousChapter = onPreviousChapter,
            onNextChapter = onNextChapter,
            onSeekChapter = onSeekChapter,
            onPreviewTrickplay = onPreviewTrickplay,
            onClearTrickplayPreview = onClearTrickplayPreview,
            onManageSubtitles = onManageSubtitles,
            onPlayNext = onPlayNext
        ),
        controls = controls,
        touchExplorationEnabled = touchExplorationEnabled,
        modifier = modifier,
        playerSurface = playerSurface,
        videoBounds = videoBounds
    )
}
