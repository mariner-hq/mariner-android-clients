package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.EpisodeNavigationState
import blue.mariner.mariner.core.playback.NativeOption
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackReason

/** User-visible playback lifecycle phase, including buffering once ready. */
sealed interface PlaybackUiPhase {
    data object Idle : PlaybackUiPhase

    data object Loading : PlaybackUiPhase

    data object Ready : PlaybackUiPhase

    data object Buffering : PlaybackUiPhase

    data object Ended : PlaybackUiPhase

    data class Failed(val message: String) : PlaybackUiPhase
}

/** Paused saved-position prompt shown before playback starts. */
data class PlaybackResumePromptUi(val positionMs: Long, val durationMs: Long)

/** Immutable state for the playback screen; never contains media URLs or tokens. */
data class PlaybackUiState(
    val itemId: String = "",
    val title: String = "",
    val phase: PlaybackUiPhase = PlaybackUiPhase.Idle,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val mode: PlaybackMode? = null,
    val reason: PlaybackReason? = null,
    val isFallback: Boolean = false,
    val hdrRequested: Boolean = false,
    val deliveredMode: String? = null,
    val isLocal: Boolean = false,
    val extras: PlaybackExtrasUi = PlaybackExtrasUi(),
    val resumePrompt: PlaybackResumePromptUi? = null,
    val nativeOptions: List<NativeOption> = emptyList(),
    val episodes: EpisodeNavigationState = EpisodeNavigationState(),
    val advanceMusic: Boolean = false
)

internal fun playbackUiState(
    itemId: String?,
    title: String,
    phase: PlaybackPhase,
    buffering: Boolean,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    mode: PlaybackMode?,
    reason: PlaybackReason?,
    hdrRequested: Boolean,
    deliveredMode: String?,
    isLocal: Boolean = false,
    extras: PlaybackExtrasUi = PlaybackExtrasUi(),
    resumePrompt: PlaybackResumePromptUi? = null
): PlaybackUiState {
    val uiPhase = when (phase) {
        PlaybackPhase.Idle -> PlaybackUiPhase.Idle
        PlaybackPhase.Loading -> PlaybackUiPhase.Loading
        PlaybackPhase.Ready -> if (buffering) PlaybackUiPhase.Buffering else PlaybackUiPhase.Ready
        PlaybackPhase.Ended -> PlaybackUiPhase.Ended
        is PlaybackPhase.Failed -> PlaybackUiPhase.Failed(phase.message)
    }
    val clampedPosition = if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs
    return PlaybackUiState(
        itemId = itemId.orEmpty(),
        title = title,
        phase = uiPhase,
        positionMs = clampedPosition,
        durationMs = durationMs,
        isPlaying = isPlaying,
        mode = mode,
        reason = reason,
        isFallback = reason == PlaybackReason.PlaybackError,
        hdrRequested = hdrRequested,
        deliveredMode = deliveredMode,
        isLocal = isLocal,
        extras = extras,
        resumePrompt = resumePrompt
    )
}
