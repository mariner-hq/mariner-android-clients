package blue.mariner.mariner.tv

import blue.mariner.mariner.core.api.HlsSessionResponse

internal fun pendingHlsGateway(positionSeconds: Double = 30.0, durationSeconds: Double = 120.0) =
    FakeTvGateway().apply {
        technicalInfoHandler = { sampleTvTechnicalInfo(probeState = "pending") }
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
