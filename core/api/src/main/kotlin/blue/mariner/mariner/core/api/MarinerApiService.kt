package blue.mariner.mariner.core.api

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/** Internal Retrofit surface implementing the endpoint catalog paths. */
internal interface MarinerApiService {
    @POST(MarinerApiPaths.LOGIN)
    suspend fun login(@Body request: LoginRequest): Response<AuthResponse>

    @GET(MarinerApiPaths.ME)
    suspend fun me(): Response<User>

    @GET(MarinerApiPaths.HOME)
    suspend fun home(): Response<HomeResponse>

    @POST(MarinerApiPaths.LOGOUT)
    suspend fun logout(): Response<ResponseBody>

    @POST(MarinerApiPaths.BROWSE)
    suspend fun browse(@Body request: BrowseRequest): Response<PaginatedLibraryEntries>

    @GET(MarinerApiPaths.ITEM)
    suspend fun item(@Path("id", encoded = true) id: String): Response<ItemDetail>

    @GET(MarinerApiPaths.SHOW)
    suspend fun show(@Path("id", encoded = true) id: String): Response<ShowDetail>

    @GET(MarinerApiPaths.SEASON)
    suspend fun season(@Path("id", encoded = true) id: String): Response<SeasonDetail>

    @GET(MarinerApiPaths.SEASON_ITEMS)
    suspend fun seasonItems(
        @Path("id", encoded = true) id: String,
        @Query("offset") offset: Int?,
        @Query("limit") limit: Int?
    ): Response<PaginatedMediaItems>

    @GET(MarinerApiPaths.SEARCH)
    suspend fun search(
        @Query("q") query: String,
        @Query("type") type: String?,
        @Query("offset") offset: Int?,
        @Query("limit") limit: Int?
    ): Response<SearchResponse>

    @GET(MarinerApiPaths.TECHNICAL_INFO)
    suspend fun technicalInfo(
        @Path("id", encoded = true) id: String
    ): Response<TechnicalInfoResponse>

    @GET(MarinerApiPaths.PLAYBACK_STATE)
    suspend fun playbackState(
        @Path("id", encoded = true) id: String
    ): Response<PlaybackStateResponse>

    @PUT(MarinerApiPaths.PLAYBACK_STATE)
    suspend fun updatePlaybackState(
        @Path("id", encoded = true) id: String,
        @Body request: PlaybackUpdateRequest
    ): Response<PlaybackStateResponse>

    @GET(MarinerApiPaths.HLS)
    suspend fun startHlsSession(
        @Path("id", encoded = true) id: String,
        @Query("start_seconds") startSeconds: Double?,
        @Query("client_session_id") clientSessionId: String?,
        @Query("subtitle_track_id") subtitleTrackId: String?,
        @Query("hdr") hdr: Boolean?
    ): Response<HlsSessionResponse>

    @DELETE(MarinerApiPaths.HLS_SESSION)
    suspend fun endHlsSession(
        @Path("session_id", encoded = true) sessionId: String,
        @Query("client_session_id") clientSessionId: String?
    ): Response<ResponseBody>

    @GET(MarinerApiPaths.DOWNLOADS)
    suspend fun downloads(): Response<List<DownloadResponse>>

    @GET(MarinerApiPaths.DOWNLOAD_OPTIONS)
    suspend fun downloadOptions(
        @Path("id", encoded = true) id: String
    ): Response<DownloadOptionsResponse>

    @POST(MarinerApiPaths.DOWNLOAD_REQUEST)
    suspend fun requestDownload(
        @Path("id", encoded = true) id: String,
        @Body request: DownloadRequest
    ): Response<DownloadResponse>

    @POST(MarinerApiPaths.DOWNLOAD_CANCEL)
    suspend fun cancelDownload(@Path("id", encoded = true) id: String): Response<DownloadResponse>

    @POST(MarinerApiPaths.DOWNLOAD_RETRY)
    suspend fun retryDownload(@Path("id", encoded = true) id: String): Response<DownloadResponse>

    @DELETE(MarinerApiPaths.DOWNLOAD)
    suspend fun deleteDownload(@Path("id", encoded = true) id: String): Response<ResponseBody>

    @GET(MarinerApiPaths.SUBTITLES)
    suspend fun subtitles(@Path("id", encoded = true) id: String): Response<List<SubtitleResponse>>

    @GET(MarinerApiPaths.SUBTITLE_SEARCH)
    suspend fun searchSubtitles(
        @Path("id", encoded = true) id: String
    ): Response<List<SubtitleCandidateResponse>>

    @Headers("Accept: text/vtt, text/plain")
    @POST(MarinerApiPaths.SUBTITLE_PREVIEW)
    suspend fun previewSubtitle(
        @Path("id", encoded = true) id: String,
        @Body request: SubtitleDownloadRequest
    ): Response<ResponseBody>

    @POST(MarinerApiPaths.SUBTITLE_DOWNLOAD)
    suspend fun downloadSubtitle(
        @Path("id", encoded = true) id: String,
        @Body request: SubtitleDownloadRequest
    ): Response<SubtitleResponse>

    @DELETE(MarinerApiPaths.SUBTITLE)
    suspend fun deleteSubtitle(
        @Path("id", encoded = true) id: String,
        @Path("track_id", encoded = true) trackId: String
    ): Response<ResponseBody>

    @GET(MarinerApiPaths.MARKERS)
    suspend fun markers(@Path("item_id", encoded = true) itemId: String): Response<MarkersResponse>

    @GET(MarinerApiPaths.TRICKPLAY)
    suspend fun trickplay(
        @Path("item_id", encoded = true) itemId: String
    ): Response<TrickplayManifestResponse>

    @GET(MarinerApiPaths.NEXT_UP)
    suspend fun nextUp(@Path("id", encoded = true) id: String): Response<ItemDetail>

    @GET(MarinerApiPaths.PARTIES)
    suspend fun listParties(): Response<List<PartySummaryResponse>>

    @POST(MarinerApiPaths.PARTIES)
    suspend fun createParty(@Body request: CreatePartyRequest): Response<PartyDetailResponse>

    @GET(MarinerApiPaths.PARTY)
    suspend fun party(@Path("id", encoded = true) id: String): Response<PartyDetailResponse>

    @POST(MarinerApiPaths.PARTY_JOIN)
    suspend fun joinParty(@Path("id", encoded = true) id: String): Response<PartyDetailResponse>

    @POST(MarinerApiPaths.PARTY_LEAVE)
    suspend fun leaveParty(@Path("id", encoded = true) id: String): Response<ResponseBody>

    @POST(MarinerApiPaths.PARTY_READY)
    suspend fun setPartyReady(
        @Path("id", encoded = true) id: String,
        @Body request: ReadyRequest
    ): Response<PartyDetailResponse>

    @POST(MarinerApiPaths.PARTY_START)
    suspend fun startParty(@Path("id", encoded = true) id: String): Response<PartyDetailResponse>

    @POST(MarinerApiPaths.PARTY_CHAT)
    suspend fun sendPartyChat(
        @Path("id", encoded = true) id: String,
        @Body request: ChatRequest
    ): Response<ResponseBody>

    @POST(MarinerApiPaths.PARTY_CONTROL)
    suspend fun controlParty(
        @Path("id", encoded = true) id: String,
        @Body request: ControlAction
    ): Response<ResponseBody>
}
