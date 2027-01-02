package blue.mariner.mariner.core.api

import kotlinx.serialization.json.JsonElement
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

/** Internal Retrofit surface implementing the endpoint catalog paths. */
internal interface MarinerApiService {
    @POST(MarinerApiPaths.LOGIN)
    suspend fun login(@Body request: LoginRequest): Response<AuthResponse>

    @POST(MarinerApiPaths.DEVICE_START)
    suspend fun startDeviceSignIn(): Response<DeviceStartResponse>

    @POST(MarinerApiPaths.DEVICE_POLL)
    suspend fun pollDeviceSignIn(@Body request: DevicePoll): Response<ResponseBody>

    @POST(MarinerApiPaths.DEVICE_APPROVE)
    suspend fun decideDevice(@Body decision: DeviceDecision): Response<ResponseBody>

    @DELETE(MarinerApiPaths.ME_SESSIONS)
    suspend fun logoutEverywhere(
        @Header("X-Mariner-Expected-User") expectedUserId: String
    ): Response<ResponseBody>

    @GET(MarinerApiPaths.PREVIOUS_EPISODE)
    suspend fun previousEpisode(@Path("id", encoded = true) id: String): Response<ItemDetail>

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
        @Query("limit") limit: Int?,
        @Query("presentable_only") presentableOnly: Boolean?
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

    @POST(MarinerApiPaths.PLAYBACK_SNAPSHOTS)
    suspend fun playbackSnapshots(@Body request: PlaybackSnapshotsRequest): Response<JsonElement>

    @POST(MarinerApiPaths.PLAYBACK_SYNC)
    suspend fun launchPlaybackSync(
        @Path("id", encoded = true) id: String,
        @Body empty: RequestBody
    ): Response<PlaybackSyncResponse>

    @GET(MarinerApiPaths.PLAYBACK_SYNC)
    suspend fun playbackSync(@Path("id", encoded = true) id: String): Response<PlaybackSyncResponse>

    @PUT(MarinerApiPaths.PLAYBACK_SYNC)
    suspend fun updatePlaybackSync(
        @Path("id", encoded = true) id: String,
        @Body request: PlaybackSyncRequest
    ): Response<PlaybackSyncResponse>

    @GET(MarinerApiPaths.HLS)
    suspend fun startHlsSession(
        @Path("id", encoded = true) id: String,
        @Query("start_seconds") startSeconds: Double?,
        @Query("client_session_id") clientSessionId: String?,
        @Query("subtitle_track_id") subtitleTrackId: String?,
        @Query("hdr") hdr: Boolean?,
        @Query("playback_sync") playbackSync: Boolean?,
        @Query("audio_index") audioIndex: Long?
    ): Response<HlsSessionResponse>

    @DELETE(MarinerApiPaths.HLS_SESSION)
    suspend fun endHlsSession(
        @Path("session_id", encoded = true) sessionId: String,
        @Query("client_session_id") clientSessionId: String?
    ): Response<ResponseBody>

    @GET(MarinerApiPaths.DOWNLOADS)
    suspend fun downloads(
        @Query("offset") offset: Long?,
        @Query("limit") limit: Long?
    ): Response<JsonElement>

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

    // Let SubtitlePreviewReader enforce the byte cap before Retrofit buffers the body.
    @Streaming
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

    @GET(MarinerApiPaths.FAVORITES)
    suspend fun favorites(
        @Query("offset") offset: Long?,
        @Query("limit") limit: Long?
    ): Response<PaginatedMediaItems>

    @PUT(MarinerApiPaths.FAVORITE)
    suspend fun addFavorite(@Path("itemId", encoded = true) itemId: String): Response<ResponseBody>

    @DELETE(MarinerApiPaths.FAVORITE)
    suspend fun removeFavorite(
        @Path("itemId", encoded = true) itemId: String
    ): Response<ResponseBody>

    @POST(MarinerApiPaths.BROWSE_FAVORITES)
    suspend fun browseFavorites(@Body request: BrowseRequest): Response<PaginatedMediaItems>

    @GET(MarinerApiPaths.COLLECTIONS)
    suspend fun collections(
        @Query("contains_item_id") containsItemId: String?,
        @Query("contains_show_id") containsShowId: String?
    ): Response<List<CollectionResponse>>

    @POST(MarinerApiPaths.COLLECTIONS)
    suspend fun createCollection(@Body request: CollectionRequest): Response<CollectionResponse>

    @GET(MarinerApiPaths.COLLECTION)
    suspend fun collection(@Path("id", encoded = true) id: String): Response<CollectionResponse>

    @PUT(MarinerApiPaths.COLLECTION)
    suspend fun updateCollection(
        @Path("id", encoded = true) id: String,
        @Body request: CollectionRequest
    ): Response<CollectionResponse>

    @DELETE(MarinerApiPaths.COLLECTION)
    suspend fun deleteCollection(@Path("id", encoded = true) id: String): Response<ResponseBody>

    @GET(MarinerApiPaths.COLLECTION_ITEMS)
    suspend fun collectionItems(
        @Path("id", encoded = true) id: String,
        @Query("offset") offset: Long?,
        @Query("limit") limit: Long?
    ): Response<PaginatedLibraryEntries>

    @POST(MarinerApiPaths.COLLECTION_ITEMS)
    suspend fun addCollectionItem(
        @Path("id", encoded = true) id: String,
        @Body request: AddCollectionItemRequest
    ): Response<ResponseBody>

    @DELETE(MarinerApiPaths.COLLECTION_ITEM)
    suspend fun removeCollectionItem(
        @Path("id", encoded = true) id: String,
        @Path("itemId", encoded = true) itemId: String
    ): Response<ResponseBody>

