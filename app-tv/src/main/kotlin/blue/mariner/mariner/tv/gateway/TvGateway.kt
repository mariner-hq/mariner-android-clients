package blue.mariner.mariner.tv.gateway

import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.HlsSessionResponse
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.MediaRequestResolver
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.api.SeasonDetail
import blue.mariner.mariner.core.api.ShowDetail
import blue.mariner.mariner.core.api.TechnicalInfoResponse
import blue.mariner.mariner.core.playback.PlaybackMediaRequest

/**
 * App-facing TV discovery and playback gateway over the authenticated API client.
 * Media requests are built only inside `core:api` and returned as scoped
 * [PlaybackMediaRequest] values so the TV shell never touches OkHttp directly.
 */
interface TvGateway {
    suspend fun home(): HomeResponse

    suspend fun browse(request: BrowseRequest): PaginatedLibraryEntries

    suspend fun item(id: String): ItemDetail

    suspend fun show(id: String): ShowDetail

    suspend fun season(id: String): SeasonDetail

    suspend fun seasonItems(
        id: String,
        offset: Int? = null,
        limit: Int? = null
    ): PaginatedMediaItems

    suspend fun search(
        query: String,
        type: String? = null,
        offset: Int? = null,
        limit: Int? = null
    ): SearchResponse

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

    suspend fun hlsPlaylistStatus(masterPlaylistUrl: String): Int

    /** Returns the active client's scoped media request resolver when available. */
    fun mediaRequests(): MediaRequestResolver? = null

    /** Builds a scoped direct-play request through [blue.mariner.mariner.core.api.MediaRequestResolver]. */
    fun directMediaRequest(itemId: String, startSeconds: Double? = null): PlaybackMediaRequest

    /** Builds a scoped HLS playlist request through [blue.mariner.mariner.core.api.MediaRequestResolver]. */
    fun hlsMediaRequest(masterPlaylistUrl: String): PlaybackMediaRequest

    /** Alias for [directMediaRequest] matching the core resolver stream endpoint. */
    fun streamRequest(itemId: String, startSeconds: Double? = null): PlaybackMediaRequest =
        directMediaRequest(itemId, startSeconds)

    /** Alias for [hlsMediaRequest] matching the core resolver playlist endpoint. */
    fun hlsPlaylistRequest(masterPlaylistUrl: String): PlaybackMediaRequest =
        hlsMediaRequest(masterPlaylistUrl)
}
