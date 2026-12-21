package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaRequest
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.offline.OfflineLocalCopy
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackSource
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import blue.mariner.mariner.offline.OfflineLocalPlaybackState
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway

/**
 * Production playback gateway wrapping the live authenticated API client.
 *
 * The client's scoped [blue.mariner.mariner.core.api.MediaRequestResolver] was
 * built from the current session, so media URLs and headers stay inside core:api
 * and follow the live credential fence on sign-out, expiry and account switch.
 * Header values never leave this boundary except inside [PlaybackMediaRequest].
 */
class SessionPlaybackGateway(
    private val sessionGateway: SessionGateway,
    private val offlineDownloadsGateway: OfflineDownloadsGateway
) : PlaybackGateway {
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

    override suspend fun hlsPlaylistStatus(masterPlaylistUrl: String): Int =
        authenticatedClient().hlsPlaylistStatus(masterPlaylistUrl)

    override fun directMediaRequest(itemId: String, startSeconds: Double?): PlaybackMediaRequest {
        val client = authenticatedClient()
        val request = client.mediaRequests.streamRequest(
            itemId = itemId,
            startSeconds = startSeconds
        )
        return request.toPlaybackMediaRequest(PlaybackMode.Direct, client)
    }

    override fun hlsMediaRequest(masterPlaylistUrl: String): PlaybackMediaRequest {
        val client = authenticatedClient()
        val request = client.mediaRequests.hlsPlaylistRequest(masterPlaylistUrl)
        return request.toPlaybackMediaRequest(PlaybackMode.Hls, client)
    }

    override suspend fun localCopy(itemId: String): OfflineLocalCopy? {
        val session = sessionGateway.session.value ?: return null
        return offlineDownloadsGateway.localCopy(session, itemId)
    }

    override suspend fun localResume(itemId: String): OfflineLocalPlaybackState? {
        val session = sessionGateway.session.value ?: return null
        return offlineDownloadsGateway.localResume(session, itemId)
    }

    override suspend fun saveLocalResume(
        itemId: String,
        positionSeconds: Double,
        durationSeconds: Double?,
        completed: Boolean,
        expectedAccount: PlaybackLocalAccount?
    ): Boolean {
        val session = sessionGateway.session.value ?: return false
        if (expectedAccount == null) return false
        val active = AccountIdentity.from(session)
        if (active.serverUrl != expectedAccount.serverUrl ||
            active.userId != expectedAccount.userId
        ) {
            return false
        }
        return offlineDownloadsGateway.saveLocalResume(
            session,
            itemId,
            positionSeconds,
            durationSeconds,
            completed
        )
    }

    override suspend fun reconcileLocalCopies() {
        val session = sessionGateway.session.value ?: return
        offlineDownloadsGateway.restoreLocalCatalogue(session)
    }

    override fun localMediaRequest(copy: OfflineLocalCopy): PlaybackMediaRequest =
        PlaybackMediaRequest(
            source = PlaybackSource(
                url = copy.file.toURI().toString(),
                mode = PlaybackMode.Direct
            ),
            headers = emptyMap(),
            httpClient = null
        )

    private fun authenticatedClient(): MarinerApiClient =
        sessionGateway.authenticatedClient() ?: throw MarinerError.Unauthorized()

    private fun MediaRequest.toPlaybackMediaRequest(
        mode: PlaybackMode,
        client: MarinerApiClient
    ): PlaybackMediaRequest = PlaybackMediaRequest(
        source = PlaybackSource(url = urlString, mode = mode),
        headers = emptyMap(),
        httpClient = client.mediaRequests.mediaHttpClient()
    )
}
