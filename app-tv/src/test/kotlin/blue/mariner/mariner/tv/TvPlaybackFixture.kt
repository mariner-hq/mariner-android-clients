package blue.mariner.mariner.tv

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.playback.PlaybackEngineEvent as TvPlaybackEngineEvent
import blue.mariner.mariner.tv.playback.TvPlaybackUiPhase
import blue.mariner.mariner.tv.playback.TvPlaybackUiState
import blue.mariner.mariner.tv.playback.TvPlaybackViewModel

internal suspend fun TvPlaybackViewModel.loadAndAwaitPrepare(
    engine: FakeTvPlaybackEngine,
    title: String,
    itemId: String = "item-1"
) {
    load(itemId, title)
    awaitTvCondition { engine.prepares.size == 1 }
}

internal suspend fun TvPlaybackViewModel.emitReadyAndAwaitState(
    engine: FakeTvPlaybackEngine
): TvPlaybackUiState {
    engine.emit(TvPlaybackEngineEvent.Ready)
    return uiState.awaitTvState { it.phase == TvPlaybackUiPhase.Ready }
}

internal fun pendingProbeGateway() = FakeTvGateway().apply {
    technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
}

internal fun pendingHlsGateway(positionSeconds: Double = 30.0, durationSeconds: Double = 120.0) =
    pendingProbeGateway().apply {
        playbackStateHandler = {
            sampleTvPlaybackState(
                positionSeconds = positionSeconds,
                durationSeconds = durationSeconds
            )
        }
        startHlsHandler = { request ->
            request.session("session-${startHlsRequests.size}", durationSeconds)
        }
    }

internal fun TvPlaybackTestHlsStart.session(id: String, duration: Double = 100.0) =
    HlsSessionResponse(
        sessionId = id,
        masterPlaylistUrl = "/api/v1/hls/$id/master.m3u8",
        activeTiers = listOf("720p"),
        durationSeconds = duration,
        startSeconds = startSeconds ?: 0.0
    )
