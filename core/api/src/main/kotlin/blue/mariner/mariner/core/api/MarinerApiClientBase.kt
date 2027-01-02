package blue.mariner.mariner.core.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerializationException
import okhttp3.ResponseBody
import retrofit2.HttpException
import retrofit2.Response as RetrofitResponse

/** Shared M1-M6 endpoint surface implemented by [MarinerApiClient]. */
abstract class MarinerApiClientBase(protected val maxSubtitlePreviewBytes: Long) {
    internal abstract val service: MarinerApiService

    abstract val mediaRequests: MediaRequestResolver

    internal abstract val sseTransport: SseStreamTransport

    /** `POST /api/v1/auth/login` -- returns the session, user and device token. */
    suspend fun login(username: String, password: String): LoginResult {
        val response = execute(UnauthorizedContext.Credentials) {
            service.login(LoginRequest(username = username, password = password))
        }
        return LoginResult(
            auth = requireBody(response),
            deviceToken = AuthResponseHeaders.deviceToken(response.headers())
        )
    }

    /** `GET /api/v1/auth/me` -- returns the currently authenticated user. */
    suspend fun me(): User {
        val response = execute(UnauthorizedContext.Session) { service.me() }
        return requireBody(response)
    }

    /** `GET /api/v1/home` -- returns the complete home feed in one request. */
    suspend fun home(): HomeResponse {
        val response = execute(UnauthorizedContext.Session) { service.home() }
        return requireBody(response)
    }

    /** `POST /api/v1/auth/logout` -- destroys the current session. */
    suspend fun logout() {
        val response = execute(UnauthorizedContext.Session) { service.logout() }
        response.body()?.close()
    }

    /** `POST /api/v1/browse` -- returns one page of structured library entries. */
    suspend fun browse(request: BrowseRequest): PaginatedLibraryEntries {
        val response = execute(UnauthorizedContext.Session) { service.browse(request) }
        return requireBody(response)
    }

    /** `GET /api/v1/items/{id}` -- returns a media item with detail metadata. */
    suspend fun item(id: String): ItemDetail {
        val encoded = MarinerPathSegment.encode(id)
        val response = execute(UnauthorizedContext.Session) { service.item(encoded) }
        return requireBody(response)
    }

    /** `GET /api/v1/shows/{id}` -- returns a show with seasons and credits. */
    suspend fun show(id: String): ShowDetail {
        val encoded = MarinerPathSegment.encode(id)
        val response = execute(UnauthorizedContext.Session) { service.show(encoded) }
        return requireBody(response)
    }

    /** `GET /api/v1/seasons/{id}` -- returns a season with its parent show. */
    suspend fun season(id: String): SeasonDetail {
        val encoded = MarinerPathSegment.encode(id)
        val response = execute(UnauthorizedContext.Session) { service.season(encoded) }
        return requireBody(response)
    }

    /** `GET /api/v1/seasons/{id}/items` -- returns a page of episode summaries. */
    suspend fun seasonItems(
        id: String,
        offset: Int? = null,
        limit: Int? = null,
        presentableOnly: Boolean? = null
    ): PaginatedMediaItems {
        val encoded = MarinerPathSegment.encode(id)
        val response = execute(UnauthorizedContext.Session) {
            service.seasonItems(encoded, offset, limit, presentableOnly)
        }
        return requireBody(response)
    }

    /** `GET /api/v1/search` -- returns matching entries, people and suggestion. */
    suspend fun search(
        query: String,
        type: String? = null,
        offset: Int? = null,
        limit: Int? = null
    ): SearchResponse {
        val response = execute(UnauthorizedContext.Session) {
            service.search(query, type, offset, limit)
        }
        return requireBody(response)
    }

    /** `GET /api/v1/items/{id}/technical-info` -- probed data and verdict. */
    suspend fun technicalInfo(itemId: String): TechnicalInfoResponse {
        val encoded = MarinerPathSegment.encode(itemId)
        val response = execute(UnauthorizedContext.Session) { service.technicalInfo(encoded) }
        return requireBody(response)
    }

