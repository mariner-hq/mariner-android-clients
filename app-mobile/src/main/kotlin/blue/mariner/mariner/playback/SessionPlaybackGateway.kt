package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaRequest
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.api.SubtitleDownloadRequest
import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.offline.OfflineLocalCopy
import blue.mariner.mariner.core.playback.PlaybackMarkersResponse
import blue.mariner.mariner.core.playback.PlaybackMediaRequest
import blue.mariner.mariner.core.playback.PlaybackMode
import blue.mariner.mariner.core.playback.PlaybackNextUpResult
import blue.mariner.mariner.core.playback.PlaybackSource
import blue.mariner.mariner.core.playback.PlaybackSubtitleConfiguration
import blue.mariner.mariner.core.playback.PlaybackSubtitleTrack
import blue.mariner.mariner.core.playback.PlaybackTrickplayManifest
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import blue.mariner.mariner.offline.OfflineLocalPlaybackState
import blue.mariner.mariner.session.AccountIdentity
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
    private val offlineDownloadsGateway: OfflineDownloadsGateway
) : PlaybackGateway {
    private val changeSignals = MutableSharedFlow<SubtitleTrackChange>(extraBufferCapacity = 8)

    override val subtitleTrackChanges: Flow<SubtitleTrackChange> = changeSignals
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

    override suspend fun startHlsSessionOwned(
        itemId: String,
        startSeconds: Double?,
        clientSessionId: String?,
        subtitleTrackId: String?,
        hdr: Boolean?
    ): PlaybackHlsSessionStart {
        val owner = currentAccount()
        val client = authenticatedClient()
        if (owner == null || currentAccount() != owner) throw MarinerError.Unauthorized()
        val response = client.startHlsSession(
            itemId = itemId,
            startSeconds = startSeconds,
            clientSessionId = clientSessionId,
            subtitleTrackId = subtitleTrackId,
            hdr = hdr
        )
        return PlaybackHlsSessionStart(
            response = response,
            cleanup = object : PlaybackHlsCleanup {
                override fun isOwnerCurrent(): Boolean = isOwnerCurrent(owner)

                override suspend fun endHlsSession(sessionId: String, clientSessionId: String?) {
                    // The owner fence is checked before reading the live client. After a
                    // switch or sign-out the retained client carries no credentials, so
                    // issuing this DELETE would go out anonymous; after a switch the new
                    // client belongs to a different account. Neither is safe to send.
                    if (!isOwnerCurrent(owner)) return
                    val client = authenticatedClient()
                    if (!isOwnerCurrent(owner)) return
                    client.endHlsSession(sessionId, clientSessionId)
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
        val account = currentAccount()
        val response = authenticatedClient().downloadSubtitle(itemId, request)
        val track = response.toPlaybackSubtitleTrack()
            ?: throw MarinerError.Decoding(IllegalArgumentException("Invalid subtitle track"))
        notifyTracksChanged(itemId, account)
        return track
    }

    override suspend fun deleteSubtitle(itemId: String, trackId: String) {
        val account = currentAccount()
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

    override suspend fun nextUpDetails(itemId: String): PlaybackNextUpFetchResult {
        val item = authenticatedClient().nextUp(itemId)
            ?: return PlaybackNextUpFetchResult.None
        return PlaybackNextUpFetchResult.Available(
            PlaybackNextUpDetails(
                item = item.toPlaybackNextUpItem(),
                posterUrl = item.posterUrl,
                backdropUrl = item.backdropUrl,
                runtimeMinutes = item.runtime,
                episodeNumber = item.episodeNumber
            )
        )
    }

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
        subtitleConfigurations: List<PlaybackSubtitleConfiguration>
    ): PlaybackMediaRequest {
        val client = authenticatedClient()
        val request = client.mediaRequests.streamRequest(
            itemId = itemId,
            startSeconds = startSeconds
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

    private fun currentAccount(): AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)

    private fun isOwnerCurrent(owner: AccountIdentity?): Boolean =
        owner != null && currentAccount() == owner

    private fun notifyTracksChanged(itemId: String, account: AccountIdentity?) {
        if (account == null) return
        val active = currentAccount()
        if (active == null ||
            active.serverUrl != account.serverUrl ||
            active.userId != account.userId
        ) {
            return
        }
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
