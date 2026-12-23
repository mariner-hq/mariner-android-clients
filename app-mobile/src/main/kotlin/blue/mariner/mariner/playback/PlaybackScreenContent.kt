package blue.mariner.mariner.playback

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.playback.PlaybackMarkerKind

@Composable
internal fun PlaybackScreenContent(
    state: PlaybackUiState,
    callbacks: PlaybackScreenCallbacks,
    controls: PlaybackControlsVisibility,
    touchExplorationEnabled: Boolean,
    modifier: Modifier = Modifier,
    playerSurface: @Composable (Modifier) -> Unit = { surfaceModifier -> Box(surfaceModifier) },
    videoBounds: Rect? = null
) {
    val media = playbackMediaColors()
    PlaybackScopedSystemBars(backdrop = media.backdrop)
    val focusManager = LocalFocusManager.current
    val session = remember(controls) { PlaybackControlsSession(controls) }
    var showSettings by rememberSaveable(state.itemId) { mutableStateOf(false) }
    var topChromeHeightPx by remember(state.itemId) { mutableIntStateOf(0) }
    var bottomChromeHeightPx by remember(state.itemId) { mutableIntStateOf(0) }
    var hiddenSkipHeightPx by remember(state.itemId) { mutableIntStateOf(0) }
    val topScrollState = remember(state.itemId) { ScrollState(0) }
    val bottomScrollState = remember(state.itemId) { ScrollState(0) }
    val active = state.resumePrompt == null &&
        (state.phase == PlaybackUiPhase.Ready || state.phase == PlaybackUiPhase.Buffering)

    val closeSettings: () -> Unit = {
        showSettings = false
        focusManager.clearFocus()
        controls.onInteraction()
    }
    val actions = playbackScreenActions(callbacks, controls) {
        showSettings = true
        focusManager.clearFocus()
    }

    BackHandler(enabled = showSettings, onBack = closeSettings)
    PlaybackControlsLifecycle(
        session = session,
        ownerKey = state.itemId,
        active = active,
        showSettings = showSettings,
        previewVisible = state.extras.trickplayPreview != null,
        onClearPreview = callbacks.onClearTrickplayPreview
    )

    val activeSkipMarker = state.extras.activeSkipMarker
    val skipActionMarker = if (
        active &&
        state.extras.available &&
        activeSkipMarker != null &&
        activeSkipMarker.kind != PlaybackMarkerKind.Chapter
    ) {
        activeSkipMarker
    } else {
        null
    }
    var announcedSkipMarker by remember(state.itemId) {
        mutableStateOf<PlaybackSkipUi?>(null)
    }
    LaunchedEffect(controls, skipActionMarker) {
        if (skipActionMarker != null && skipActionMarker != announcedSkipMarker) {
            controls.onInteraction()
        }
        announcedSkipMarker = skipActionMarker
    }

    val autoHideEligible = state.phase == PlaybackUiPhase.Ready &&
        state.isPlaying &&
        !showSettings &&
        state.resumePrompt == null
    val accessibilityManager = LocalAccessibilityManager.current
    val controlsTimeoutMs = remember(
        state.isFallback,
        accessibilityManager,
        touchExplorationEnabled
    ) {
        val baseTimeoutMs = if (state.isFallback) {
            PlaybackControlsVisibility.FALLBACK_NOTICE_TIMEOUT_MS
        } else {
            PlaybackControlsVisibility.DEFAULT_IDLE_TIMEOUT_MS
        }
        accessibilityManager?.calculateRecommendedTimeoutMillis(
            originalTimeoutMillis = baseTimeoutMs,
            containsIcons = true,
            containsText = true,
            containsControls = true
        ) ?: baseTimeoutMs
    }
    PlaybackControlsIdleEffect(
        controls = controls,
        eligible = autoHideEligible,
        touchExplorationEnabled = touchExplorationEnabled,
        fallbackNotice = state.isFallback,
        timeoutMs = controlsTimeoutMs
    )
    PlaybackScrollHoldEffect(session, topScrollState, bottomScrollState)

    val controlsVisible = controls.visible
    val revealFocusRequester = remember(session) { FocusRequester() }
    val playPauseFocusRequester = remember(session) { FocusRequester() }
    val revealDescription = stringResource(R.string.playback_controlsShow)
    var rootHasFocus by remember(state.itemId) { mutableStateOf(false) }
    var overlayHasFocus by remember(state.itemId) { mutableStateOf(false) }
    val overlayAcceptsFocus = !controlsVisible ||
        (session.input.hasKeyboardHold && overlayHasFocus)
    val keyHandler: (KeyEvent) -> Boolean = { event ->
        when (event.type) {
            KeyEventType.KeyDown -> session.handleKeyDown(event.key)
            KeyEventType.KeyUp -> session.handleKeyUp(event.key)
            else -> false
        }
    }
    PlaybackControlsFocusEffects(
        session = session,
        controlsVisible = controlsVisible,
        showSettings = showSettings,
        active = active,
        rootHasFocus = rootHasFocus,
        overlayHasFocus = overlayHasFocus,
        revealFocusRequester = revealFocusRequester,
        playPauseFocusRequester = playPauseFocusRequester
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(media.backdrop)
            .onFocusChanged { rootHasFocus = it.hasFocus }
            .pointerInput(session) {
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.any { it.pressed }) {
                                session.input.touchDown()
                            } else {
                                session.input.touchUp()
                            }
                        }
                    }
                } finally {
                    session.input.touchUp()
                }
            }
            .onPointerCancel { session.input.touchUp() }
            .onPreviewKeyEvent(keyHandler)
    ) {
        val density = LocalDensity.current
        val landscape = maxWidth > maxHeight
        val compactHeight = maxHeight < COMPACT_HEIGHT_THRESHOLD
        val topMaxHeight = maxHeight * if (landscape) 0.45f else 0.5f
        val bottomMaxHeight = maxHeight * if (landscape) 0.5f else 0.55f
        val topClearance = with(density) {
            if (controlsVisible && topChromeHeightPx > 0) topChromeHeightPx.toDp() else 0.dp
        }
        val bottomClearance = with(density) {
            when {
                controlsVisible && active && bottomChromeHeightPx > 0 ->
                    bottomChromeHeightPx.toDp()
                !controlsVisible && skipActionMarker != null && hiddenSkipHeightPx > 0 ->
                    hiddenSkipHeightPx.toDp() + MarinerSpacing.md
                else -> 0.dp
            }
        }
        val controlSubtitleBottomPadding = with(density) {
            when {
                controlsVisible && active && bottomChromeHeightPx > 0 -> {
                    bottomChromeHeightPx.toDp() +
                        if (compactHeight) 0.dp else MarinerSpacing.sm
                }
                !controlsVisible && skipActionMarker != null && hiddenSkipHeightPx > 0 ->
                    hiddenSkipHeightPx.toDp() + MarinerSpacing.md + MarinerSpacing.sm
                else -> MarinerSpacing.md
            }
        }
        val videoSubtitleBottomPadding = with(density) {
            val bounds = videoBounds
            if (bounds != null && bounds.height > 0f) {
                val safeBottomInsetPx = WindowInsets.safeDrawing.getBottom(this)
                val safeContentBottomPx = constraints.maxHeight - safeBottomInsetPx
                val gapPx = MarinerSpacing.sm.toPx()
                (safeContentBottomPx - bounds.bottom + gapPx)
                    .coerceAtLeast(0f)
                    .toDp()
            } else {
                null
            }
        }
        val subtitleBottomPadding = if (videoSubtitleBottomPadding != null) {
            maxOf(controlSubtitleBottomPadding, videoSubtitleBottomPadding)
        } else {
            controlSubtitleBottomPadding
        }
        playerSurface(Modifier.matchParentSize())
        Box(
            modifier = Modifier
                .matchParentSize()
                .onFocusChanged { overlayHasFocus = it.hasFocus }
                .onPreviewKeyEvent(keyHandler)
                .pointerInput(controls) {
                    detectTapGestures { controls.onInteraction() }
                }
                .then(
                    if (overlayAcceptsFocus) {
                        Modifier
                            .focusRequester(revealFocusRequester)
                            .focusable()
                            .then(
                                if (!controlsVisible) {
                                    Modifier.semantics {
                                        contentDescription = revealDescription
                                        onClick(label = revealDescription) {
                                            controls.onInteraction()
                                            true
                                        }
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    } else {
                        Modifier
                    }
                )
        )
        PlaybackStatusOverlays(
            state = state,
            actions = actions,
            topClearance = topClearance,
            bottomClearance = bottomClearance,
            modifier = Modifier.matchParentSize()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .safeDrawingPadding()
                .padding(top = topClearance, bottom = subtitleBottomPadding),
            contentAlignment = Alignment.BottomCenter
        ) {
            PlaybackSubtitleOverlay(
                text = state.extras.subtitleOverlayText,
                compact = compactHeight
            )
        }
        if (!controlsVisible && skipActionMarker != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .safeDrawingPadding()
                    .padding(MarinerSpacing.md),
                contentAlignment = Alignment.BottomEnd
            ) {
                PlaybackSkipAction(
                    marker = skipActionMarker,
                    onSkip = actions.extras.onSkipMarker,
                    modifier = Modifier.onSizeChanged { hiddenSkipHeightPx = it.height }
                )
            }
        }
        if (controlsVisible) {
            PlaybackTopChrome(
                state = state,
                actions = actions,
                showSettingsAction = !showSettings &&
                    (active || state.phase == PlaybackUiPhase.Loading),
                maxHeight = topMaxHeight,
                scrollState = topScrollState,
                onContentHeightChanged = { topChromeHeightPx = it },
                modifier = Modifier.align(Alignment.TopCenter)
            )
            if (active) {
                PlaybackBottomChrome(
                    state = state,
                    actions = actions,
                    scrubFraction = session.scrub.fraction,
                    onScrubStart = { session.scrub.start() },
                    onScrubChange = { value ->
                        session.scrub.change(
                            value = value,
                            active = active,
                            durationMs = state.durationMs,
                            trickplayAvailable = state.extras.available &&
                                state.extras.trickplayAvailable,
                            onPreviewTrickplay = callbacks.onPreviewTrickplay
                        )
                    },
                    onScrubCommit = { value ->
                        session.scrub.commit(
                            value = value,
                            active = active,
                            durationMs = state.durationMs,
                            onSeek = callbacks.onSeek,
                            onClearPreview = callbacks.onClearTrickplayPreview
                        )
                    },
                    onScrubCancel = {
                        session.scrub.cancel(
                            previewVisible = state.extras.trickplayPreview != null,
                            onClearPreview = callbacks.onClearTrickplayPreview
                        )
                    },
                    playPauseFocusRequester = playPauseFocusRequester,
                    scrollState = bottomScrollState,
                    maxHeight = bottomMaxHeight,
                    onContentHeightChanged = { bottomChromeHeightPx = it },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
        if (showSettings) {
            PlaybackSettingsSheet(
                state = state,
                controlsEnabled = active,
                onClose = closeSettings,
                onSelectSubtitle = callbacks.onSelectSubtitle,
                onReloadSubtitles = callbacks.onReloadSubtitles,
                onManageSubtitles = callbacks.onManageSubtitles,
                onSeekChapter = callbacks.onSeekChapter
            )
        }
    }
}

private val COMPACT_HEIGHT_THRESHOLD = 480.dp