    /** `GET /api/v1/items/{id}/playback-state` -- null when no state is saved (404). */
    suspend fun playbackState(itemId: String): PlaybackStateResponse? {
        val encoded = MarinerPathSegment.encode(itemId)
        val response = execute(
            UnauthorizedContext.Session,
            allowedStatuses = setOf(404)
        ) { service.playbackState(encoded) }
        if (response.code() == 404) {
            response.errorBody()?.close()
            return null
        }
        return requireBody(response)
    }

    /** `PUT /api/v1/items/{id}/playback-state` -- null 204 means no row changed. */
    suspend fun updatePlaybackState(
        itemId: String,
        request: PlaybackUpdateRequest
    ): PlaybackStateResponse? {
        val encoded = MarinerPathSegment.encode(itemId)
        val response = execute(UnauthorizedContext.Session) {
            service.updatePlaybackState(encoded, request)
        }
        return if (response.code() == 204) null else requireBody(response)
    }

    /** Only an explicit missing route permits legacy writes. An inaccessible item also returns 404. */
    suspend fun playbackSync(itemId: String, launch: Boolean): PlaybackSyncResponse? {
        val encoded = MarinerPathSegment.encode(itemId)
        return try {
            requireBody(
                execute(UnauthorizedContext.Session) {
                    if (launch) {
                        service.launchPlaybackSync(encoded, OneShotBody())
                    } else {
                        service.playbackSync(encoded)
                    }
                }
            )
        } catch (error: MarinerError.Server) {
            if (error.statusCode == 404 &&
                error.code == "not_found" &&
                error.message == "endpoint not found"
            ) {
                return null
            }
            throw error
        }
    }

    suspend fun updatePlaybackSync(
        itemId: String,
        request: PlaybackSyncRequest
    ): PlaybackSyncResponse {
        val encoded = MarinerPathSegment.encode(itemId)
        return requireBody(
            execute(UnauthorizedContext.Session) { service.updatePlaybackSync(encoded, request) }
        )
    }

    /** `GET /api/v1/items/{id}/hls` -- starts an HLS transcoding session. */
    suspend fun startHlsSession(
        itemId: String,
        startSeconds: Double? = null,
        clientSessionId: String? = null,
        subtitleTrackId: String? = null,
        hdr: Boolean? = null,
        playbackSync: Boolean = false,
        audioIndex: Long? = null
    ): HlsSessionResponse {
        require(audioIndex == null || audioIndex >= 0)
        val encoded = MarinerPathSegment.encode(itemId)
        val requestedHdr = hdr?.takeIf { it }
        val response = execute(UnauthorizedContext.Session) {
            service.startHlsSession(
                encoded,
                startSeconds,
                clientSessionId,
                subtitleTrackId,
                requestedHdr,
                playbackSync.takeIf { it },
                audioIndex
            )
        }
        return requireBody(response)
    }

    /** `DELETE /api/v1/hls/{session_id}` -- ends a live HLS session (204). */
    suspend fun endHlsSession(sessionId: String, clientSessionId: String? = null) {
        val encoded = MarinerPathSegment.encode(sessionId)
        val response = execute(UnauthorizedContext.Session) {
            service.endHlsSession(encoded, clientSessionId)
        }
        closeResponse(response)
    }

    /** Polls a server-scoped HLS playlist URL and returns its HTTP status. */
    suspend fun hlsPlaylistStatus(masterPlaylistUrl: String): Int =
        mediaRequests.hlsPlaylistStatus(masterPlaylistUrl)

    /** `GET /api/v1/downloads` -- the caller's downloads, newest first (200). */
    suspend fun downloads(): List<DownloadResponse> = personalList(
        DownloadPage.serializer(),
        DownloadResponse.serializer(),
        DownloadResponse::id,
        DownloadResponse::userId,
        valid = { it.mediaItemId.isNotBlank() }
    ) { offset, limit ->
        execute(UnauthorizedContext.Session) { service.downloads(offset, limit) }
    }

