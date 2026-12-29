package blue.mariner.mariner.playback

import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.playback.PlaybackEngineEvent
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState

internal fun hlsResponse(
    request: HlsStartRequest,
    sessionId: String,
    durationSeconds: Double = 100.0,
    masterUrl: String = "/api/v1/hls/$sessionId/master.m3u8"
): HlsSessionResponse = HlsSessionResponse(
    sessionId = sessionId,
    masterPlaylistUrl = masterUrl,
    activeTiers = listOf("720p"),
    durationSeconds = durationSeconds,
    startSeconds = request.startSeconds ?: 0.0,
    deliveredMode = "sdr_tone_mapped"
)

internal fun hlsGateway(
    startedAtSeconds: Double = 10.0,
    durationSeconds: Double = 100.0
): FakePlaybackGateway = FakePlaybackGateway().apply {
    technicalInfoHandler = { sampleTechnicalInfo(probeState = "pending") }
    playbackStateHandler = {
        samplePlaybackState(positionSeconds = startedAtSeconds, durationSeconds = durationSeconds)
    }
}

internal fun PlaybackTestRule.readerViewModel(
    gateway: FakePlaybackGateway,
    engine: FakePlaybackEngine,
    session: FakeSessionGateway = FakeSessionGateway(),
    timing: PlaybackTiming = testPlaybackTiming
): PlaybackViewModel = createPlaybackViewModel(
    context = ApplicationProvider.getApplicationContext(),
    gateway = gateway,
    engine = engine,
    session = session,
    timing = timing,
    clientSessionIdProvider = sequentialClientSessionIds(prefix = "client-")
)

internal suspend fun PlaybackViewModel.readyFirstSource(engine: FakePlaybackEngine) {
    awaitCondition { engine.prepares.size == 1 }
    engine.emit(PlaybackEngineEvent.Ready)
    uiState.awaitState { it.phase == PlaybackUiPhase.Ready }
}
