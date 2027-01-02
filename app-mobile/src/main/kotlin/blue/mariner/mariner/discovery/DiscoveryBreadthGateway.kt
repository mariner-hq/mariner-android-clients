package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.AddCollectionItemRequest
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.CollectionResponse
import blue.mariner.mariner.core.api.GenreResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.PaginatedPeopleResponse
import blue.mariner.mariner.core.api.PersonResponse
import blue.mariner.mariner.core.api.SmartPlaylistRequest
import blue.mariner.mariner.core.api.SmartPlaylistResponse

/**
 * App-facing Milestone 7 discovery operations: favorites, collections, smart
 * playlists, genres and people. Implementations wrap the authenticated API
 * boundary and keep tokens and protocol errors out of the UI.
 */
interface DiscoveryBreadthGateway {
    /** Invalidate retained favorites after a confirmed write from another destination. */
    val favoritesRevision: Long get() = 0L

    suspend fun browse(request: BrowseRequest): PaginatedLibraryEntries

    suspend fun favorites(offset: Long? = null, limit: Long? = null): PaginatedMediaItems

    suspend fun addFavorite(itemId: String)

    suspend fun removeFavorite(itemId: String)

    suspend fun browseFavorites(request: BrowseRequest): PaginatedMediaItems

    /**
     * Lists collections, optionally probing membership for one target.
     * Supplying both [containsItemId] and [containsShowId] is rejected.
     */
    suspend fun collections(
        containsItemId: String? = null,
        containsShowId: String? = null
    ): List<CollectionResponse>

    suspend fun createCollection(name: String): CollectionResponse

    suspend fun collection(id: String): CollectionResponse

    suspend fun updateCollection(id: String, name: String): CollectionResponse

    suspend fun deleteCollection(id: String)

    suspend fun collectionItems(
        id: String,
        offset: Long? = null,
        limit: Long? = null
    ): PaginatedLibraryEntries

    suspend fun addCollectionItem(id: String, request: AddCollectionItemRequest)

    suspend fun removeCollectionItem(id: String, itemId: String)

    suspend fun smartPlaylists(): List<SmartPlaylistResponse>

    suspend fun createSmartPlaylist(request: SmartPlaylistRequest): SmartPlaylistResponse

    suspend fun smartPlaylist(id: String): SmartPlaylistResponse

    suspend fun updateSmartPlaylist(
        id: String,
        request: SmartPlaylistRequest
    ): SmartPlaylistResponse

    suspend fun deleteSmartPlaylist(id: String)

    suspend fun smartPlaylistItems(
        id: String,
        offset: Long? = null,
        limit: Long? = null
    ): PaginatedLibraryEntries

    suspend fun genres(): List<GenreResponse>

    suspend fun genre(id: String): GenreResponse

    suspend fun genreItems(
        id: String,
        offset: Long? = null,
        limit: Long? = null
    ): PaginatedLibraryEntries

    suspend fun people(
        offset: Long? = null,
        limit: Long? = null,
        sort: String? = null,
        direction: String? = null,
        role: String? = null
    ): PaginatedPeopleResponse

    suspend fun person(id: String): PersonResponse

    suspend fun personCredits(
        id: String,
        offset: Long? = null,
        limit: Long? = null
    ): PaginatedLibraryEntries

    /** Library names used by smart-playlist rule summaries. */
    suspend fun libraries(): List<MediaLibrary> = emptyList()

    companion object {
        /** Safe default for tests that do not exercise Milestone 7 actions. */
        val Unavailable: DiscoveryBreadthGateway = object : DiscoveryBreadthGateway {
            override suspend fun browse(request: BrowseRequest): PaginatedLibraryEntries =
                throw MarinerError.Unauthorized()

            override suspend fun favorites(offset: Long?, limit: Long?): PaginatedMediaItems =
                throw MarinerError.Unauthorized()

            override suspend fun addFavorite(itemId: String) = throw MarinerError.Unauthorized()

            override suspend fun removeFavorite(itemId: String) = throw MarinerError.Unauthorized()

            override suspend fun browseFavorites(request: BrowseRequest): PaginatedMediaItems =
                throw MarinerError.Unauthorized()

            override suspend fun collections(
                containsItemId: String?,
                containsShowId: String?
            ): List<CollectionResponse> = throw MarinerError.Unauthorized()

            override suspend fun createCollection(name: String): CollectionResponse =
                throw MarinerError.Unauthorized()

            override suspend fun collection(id: String): CollectionResponse =
                throw MarinerError.Unauthorized()

            override suspend fun updateCollection(id: String, name: String): CollectionResponse =
                throw MarinerError.Unauthorized()

            override suspend fun deleteCollection(id: String) = throw MarinerError.Unauthorized()

            override suspend fun collectionItems(
                id: String,
                offset: Long?,
                limit: Long?
            ): PaginatedLibraryEntries = throw MarinerError.Unauthorized()

            override suspend fun addCollectionItem(id: String, request: AddCollectionItemRequest) =
                throw MarinerError.Unauthorized()

            override suspend fun removeCollectionItem(id: String, itemId: String) =
                throw MarinerError.Unauthorized()

            override suspend fun smartPlaylists(): List<SmartPlaylistResponse> =
                throw MarinerError.Unauthorized()

            override suspend fun createSmartPlaylist(
                request: SmartPlaylistRequest
            ): SmartPlaylistResponse = throw MarinerError.Unauthorized()

            override suspend fun smartPlaylist(id: String): SmartPlaylistResponse =
                throw MarinerError.Unauthorized()

            override suspend fun updateSmartPlaylist(
                id: String,
                request: SmartPlaylistRequest
            ): SmartPlaylistResponse = throw MarinerError.Unauthorized()

            override suspend fun deleteSmartPlaylist(id: String) = throw MarinerError.Unauthorized()

            override suspend fun smartPlaylistItems(
                id: String,
                offset: Long?,
                limit: Long?
            ): PaginatedLibraryEntries = throw MarinerError.Unauthorized()

            override suspend fun genres(): List<GenreResponse> = throw MarinerError.Unauthorized()

            override suspend fun genre(id: String): GenreResponse =
                throw MarinerError.Unauthorized()

            override suspend fun genreItems(
                id: String,
                offset: Long?,
                limit: Long?
            ): PaginatedLibraryEntries = throw MarinerError.Unauthorized()

            override suspend fun people(
                offset: Long?,
                limit: Long?,
                sort: String?,
                direction: String?,
                role: String?
            ): PaginatedPeopleResponse = throw MarinerError.Unauthorized()

            override suspend fun person(id: String): PersonResponse =
                throw MarinerError.Unauthorized()

            override suspend fun personCredits(
                id: String,
                offset: Long?,
                limit: Long?
            ): PaginatedLibraryEntries = throw MarinerError.Unauthorized()
        }
    }
}
