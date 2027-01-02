package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.api.SearchResponse
import blue.mariner.mariner.core.api.SeasonDetail
import blue.mariner.mariner.core.api.ShowDetail

/** App-facing discovery operations over the authenticated API client. */
interface DiscoveryGateway {
    suspend fun browse(request: BrowseRequest): PaginatedLibraryEntries

    suspend fun item(id: String): ItemDetail

    suspend fun watchedSnapshot(id: String): PlaybackSyncResponse?

    suspend fun changeWatched(id: String, request: PlaybackSyncRequest): PlaybackSyncResponse

    /** Null means playback will use the server. A new download starts at zero. */
    suspend fun localPlayAction(id: String): DetailPlayAction?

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
}