    /** `GET /api/v1/items/{id}/download/options` -- tiers, codecs and original. */
    suspend fun downloadOptions(itemId: String): DownloadOptionsResponse {
        val encoded = MarinerPathSegment.encode(itemId)
        val response = execute(UnauthorizedContext.Session) {
            service.downloadOptions(encoded)
        }
        return requireBody(response)
    }

    /**
     * `POST /api/v1/items/{id}/download` -- enqueues a prepared copy.
     * Verified server success status is 202 Accepted with a DownloadResponse.
     */
    suspend fun requestDownload(
        itemId: String,
        request: DownloadRequest = DownloadRequest()
    ): DownloadResponse {
        val encoded = MarinerPathSegment.encode(itemId)
        val response = execute(UnauthorizedContext.Session) {
            service.requestDownload(encoded, request)
        }
        return requireBody(response)
    }

    /** `POST /api/v1/downloads/{id}/cancel` -- cancels an active preparation (200). */
    suspend fun cancelDownload(id: String): DownloadResponse {
        val encoded = MarinerPathSegment.encode(id)
        val response = execute(UnauthorizedContext.Session) {
            service.cancelDownload(encoded)
        }
        return requireBody(response)
    }

    /** `POST /api/v1/downloads/{id}/retry` -- retries a failed or cancelled job (200). */
    suspend fun retryDownload(id: String): DownloadResponse {
        val encoded = MarinerPathSegment.encode(id)
        val response = execute(UnauthorizedContext.Session) {
            service.retryDownload(encoded)
        }
        return requireBody(response)
    }

    /**
     * `DELETE /api/v1/downloads/{id}` -- cancels if needed and deletes the
     * record and artifact. Verified success status is 204 No Content; the
     * server is idempotent for already removed or expired records.
     */
    suspend fun deleteDownload(id: String) {
        val encoded = MarinerPathSegment.encode(id)
        val response = execute(UnauthorizedContext.Session) {
            service.deleteDownload(encoded)
        }
        closeResponse(response)
    }

    /** `GET /api/v1/items/{id}/subtitles` -- discoverable subtitle tracks (200). */
    suspend fun subtitles(itemId: String): List<SubtitleResponse> {
        val encoded = MarinerPathSegment.encode(itemId)
        val response = execute(UnauthorizedContext.Session) { service.subtitles(encoded) }
        return requireBody(response)
    }

    /** `GET /api/v1/items/{id}/subtitles/search` -- provider candidates (200). */
    suspend fun searchSubtitles(itemId: String): List<SubtitleCandidateResponse> {
        val encoded = MarinerPathSegment.encode(itemId)
        val response = execute(UnauthorizedContext.Session) {
            service.searchSubtitles(encoded)
        }
        return requireBody(response)
    }

    /**
     * `POST /api/v1/items/{id}/subtitles/preview` -- previews a provider
     * candidate as WebVTT without storing it (200 text/vtt, no-store).
     */
    suspend fun previewSubtitle(itemId: String, request: SubtitleDownloadRequest): String {
        val encoded = MarinerPathSegment.encode(itemId)
        val response = execute(UnauthorizedContext.Session) {
            service.previewSubtitle(encoded, request)
        }
        return SubtitlePreviewReader.read(response, maxSubtitlePreviewBytes)
    }

    /** `POST /api/v1/items/{id}/subtitles/download` -- stores a track (200). */
    suspend fun downloadSubtitle(
        itemId: String,
        request: SubtitleDownloadRequest
    ): SubtitleResponse {
        val encoded = MarinerPathSegment.encode(itemId)
        val response = execute(UnauthorizedContext.Session) {
            service.downloadSubtitle(encoded, request)
        }
        return requireBody(response)
    }

