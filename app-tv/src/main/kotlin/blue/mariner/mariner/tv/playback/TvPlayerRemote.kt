package blue.mariner.mariner.tv.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalAccessibilityManager
import kotlinx.coroutines.delay

/** A reveal key is consumed until release, even when focus moves to Play immediately. */
@Composable
internal fun Modifier.tvPlayerRemote(
    state: TvPlaybackUiState,
    controls: TvPlaybackControlsHolder,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onRevealUp: () -> Unit
): Modifier {
    var pendingRevealKey by remember(controls, state.itemId) { mutableStateOf<Key?>(null) }
    return onPreviewKeyEvent { event ->
        val key = event.key
        if (key == pendingRevealKey) {
            if (event.type == KeyEventType.KeyUp) pendingRevealKey = null
            return@onPreviewKeyEvent true
        }
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        if (!controls.visible && key.revealsTvPlaybackControlBar()) {
            pendingRevealKey = key
            if (key == Key.DirectionUp) onRevealUp()
            controls.onInteraction()
            return@onPreviewKeyEvent true
        }
        val mediaKey = key == Key.MediaPlayPause ||
            key == Key.MediaPlay ||
            key == Key.MediaPause ||
            key == Key.MediaRewind ||
            key == Key.MediaFastForward
        if (mediaKey && event.nativeKeyEvent.repeatCount > 0) return@onPreviewKeyEvent true
        if (mediaKey || controls.visible) controls.onInteraction()
        when (key) {
            Key.MediaPlayPause -> onTogglePlayPause()
            Key.MediaPlay -> if (!state.isPlaying) onTogglePlayPause()
            Key.MediaPause -> if (state.isPlaying) onTogglePlayPause()
            Key.MediaRewind -> onSeek(
                (state.positionMs - TV_PLAYBACK_SEEK_STEP_MS).coerceAtLeast(0L)
            )
            Key.MediaFastForward -> onSeek(state.positionMs + TV_PLAYBACK_SEEK_STEP_MS)
        }
        mediaKey
    }
}

private fun Key.revealsTvPlaybackControlBar(): Boolean = this == Key.DirectionUp ||
    this == Key.DirectionDown ||
    this == Key.DirectionLeft ||
    this == Key.DirectionRight ||
    this == Key.DirectionCenter ||
    this == Key.Enter ||
    this == Key.NumPadEnter

@Composable
internal fun TvPlaybackIdleEffect(
    state: TvPlaybackUiState,
    controls: TvPlaybackControlsHolder,
    scrubbing: Boolean,
    touchExplorationEnabled: Boolean
) {
    val accessibilityManager = LocalAccessibilityManager.current
    val autoHideEligible = state.phase == TvPlaybackUiPhase.Ready &&
        state.isPlaying &&
        !scrubbing
    val controlsTimeoutMs = remember(
        state.isFallback,
        accessibilityManager,
        touchExplorationEnabled
    ) {
        val baseTimeoutMs = if (state.isFallback) {
            TvPlaybackControlsHolder.FALLBACK_NOTICE_TIMEOUT_MS
        } else {
            TvPlaybackControlsHolder.DEFAULT_IDLE_TIMEOUT_MS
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
        autoHideEligible,
        touchExplorationEnabled,
        state.isFallback,
        controlsTimeoutMs
    ) {
        controls.update(
            eligible = autoHideEligible,
            touchExplorationEnabled = touchExplorationEnabled,
            fallbackNotice = state.isFallback,
            timeoutMs = controlsTimeoutMs
        )
    }
    LaunchedEffect(controls, controls.revision) {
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
