package blue.mariner.mariner.tv.playback

import android.content.Context
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.playbackMediaColors
import blue.mariner.mariner.core.playback.EpisodeNavigationState
import blue.mariner.mariner.core.playback.NativeOption
import blue.mariner.mariner.core.playback.PlaybackMarker
import blue.mariner.mariner.core.playback.withServerAudio

@Composable
fun TvPlaybackRoute(
    itemId: String,
    title: String,
    onBack: () -> Unit,
    viewModel: TvPlaybackViewModel = hiltViewModel(),
    onEpisode: ((String, String) -> Unit)? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val episodes by viewModel.episodeNavigation.collectAsStateWithLifecycle()
    val settings = viewModel.playbackEngine.nativeSettings
    val options = settings?.options?.collectAsStateWithLifecycle()?.value.orEmpty()
    LaunchedEffect(itemId, title) { viewModel.load(itemId, title) }
    val handleClose: () -> Unit = {
        viewModel.close()
        onBack()
    }
    BackHandler(onBack = handleClose)
    TvPlaybackScreen(
        state = state.copy(nativeOptions = options.withServerAudio(state.nativeOptions)),
        episodes = episodes.takeIf { onEpisode != null },
        onEpisode = { id, name ->
            viewModel.close()
            onEpisode?.invoke(id, name)
        },
        onNativeOption = {
            if (it.serverAudioIndex != null) viewModel.switchAudio(it) else settings?.select(it)
        },
        onClose = handleClose,
        onRetry = viewModel::retry,
        onReplay = viewModel::replay,
        onTogglePlayPause = viewModel::togglePlayPause,
        onSeek = viewModel::seekTo,
        onMarker = viewModel::selectMarker,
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
    onMarker: (PlaybackMarker) -> Unit = { onSeek(it.targetMs(state.durationMs)) },
    onNativeOption: (NativeOption) -> Unit = {},
    episodes: TvEpisodeNavigation? = null,
    onEpisode: (String, String) -> Unit = { _, _ -> },
    playerSurface: @Composable (Modifier) -> Unit = { surfaceModifier -> Box(surfaceModifier) }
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
        onMarker = onMarker,
        controls = controls,
        episodes = episodes,
        onEpisode = onEpisode,
        onNativeOption = onNativeOption,
        touchExplorationEnabled = touchExplorationEnabled,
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
    onMarker: (PlaybackMarker) -> Unit = { onSeek(it.targetMs(state.durationMs)) },
    onNativeOption: (NativeOption) -> Unit = {},
    episodes: TvEpisodeNavigation? = null,
    onEpisode: (String, String) -> Unit = { _, _ -> },
    playerSurface: @Composable (Modifier) -> Unit = { surfaceModifier -> Box(surfaceModifier) }
) {
    val closeFocus = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }
    val replayFocus = remember { FocusRequester() }
    val rootFocus = remember { FocusRequester() }
    val settingsFocus = remember { FocusRequester() }
    val episodeFocus = remember { FocusRequester() }
    val markerFocus = remember(state.itemId) { TvMarkerFocus() }
    val browser = episodes?.navigation?.state?.collectAsStateWithLifecycle()?.value
        ?: EpisodeNavigationState()
    val transport = state.phase == TvPlaybackUiPhase.Ready ||
        state.phase == TvPlaybackUiPhase.Buffering
    val showEpisodes = transport || state.phase == TvPlaybackUiPhase.Ended
    val canConfigure = state.nativeOptions.isNotEmpty() && transport
    var settingsOpen by remember(state.itemId, canConfigure) { mutableStateOf(false) }
    val chapters = transport && state.markers.chapters.isNotEmpty()
    val skip = state.markers.skip.takeIf { state.phase == TvPlaybackUiPhase.Ready }
    var revealSkip by remember(state.itemId, skip) { mutableStateOf(false) }
    var chaptersOpen by remember(state.itemId, chapters) { mutableStateOf(false) }
    var scrubFraction by remember(state.itemId) { mutableStateOf<Float?>(null) }
    TvPlaybackIdleEffect(
        state,
        controls,
        scrubFraction != null || settingsOpen || browser.open || chaptersOpen || markerFocus.active,
        touchExplorationEnabled
    )
    LaunchedEffect(controls.visible, if (transport) TvPlaybackUiPhase.Ready else state.phase) {
        if (settingsOpen || browser.open || chaptersOpen) return@LaunchedEffect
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
            TvPlaybackUiPhase.Buffering -> {
                if (revealSkip && skip != null) {
                    markerFocus.skip.requestFocus()
                    revealSkip = false
                } else {
                    playPauseFocus.requestFocus()
                }
            }
            TvPlaybackUiPhase.Ended -> replayFocus.requestFocus()
            is TvPlaybackUiPhase.Failed -> Unit
        }
    }
    val interact: () -> Unit = { controls.onInteraction() }
    val media = playbackMediaColors()
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(media.backdrop)
            .focusRequester(rootFocus)
            .tvPlayerRemote(state, controls, onTogglePlayPause, onSeek) {
                revealSkip = skip != null
            }
            .focusable(enabled = !controls.visible)
    ) {
        playerSurface(Modifier.matchParentSize())
        // Reserve room for the remote focus scale outside the resting bounds.
        val horizontal = maxWidth * MarinerSpacing.TV_OVERSCAN_INSET_FRACTION + MarinerSpacing.xs
        val vertical = maxHeight * MarinerSpacing.TV_OVERSCAN_INSET_FRACTION + MarinerSpacing.xs
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (controls.visible) {
                TvPlaybackHeader(
                    state,
                    horizontal,
                    vertical,
                    closeFocus,
                    settingsFocus,
                    if (canConfigure) {
                        {
                            interact()
                            settingsOpen = true
                        }
                    } else {
                        null
                    }
                ) {
                    interact()
                    onClose()
                }
                if (episodes != null && showEpisodes) {
                    TvEpisodeActions(
                        episodes,
                        browser,
                        state.phase == TvPlaybackUiPhase.Ended,
                        episodeFocus,
                        closeFocus,
                        onEpisode,
                        Modifier.padding(horizontal = horizontal)
                    )
                }
            }
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f)
                    .padding(horizontal = horizontal),
                contentAlignment = Alignment.Center
            ) {
                TvPlaybackStatus(state.phase, replayFocus, onReplay, onRetry) {
                    if (episodes != null) TvNextUp(episodes, browser, replayFocus, onEpisode)
                }
            }
            if (transport) {
                TvMarkerActions(
                    chapters,
                    skip,
                    markerFocus,
                    playPauseFocus,
                    controls.visible,
                    Modifier.padding(
                        horizontal = horizontal,
                        vertical = if (controls.visible) MarinerSpacing.sm else vertical
                    ),
                    open = {
                        interact()
                        chaptersOpen = true
                    },
                    select = {
                        interact()
                        onMarker(it)
                    }
                )
            }
            if (controls.visible && transport) {
                TvPlaybackControlBar(
                    state = state,
                    horizontalInset = horizontal,
                    bottomInset = vertical,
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
                    markerFocus = when {
                        skip != null -> markerFocus.skip
                        chapters -> markerFocus.chapters
                        else -> FocusRequester.Default
                    },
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
        if (chaptersOpen) {
            TvChapterBrowser(state.markers) { marker ->
                chaptersOpen = false
                interact()
                markerFocus.chapters.requestFocus()
                marker?.let(onMarker)
            }
        }
        if (settingsOpen) {
            TvPlaybackSettings(state.nativeOptions, onNativeOption) {
                settingsOpen = false
                interact()
                settingsFocus.requestFocus()
            }
        }
        if (episodes != null && browser.open) {
            TvEpisodeBrowser(episodes.navigation, browser, onEpisode) {
                episodes.navigation.close()
                interact()
                if (showEpisodes) episodeFocus.requestFocus()
            }
        }
    }
}
