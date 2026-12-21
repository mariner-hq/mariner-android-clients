package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.playback.PlaybackMediaRequest

/** App-facing playback operations over the authenticated API and scoped media resolver. */
interface PlaybackGateway {
    suspend fun technicalInfo(itemId: String): TechnicalInfoResponse

    suspend fun playbackState(itemId: String): PlaybackStateResponse?

    suspend fun updatePlaybackState(
        itemId: String,
        request: PlaybackUpdateRequest
    ): PlaybackStateResponse?

    suspend fun startHlsSession(
        itemId: String,
        startSeconds: Double? = null,
        clientSessionId: String? = null,
        subtitleTrackId: String? = null,
        hdr: Boolean? = null
    ): HlsSessionResponse

    suspend fun endHlsSession(sessionId: String, clientSessionId: String? = null)

    /** Builds the scoped direct-play media request for one item. */
    fun directMediaRequest(itemId: String): PlaybackMediaRequest

    /** Builds the scoped HLS playlist media request for one master playlist URL. */
    fun hlsMediaRequest(masterPlaylistUrl: String): PlaybackMediaRequest
}
