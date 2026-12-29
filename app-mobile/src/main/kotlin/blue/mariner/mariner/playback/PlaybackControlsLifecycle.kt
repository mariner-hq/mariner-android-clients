package blue.mariner.mariner.playback

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

/**
 * Connects the controls session to the playback item lifecycle, settings
 * visibility and Android foreground state without leaking input holds.
 */
@Composable
internal fun PlaybackControlsLifecycle(
    session: PlaybackControlsSession,
    ownerKey: Any,
    active: Boolean,
    showSettings: Boolean,
    previewVisible: Boolean,
    onClearPreview: () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentPreviewVisible by rememberUpdatedState(previewVisible)
    val currentOnClearPreview by rememberUpdatedState(onClearPreview)

    LaunchedEffect(session, ownerKey, active, showSettings) {
        session.onState(
            ownerKey = ownerKey,
            active = active,
            showSettings = showSettings,
            previewVisible = currentPreviewVisible,
            onClearPreview = currentOnClearPreview
        )
    }
    DisposableEffect(session, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> session.onForeground()
                Lifecycle.Event.ON_STOP -> session.onBackground(
                    previewVisible = currentPreviewVisible,
                    onClearPreview = currentOnClearPreview
                )
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        val started = lifecycleOwner.lifecycle.currentState
            .isAtLeast(Lifecycle.State.STARTED)
        session.setForeground(started)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            session.onDispose(
                previewVisible = currentPreviewVisible,
                onClearPreview = currentOnClearPreview
            )
        }
    }
}

@Composable
internal fun PlaybackControlsIdleEffect(
    controls: PlaybackControlsVisibility,
    eligible: Boolean,
    touchExplorationEnabled: Boolean,
    fallbackNotice: Boolean
) {
    val accessibilityManager = LocalAccessibilityManager.current
    val timeoutMs = remember(
        fallbackNotice,
        accessibilityManager,
        touchExplorationEnabled
    ) {
        val baseTimeoutMs = if (fallbackNotice) {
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
    LaunchedEffect(
        controls,
        eligible,
        touchExplorationEnabled,
        fallbackNotice,
        timeoutMs,
        controls.revision
    ) {
        controls.update(
            eligible = eligible,
            touchExplorationEnabled = touchExplorationEnabled,
            fallbackNotice = fallbackNotice,
            timeoutMs = timeoutMs
        )
        while (controls.canAutoHide) {
            val remaining = controls.remainingIdleMs()
            if (remaining > 0L) {
                delay(remaining)
            } else {
                controls.onIdleTimeout()
            }
        }
    }
}

@Composable
internal fun PlaybackScrollHoldEffect(
    session: PlaybackControlsSession,
    topScrollState: ScrollState,
    bottomScrollState: ScrollState
) {
    LaunchedEffect(session, topScrollState, bottomScrollState) {
        try {
            snapshotFlow {
                topScrollState.isScrollInProgress || bottomScrollState.isScrollInProgress
            }.collect { scrolling ->
                session.input.setScrollHeld(scrolling)
            }
        } finally {
            session.input.setScrollHeld(false)
        }
    }
}

@Composable
internal fun PlaybackControlsFocusEffects(
    session: PlaybackControlsSession,
    controlsVisible: Boolean,
    showSettings: Boolean,
    active: Boolean,
    rootHasFocus: Boolean,
    overlayHasFocus: Boolean,
    revealFocusRequester: FocusRequester,
    playPauseFocusRequester: FocusRequester
) {
    val foreground = session.controls.isForegrounded
    LaunchedEffect(session, rootHasFocus, overlayHasFocus, showSettings, foreground) {
        if (!rootHasFocus || !foreground) {
            session.onFocusLost()
        }
        session.input.setFocusHeld(
            rootHasFocus && !overlayHasFocus && !showSettings && foreground
        )
    }
    LaunchedEffect(session, controlsVisible, showSettings, session.revealFocusRequested, active) {
        if (!showSettings) {
            if (!controlsVisible) {
                revealFocusRequester.requestFocus()
            } else if (session.revealFocusRequested) {
                if (active) {
                    playPauseFocusRequester.requestFocus()
                }
                session.onRevealFocusHandled()
            }
        }
    }
}
