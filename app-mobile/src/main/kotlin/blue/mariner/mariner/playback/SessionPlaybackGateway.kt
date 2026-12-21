package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaRequest
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackSource
import blue.mariner.mariner.session.SessionGateway

/**
 * Production playback gateway wrapping the live authenticated API client.
 *
 * The client's scoped [blue.mariner.mariner.core.api.MediaRequestResolver] was
 * built from the current session, so media URLs and headers stay inside core:api
 * and follow the live credential fence on sign-out, expiry and account switch.
 * Header values never leave this boundary except inside [PlaybackMediaRequest].
 */
class SessionPlaybackGateway(private val sessionGateway: SessionGateway) : PlaybackGateway {
    override suspend fun technicalInfo(itemId: String): TechnicalInfoResponse =
        authenticatedClient().technicalInfo(itemId)

    override suspend fun playbackState(itemId: String): PlaybackStateResponse? =
        authenticatedClient().playbackState(itemId)

    override suspend fun updatePlaybackState(
        itemId: String,
        request: PlaybackUpdateRequest
    ): PlaybackStateResponse? = authenticatedClient().updatePlaybackState(itemId, request)

    override suspend fun startHlsSession(
        itemId: String,
        startSeconds: Double?,
        clientSessionId: String?,
        subtitleTrackId: String?,
        hdr: Boolean?
    ): HlsSessionResponse = authenticatedClient().startHlsSession(
        itemId = itemId,
        startSeconds = startSeconds,
        clientSessionId = clientSessionId,
        subtitleTrackId = subtitleTrackId,
        hdr = hdr
    )

    override suspend fun endHlsSession(sessionId: String, clientSessionId: String?) {
        authenticatedClient().endHlsSession(sessionId, clientSessionId)
    }

    override fun directMediaRequest(itemId: String): PlaybackMediaRequest {
        val request = authenticatedClient().mediaRequests.streamRequest(itemId)
        return request.toPlaybackMediaRequest(PlaybackMode.Direct)
    }

    override fun hlsMediaRequest(masterPlaylistUrl: String): PlaybackMediaRequest {
        val request = authenticatedClient().mediaRequests.hlsPlaylistRequest(masterPlaylistUrl)
        return request.toPlaybackMediaRequest(PlaybackMode.Hls)
    }

    private fun authenticatedClient(): MarinerApiClient =
        sessionGateway.authenticatedClient() ?: throw MarinerError.Unauthorized()

    private fun MediaRequest.toPlaybackMediaRequest(mode: PlaybackMode): PlaybackMediaRequest =
        PlaybackMediaRequest(
            source = PlaybackSource(url = urlString, mode = mode),
            headers = headers
        )
}
