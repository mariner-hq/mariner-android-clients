package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.offline.OfflineLocalCopy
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

    /** Polls a server-scoped HLS master playlist URL and returns its HTTP status. */
    suspend fun hlsPlaylistStatus(masterPlaylistUrl: String): Int

    /** Builds the scoped direct-play media request for one item. */
    fun directMediaRequest(itemId: String, startSeconds: Double? = null): PlaybackMediaRequest

    /** Builds the scoped HLS playlist media request for one master playlist URL. */
    fun hlsMediaRequest(masterPlaylistUrl: String): PlaybackMediaRequest

    /** Returns the verified ready local copy for the active account, if any. */
    suspend fun localCopy(itemId: String): OfflineLocalCopy?

    /** Builds a header-free local file media request for a verified local copy. */
    fun localMediaRequest(copy: OfflineLocalCopy): PlaybackMediaRequest
}