    @GET(MarinerApiPaths.SMART_PLAYLISTS)
    suspend fun smartPlaylists(): Response<List<SmartPlaylistResponse>>

    @POST(MarinerApiPaths.SMART_PLAYLISTS)
    suspend fun createSmartPlaylist(
        @Body request: SmartPlaylistRequest
    ): Response<SmartPlaylistResponse>

    @GET(MarinerApiPaths.SMART_PLAYLIST)
    suspend fun smartPlaylist(
        @Path("id", encoded = true) id: String
    ): Response<SmartPlaylistResponse>

    @PUT(MarinerApiPaths.SMART_PLAYLIST)
    suspend fun updateSmartPlaylist(
        @Path("id", encoded = true) id: String,
        @Body request: SmartPlaylistRequest
    ): Response<SmartPlaylistResponse>

    @DELETE(MarinerApiPaths.SMART_PLAYLIST)
    suspend fun deleteSmartPlaylist(@Path("id", encoded = true) id: String): Response<ResponseBody>

    @GET(MarinerApiPaths.SMART_PLAYLIST_ITEMS)
    suspend fun smartPlaylistItems(
        @Path("id", encoded = true) id: String,
        @Query("offset") offset: Long?,
        @Query("limit") limit: Long?
    ): Response<PaginatedLibraryEntries>

    @GET(MarinerApiPaths.GENRES)
    suspend fun genres(): Response<List<GenreResponse>>

    @GET(MarinerApiPaths.GENRE)
    suspend fun genre(@Path("id", encoded = true) id: String): Response<GenreResponse>

    @GET(MarinerApiPaths.GENRE_ITEMS)
    suspend fun genreItems(
        @Path("id", encoded = true) id: String,
        @Query("offset") offset: Long?,
        @Query("limit") limit: Long?
    ): Response<PaginatedLibraryEntries>

    @GET(MarinerApiPaths.PEOPLE)
    suspend fun people(
        @Query("offset") offset: Long?,
        @Query("limit") limit: Long?,
        @Query("sort") sort: String?,
        @Query("direction") direction: String?,
        @Query("role") role: String?
    ): Response<PaginatedPeopleResponse>

    @GET(MarinerApiPaths.PERSON)
    suspend fun person(@Path("id", encoded = true) id: String): Response<PersonResponse>

    @GET(MarinerApiPaths.PERSON_CREDITS)
    suspend fun personCredits(
        @Path("id", encoded = true) id: String,
        @Query("offset") offset: Long?,
        @Query("limit") limit: Long?
    ): Response<PaginatedLibraryEntries>

    @PUT(MarinerApiPaths.ME_PROFILE)
    suspend fun updateProfile(@Body request: UpdateProfileRequest): Response<UserProfile>

    @PUT(MarinerApiPaths.ME_PASSWORD)
    suspend fun changePassword(
        @Body request: ChangePasswordRequest
    ): Response<ChangePasswordResponse>

    @GET(MarinerApiPaths.ME_PREFERENCES)
    suspend fun preferences(): Response<PreferencesResponse>

    @PUT(MarinerApiPaths.ME_PREFERENCE)
    suspend fun setPreference(
        @Path("key", encoded = true) key: String,
        @Body request: UpdatePreferenceRequest
    ): Response<PreferenceAppliedResponse>

    @DELETE(MarinerApiPaths.ME_PREFERENCE)
    suspend fun resetPreference(
        @Path("key", encoded = true) key: String
    ): Response<PreferenceAppliedResponse>

    @GET(MarinerApiPaths.ME_DEVICES)
    suspend fun ownDevices(): Response<List<DeviceResponse>>

    @PATCH(MarinerApiPaths.ME_DEVICE)
    suspend fun renameOwnDevice(
        @Path("id", encoded = true) id: String,
        @Body request: RenameDeviceRequest
    ): Response<ResponseBody>

    @POST(MarinerApiPaths.ME_DEVICE_MERGE)
    suspend fun mergeOwnDevice(
        @Path("id", encoded = true) id: String,
        @Body request: MergeDeviceRequest
    ): Response<ResponseBody>

    @POST(MarinerApiPaths.ME_DEVICE_REVOKE)
    suspend fun revokeOwnDevice(@Path("id", encoded = true) id: String): Response<ResponseBody>

    @GET(MarinerApiPaths.ME_SESSIONS)
    suspend fun ownSessions(
        @Query("offset") offset: Long?,
        @Query("limit") limit: Long?
    ): Response<JsonElement>

    @DELETE(MarinerApiPaths.ME_SESSION)
    suspend fun revokeOwnSession(@Path("id", encoded = true) id: String): Response<ResponseBody>

    @GET(MarinerApiPaths.ME_STATS)
    suspend fun ownStats(): Response<UserStatsResponse>

    @GET(MarinerApiPaths.ACTIVITY_FEED)
    suspend fun activityFeed(
        @Query("page") page: Long,
        @Query("per_page") perPage: Int
    ): Response<ActivityFeedResponse>

    @Headers("Accept: application/javascript")
    @GET(MarinerApiPaths.LOCALE_BOOT)
    suspend fun localeBoot(): Response<ResponseBody>

    @GET(MarinerApiPaths.THEMES)
    suspend fun themes(): Response<List<ThemeSummaryResponse>>

    @PUT(MarinerApiPaths.ME_THEME)
    suspend fun setTheme(@Body request: UpdateThemeRequest): Response<UserProfile>

    @Headers("Accept: application/javascript")
    @GET(MarinerApiPaths.THEME_BOOT)
    suspend fun themeBoot(): Response<ResponseBody>
}