    /** `DELETE /api/v1/items/{id}/subtitles/{track_id}` -- deletes (204). */
    suspend fun deleteSubtitle(itemId: String, trackId: String) {
        val encodedId = MarinerPathSegment.encode(itemId)
        val encodedTrack = MarinerPathSegment.encode(trackId)
        val response = execute(UnauthorizedContext.Session) {
            service.deleteSubtitle(encodedId, encodedTrack)
        }
        closeResponse(response)
    }

    /** `GET /api/v1/items/{item_id}/markers` -- all markers (200, may be empty). */
    suspend fun markers(itemId: String): MarkersResponse {
        val encoded = MarinerPathSegment.encode(itemId)
        val response = execute(UnauthorizedContext.Session) { service.markers(encoded) }
        return requireBody(response)
    }

    /** `GET /api/v1/items/{item_id}/trickplay` -- trickplay manifest (200). */
    suspend fun trickplay(itemId: String): TrickplayManifestResponse {
        val encoded = MarinerPathSegment.encode(itemId)
        val response = execute(UnauthorizedContext.Session) { service.trickplay(encoded) }
        return requireBody(response)
    }

    /**
     * `GET /api/v1/items/{id}/next-up` -- next episode, or null when the
     * server answers 204 No Content (end of show or not an episode).
     */
    suspend fun nextUp(itemId: String): ItemDetail? = adjacentEpisode(itemId, service::nextUp)

    suspend fun previousEpisode(itemId: String): ItemDetail? =
        adjacentEpisode(itemId, service::previousEpisode)

    private suspend fun adjacentEpisode(
        itemId: String,
        fetch: suspend (String) -> RetrofitResponse<ItemDetail>
    ): ItemDetail? {
        val encoded = MarinerPathSegment.encode(itemId)
        val response = execute(UnauthorizedContext.Session) { fetch(encoded) }
        return if (response.code() == 204) null else requireBody(response)
    }

    /** `GET /api/v1/parties` -- visible parties, any state (200). */
    suspend fun listParties(): List<PartySummaryResponse> {
        val response = execute(UnauthorizedContext.Session) { service.listParties() }
        return requireBody(response)
    }

    /** `POST /api/v1/parties` -- starts or reuses a party lobby (200). */
    suspend fun createParty(itemId: String): PartyDetailResponse {
        val request = CreatePartyRequest(itemId = itemId)
        return requireBody(execute(UnauthorizedContext.Session) { service.createParty(request) })
    }

    /** `GET /api/v1/parties/{id}` -- party detail (200). */
    suspend fun party(partyId: String): PartyDetailResponse {
        val encoded = MarinerPathSegment.encode(partyId)
        return requireBody(execute(UnauthorizedContext.Session) { service.party(encoded) })
    }

    /** `POST /api/v1/parties/{id}/join` -- joins Lobby or Live (200). */
    suspend fun joinParty(partyId: String): PartyDetailResponse {
        val encoded = MarinerPathSegment.encode(partyId)
        val response = execute(UnauthorizedContext.Session) { service.joinParty(encoded) }
        return requireBody(response)
    }

    /** `POST /api/v1/parties/{id}/leave` -- leaves or tears down the room (204). */
    suspend fun leaveParty(partyId: String) {
        val encoded = MarinerPathSegment.encode(partyId)
        val response = execute(UnauthorizedContext.Session) { service.leaveParty(encoded) }
        closeResponse(response)
    }

    /** `POST /api/v1/parties/{id}/ready` -- updates the caller seat (200). */
    suspend fun setPartyReady(partyId: String, ready: Boolean): PartyDetailResponse {
        val encoded = MarinerPathSegment.encode(partyId)
        val response = execute(UnauthorizedContext.Session) {
            service.setPartyReady(encoded, ReadyRequest(ready = ready))
        }
        return requireBody(response)
    }

    /** `POST /api/v1/parties/{id}/start` -- flips Lobby to Live (200). */
    suspend fun startParty(partyId: String): PartyDetailResponse {
        val encoded = MarinerPathSegment.encode(partyId)
        val response = execute(UnauthorizedContext.Session) { service.startParty(encoded) }
        return requireBody(response)
    }

