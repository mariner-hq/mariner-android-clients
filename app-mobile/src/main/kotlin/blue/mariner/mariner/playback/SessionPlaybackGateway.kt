package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaRequest
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.api.SubtitleDownloadRequest
import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.offline.OfflineLocalCopy
import blue.mariner.mariner.core.playback.ApiEpisodeNavigationGateway
import blue.mariner.mariner.core.playback.PlaybackMarkersResponse
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.core.playback.PlaybackSource
import blue.mariner.mariner.core.playback.PlaybackSubtitleConfiguration
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.PlaybackTrickplayManifest
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.core.playback.toPlaybackMarkersResponse
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import blue.mariner.mariner.offline.OfflineLocalPlaybackState
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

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
    private val offlineDownloadsGateway: OfflineDownloadsGateway,
    private val invalidations: ViewerInvalidationBus = ViewerInvalidationBus()
) : PlaybackGateway {
    private val changeSignals = MutableSharedFlow<SubtitleTrackChange>(extraBufferCapacity = 8)

    override val subtitleTrackChanges: Flow<SubtitleTrackChange> = changeSignals

    override fun onProgressAccepted() {
        invalidations.signal(setOf(ViewerInvalidationTarget.Home))
    }

    override suspend fun technicalInfo(itemId: String): TechnicalInfoResponse =
        authenticatedClient().technicalInfo(itemId)

    override suspend fun playbackSync(itemId: String, launch: Boolean): PlaybackSyncResponse? =
        authenticatedClient().playbackSync(itemId, launch)

    override suspend fun updatePlaybackSync(
        itemId: String,
        request: PlaybackSyncRequest
    ): PlaybackSyncResponse = authenticatedClient().updatePlaybackSync(itemId, request)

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

    override suspend fun startHlsSessionOwned(
        itemId: String,
        startSeconds: Double?,
        clientSessionId: String?,
        subtitleTrackId: String?,
        hdr: Boolean?,
        playbackSync: Boolean,
        audioIndex: Long?
    ): PlaybackHlsSessionStart {
        val owner = sessionGateway.currentSignOutFence() ?: throw MarinerError.Unauthorized()
        val client = authenticatedClient()
        if (sessionGateway.currentSignOutFence() != owner) throw MarinerError.Unauthorized()
        val response = client.startHlsSession(
            itemId = itemId,
            startSeconds = startSeconds,
            clientSessionId = clientSessionId,
            subtitleTrackId = subtitleTrackId,
            hdr = hdr,
            playbackSync = playbackSync,
            audioIndex = audioIndex
        )
        return PlaybackHlsSessionStart(
            response = response,
            cleanup = PlaybackHlsCleanup { sessionId, cleanupClientSessionId ->
                // The exact start-generation client must still be the live authenticated
                // client. A sign-out, switch, expiry or same-user re-login replaces the
                // client or removes it, so cleanup skips instead of borrowing replacement
                // credentials or going out anonymous.
                if (sessionGateway.currentSignOutFence() == owner &&
                    sessionGateway.authenticatedClient() === client
                ) {
                    client.endHlsSession(sessionId, cleanupClientSessionId)
                }
            }
        )
    }

    override suspend fun endHlsSession(sessionId: String, clientSessionId: String?) {
        authenticatedClient().endHlsSession(sessionId, clientSessionId)
    }

    override suspend fun hlsPlaylistStatus(masterPlaylistUrl: String): Int =
        authenticatedClient().hlsPlaylistStatus(masterPlaylistUrl)

    override suspend fun subtitles(itemId: String): List<PlaybackSubtitleTrack> =
        authenticatedClient().subtitles(itemId).mapNotNull { it.toPlaybackSubtitleTrack() }

    override suspend fun searchSubtitles(itemId: String): List<PlaybackSubtitleCandidate> =
        authenticatedClient().searchSubtitles(itemId)
            .mapNotNull { it.toPlaybackSubtitleCandidate() }

    override suspend fun previewSubtitle(itemId: String, request: SubtitleDownloadRequest): String =
        authenticatedClient().previewSubtitle(itemId, request)

    override suspend fun downloadSubtitle(
        itemId: String,
        request: SubtitleDownloadRequest
    ): PlaybackSubtitleTrack {
        val account = sessionGateway.currentSignOutFence()
        val response = authenticatedClient().downloadSubtitle(itemId, request)
        val track = response.toPlaybackSubtitleTrack()
            ?: throw MarinerError.Decoding(IllegalArgumentException("Invalid subtitle track"))
        notifyTracksChanged(itemId, account)
        return track
    }

    override suspend fun deleteSubtitle(itemId: String, trackId: String) {
        val account = sessionGateway.currentSignOutFence()
        authenticatedClient().deleteSubtitle(itemId, trackId)
        notifyTracksChanged(itemId, account)
    }

    override suspend fun markers(itemId: String): PlaybackMarkersResponse =
        authenticatedClient().markers(itemId).toPlaybackMarkersResponse()

    override suspend fun trickplay(itemId: String): PlaybackTrickplayManifest? {
        val response = try {
            authenticatedClient().trickplay(itemId)
        } catch (error: MarinerError.Server) {
            if (error.statusCode == 404) return null
            throw error
        }
        return response.toPlaybackTrickplayManifest()
    }

    override suspend fun nextUp(itemId: String): PlaybackNextUpResult {
        val item = authenticatedClient().nextUp(itemId)
            ?: return PlaybackNextUpResult.None
        return PlaybackNextUpResult.Available(item.toPlaybackNextUpItem())
    }

    override fun episodeNavigation(viewerId: String) =
        sessionGateway.authenticatedClient()?.let { ApiEpisodeNavigationGateway(it, viewerId) }

    override suspend fun nextUpDetails(itemId: String): PlaybackNextUpFetchResult =
        authenticatedClient().nextUp(itemId).toNextUpFetchResult()

    override fun subtitleMediaRequest(itemId: String, trackId: String): PlaybackScopedRequest {
        val request = authenticatedClient().mediaRequests.subtitleRequest(itemId, trackId)
        return PlaybackScopedRequest(request.urlString)
    }

    override suspend fun fetchSubtitleVtt(
        itemId: String,
        trackId: String,
        request: PlaybackScopedRequest,
        maxBytes: Int
    ): SubtitleVttFetchResult {
        val client = authenticatedClient()
        val expectedUrl = try {
            client.mediaRequests.subtitleRequest(itemId, trackId).urlString
        } catch (_: IllegalArgumentException) {
            return SubtitleVttFetchResult.Failed
        }
        if (request.urlString != expectedUrl) return SubtitleVttFetchResult.Failed
        val outcome = ScopedMediaFetcher.fetch(client, request, maxBytes) { type, subtype ->
            type == "text" && (subtype == "vtt" || subtype == "plain")
        }
        return when (outcome) {
            is ScopedFetchOutcome.Success ->
                SubtitleVttFetchResult.Success(String(outcome.bytes, Charsets.UTF_8))
            ScopedFetchOutcome.Missing -> SubtitleVttFetchResult.Missing
            ScopedFetchOutcome.TooLarge -> SubtitleVttFetchResult.TooLarge
            ScopedFetchOutcome.UnsupportedContentType ->
                SubtitleVttFetchResult.UnsupportedContentType
            ScopedFetchOutcome.Unauthorized -> SubtitleVttFetchResult.Unauthorized
            ScopedFetchOutcome.Failed -> SubtitleVttFetchResult.Failed
        }
    }

    override fun trickplaySpriteMediaRequest(itemId: String): PlaybackScopedRequest {
        val request = authenticatedClient().mediaRequests.trickplaySpriteRequest(itemId)
        return PlaybackScopedRequest(request.urlString)
    }

    override suspend fun fetchTrickplaySprite(
        itemId: String,
        request: PlaybackScopedRequest,
        maxBytes: Int
    ): TrickplaySpriteFetchResult {
        val client = authenticatedClient()
        val expectedUrl = try {
            client.mediaRequests.trickplaySpriteRequest(itemId).urlString
        } catch (_: IllegalArgumentException) {
            return TrickplaySpriteFetchResult.Failed
        }
        if (request.urlString != expectedUrl) return TrickplaySpriteFetchResult.Failed
        val outcome = ScopedMediaFetcher.fetch(client, request, maxBytes) { type, subtype ->
            type == "image" && (subtype == "jpeg" || subtype == "jpg" || subtype == "png")
        }
        return when (outcome) {
            is ScopedFetchOutcome.Success ->
                TrickplaySpriteFetchResult.Success(outcome.bytes)
            ScopedFetchOutcome.Missing -> TrickplaySpriteFetchResult.Missing
            ScopedFetchOutcome.TooLarge -> TrickplaySpriteFetchResult.TooLarge
            ScopedFetchOutcome.UnsupportedContentType ->
                TrickplaySpriteFetchResult.UnsupportedContentType
            ScopedFetchOutcome.Unauthorized -> TrickplaySpriteFetchResult.Unauthorized
            ScopedFetchOutcome.Failed -> TrickplaySpriteFetchResult.Failed
        }
    }

    override fun directMediaRequest(
        itemId: String,
        startSeconds: Double?,
        subtitleConfigurations: List<PlaybackSubtitleConfiguration>,
        playbackSync: Boolean
    ): PlaybackMediaRequest {
        val client = authenticatedClient()
        val request = client.mediaRequests.streamRequest(
            itemId = itemId,
            startSeconds = startSeconds,
            playbackSync = playbackSync
        )
        return request.toPlaybackMediaRequest(PlaybackMode.Direct, client, subtitleConfigurations)
    }

    override fun hlsMediaRequest(
        masterPlaylistUrl: String,
        subtitleConfigurations: List<PlaybackSubtitleConfiguration>
    ): PlaybackMediaRequest {
        val client = authenticatedClient()
        val request = client.mediaRequests.hlsPlaylistRequest(masterPlaylistUrl)
        return request.toPlaybackMediaRequest(PlaybackMode.Hls, client, subtitleConfigurations)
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
        if (expectedAccount.fence != null &&
            (
                sessionGateway.currentSignOutFence() != expectedAccount.fence ||
                    expectedAccount.writer == null
                )
        ) {
            return false
        }
        if (session.serverUrl != expectedAccount.serverUrl ||
            session.userId != expectedAccount.userId
        ) {
            return false
        }
        return offlineDownloadsGateway.saveLocalResume(
            session,
            itemId,
            positionSeconds,
            durationSeconds,
            completed,
            expectedAccount.writer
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

    private fun notifyTracksChanged(itemId: String, account: SessionSignOutFence?) {
        if (account == null || sessionGateway.currentSignOutFence() != account) return
        changeSignals.tryEmit(
            SubtitleTrackChange(itemId, account.serverUrl, account.userId)
        )
    }

    private fun MediaRequest.toPlaybackMediaRequest(
        mode: PlaybackMode,
        client: MarinerApiClient,
        subtitleConfigurations: List<PlaybackSubtitleConfiguration>
    ): PlaybackMediaRequest = PlaybackMediaRequest(
        source = PlaybackSource(url = urlString, mode = mode),
        headers = emptyMap(),
        httpClient = client.mediaRequests.mediaHttpClient(),
        subtitleConfigurations = subtitleConfigurations
    )
}
