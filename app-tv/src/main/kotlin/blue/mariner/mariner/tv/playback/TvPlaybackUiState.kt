package blue.mariner.mariner.tv.playback

import blue.mariner.mariner.core.playback.NativeOption
import blue.mariner.mariner.core.playback.PlaybackAudioSelection
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackPhase
import blue.mariner.mariner.core.playback.PlaybackReason

/** User-visible TV playback phase including buffering once ready. */
sealed interface TvPlaybackUiPhase {
    data object Idle : TvPlaybackUiPhase

    data object Loading : TvPlaybackUiPhase

    data object Ready : TvPlaybackUiPhase

    data object Buffering : TvPlaybackUiPhase

    data object Ended : TvPlaybackUiPhase

    data class Failed(val message: String) : TvPlaybackUiPhase
}

/** Immutable TV playback state; never contains media URLs or tokens. */
data class TvPlaybackUiState(
    val itemId: String = "",
    val title: String = "",
    val phase: TvPlaybackUiPhase = TvPlaybackUiPhase.Idle,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val mode: PlaybackMode? = null,
    val reason: PlaybackReason? = null,
    val nativeOptions: List<NativeOption> = emptyList(),
    val markers: TvMarkerState = TvMarkerState()
) {
    val isFallback: Boolean
        get() = reason == PlaybackReason.PlaybackError &&
            when (phase) {
                TvPlaybackUiPhase.Loading,
                TvPlaybackUiPhase.Ready,
                TvPlaybackUiPhase.Buffering -> true
                TvPlaybackUiPhase.Idle,
                TvPlaybackUiPhase.Ended,
                is TvPlaybackUiPhase.Failed -> false
            }
}

internal fun tvPlaybackUiState(
    itemId: String?,
    title: String,
    phase: PlaybackPhase,
    buffering: Boolean,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    mode: PlaybackMode?,
    reason: PlaybackReason?,
    audio: PlaybackAudioSelection,
    markers: TvPlaybackMarkers
): TvPlaybackUiState {
    val uiPhase = when (phase) {
        PlaybackPhase.Idle -> TvPlaybackUiPhase.Idle
        PlaybackPhase.Loading -> TvPlaybackUiPhase.Loading
        PlaybackPhase.Ready -> if (buffering) {
            TvPlaybackUiPhase.Buffering
        } else {
            TvPlaybackUiPhase.Ready
        }
        PlaybackPhase.Ended -> TvPlaybackUiPhase.Ended
        is PlaybackPhase.Failed -> TvPlaybackUiPhase.Failed(phase.message)
    }
    val clampedPosition = if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs
    return TvPlaybackUiState(
        itemId = itemId.orEmpty(),
        title = title,
        phase = uiPhase,
        positionMs = clampedPosition,
        durationMs = durationMs,
        isPlaying = isPlaying,
        mode = mode,
        reason = reason,
        nativeOptions = if (phase == PlaybackPhase.Ready && mode == PlaybackMode.Hls) {
            audio.choices()
        } else {
            emptyList()
        },
        markers = if (phase == PlaybackPhase.Ready) {
            markers.snapshot(clampedPosition, durationMs)
        } else {
            TvMarkerState()
        }
    )
}