    /** `POST /api/v1/parties/{id}/chat` -- broadcasts a chat message (204). */
    suspend fun sendPartyChat(partyId: String, request: ChatRequest) {
        val encoded = MarinerPathSegment.encode(partyId)
        val response = execute(UnauthorizedContext.Session) {
            service.sendPartyChat(encoded, request)
        }
        closeResponse(response)
    }

    /** `POST /api/v1/parties/{id}/control` -- applies transport control (204). */
    suspend fun controlParty(partyId: String, action: ControlAction) {
        val encoded = MarinerPathSegment.encode(partyId)
        val response = execute(UnauthorizedContext.Session) {
            service.controlParty(encoded, action)
        }
        closeResponse(response)
    }

    /**
     * `GET /api/v1/parties/{id}/events` -- membership-scoped room SSE stream.
     * Collecting the flow opens the request, emits typed [SseStreamEvent]
     * values, and reconnects with bounded backoff and 503 `Retry-After`.
     * Cancelling collection cancels the active call and closes its response.
     */
    fun partyEvents(
        partyId: String,
        config: SseStreamConfig = SseStreamConfig()
    ): Flow<SseStreamEvent> = sseTransport.stream(
        MarinerEndpoint.PartyEvents.concretePath(partyId),
        config
    )

    /**
     * `GET /api/v1/events` -- viewer-scoped SSE invalidation hints. Events are
     * hints, not a durable log: refetch REST snapshots after reconnects.
     */
    fun events(config: SseStreamConfig = SseStreamConfig()): Flow<SseStreamEvent> =
        sseTransport.stream(MarinerEndpoint.Events.path, config)

    /**
     * `GET /api/v1/locale/boot.js` -- parses the public/optional-auth boot
     * script exposing the server default, request Accept-Language and profile
     * interface language. Typed errors, content-type validation and a bounded
     * body keep boot script parsing safe.
     */
    suspend fun localeBoot(): LocaleBootResponse {
        val response = execute(UnauthorizedContext.Session) { service.localeBoot() }
        return LocaleBootReader.read(response)
    }

    /** `GET /api/v1/themes` -- authenticated theme catalog (200). */
    suspend fun themes(): List<ThemeSummaryResponse> = requireBody(
        execute(UnauthorizedContext.Session) { service.themes() }
    )

    /** `PUT /api/v1/me/theme` -- saves or clears the profile override (200). */
    suspend fun setTheme(themeId: String?): UserProfile = requireBody(
        execute(UnauthorizedContext.Session) {
            service.setTheme(UpdateThemeRequest(themeId = themeId))
        }
    )

    /**
     * `GET /api/v1/theme/boot.js` -- public/optional-auth boot script with the
     * resolved theme package and engine flag. Executes no JavaScript and maps
     * malformed scripts, wrong content types and oversized bodies to typed
     * [MarinerError.Decoding] failures.
     */
    suspend fun themeBoot(): ThemeBootPayload {
        val response = execute(UnauthorizedContext.Session) { service.themeBoot() }
        return ThemeBootReader.read(response)
    }

    protected suspend fun <T> execute(
        unauthorizedContext: UnauthorizedContext,
        allowedStatuses: Set<Int> = emptySet(),
        block: suspend () -> RetrofitResponse<T>
    ): RetrofitResponse<T> = try {
        val response = block()
        if (!response.isSuccessful && response.code() !in allowedStatuses) {
            throw HttpException(response)
        }
        response
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        throw MarinerError.from(error, unauthorizedContext)
    }

    protected fun <T> requireBody(response: RetrofitResponse<T>): T = response.body()
        ?: throw MarinerError.Decoding(SerializationException("Empty response body"))

    protected fun closeResponse(response: RetrofitResponse<ResponseBody>) {
        response.errorBody()?.close()
        response.body()?.close()
    }
}
