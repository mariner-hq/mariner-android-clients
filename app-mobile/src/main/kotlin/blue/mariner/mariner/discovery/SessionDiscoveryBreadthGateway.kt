package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.AddCollectionItemRequest
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.CollectionRequest
import blue.mariner.mariner.core.api.CollectionResponse
import blue.mariner.mariner.core.api.GenreResponse
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.PaginatedPeopleResponse
import blue.mariner.mariner.core.api.PersonResponse
import blue.mariner.mariner.core.api.SmartPlaylistRequest
import blue.mariner.mariner.core.api.SmartPlaylistResponse
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException

/**
 * Production discovery-breadth gateway over the live authenticated API client.
 * Every call captures the signed-in account before the request and rejects a
 * result that arrives after sign-out or an account switch, mirroring the
 * party gateway fencing rules.
 */
class SessionDiscoveryBreadthGateway(private val sessionGateway: SessionGateway) :
    DiscoveryBreadthGateway {
    private val favoriteWrites = AtomicLong()
    override val favoritesRevision: Long get() = favoriteWrites.get()

    override suspend fun browse(request: BrowseRequest): PaginatedLibraryEntries =
        fenced { client -> client.browse(request) }

    override suspend fun favorites(offset: Long?, limit: Long?): PaginatedMediaItems =
        fenced { client -> client.favorites(offset, limit) }

    override suspend fun addFavorite(itemId: String) {
        fenced { client -> client.addFavorite(itemId) }
        favoriteWrites.incrementAndGet()
    }

    override suspend fun removeFavorite(itemId: String) {
        fenced { client -> client.removeFavorite(itemId) }
        favoriteWrites.incrementAndGet()
    }

    override suspend fun browseFavorites(request: BrowseRequest): PaginatedMediaItems =
        fenced { client -> client.browseFavorites(request) }

    override suspend fun collections(
        containsItemId: String?,
        containsShowId: String?
    ): List<CollectionResponse> {
        require(containsItemId == null || containsShowId == null) {
            "collections accepts at most one membership probe: " +
                "containsItemId or containsShowId, not both"
        }
        return fenced { client ->
            client.collections(containsItemId, containsShowId)
        }
    }

    override suspend fun createCollection(name: String): CollectionResponse = fenced { client ->
        client.createCollection(CollectionRequest(name = name))
    }

    override suspend fun collection(id: String): CollectionResponse = fenced { client ->
        client.collection(id)
    }

    override suspend fun updateCollection(id: String, name: String): CollectionResponse =
        fenced { client -> client.updateCollection(id, CollectionRequest(name = name)) }

    override suspend fun deleteCollection(id: String) = fenced { client ->
        client.deleteCollection(id)
    }

    override suspend fun collectionItems(
        id: String,
        offset: Long?,
        limit: Long?
    ): PaginatedLibraryEntries = fenced { client ->
        client.collectionItems(id, offset, limit)
    }

    override suspend fun addCollectionItem(id: String, request: AddCollectionItemRequest) =
        fenced { client -> client.addCollectionItem(id, request) }

    override suspend fun removeCollectionItem(id: String, itemId: String) = fenced { client ->
        client.removeCollectionItem(id, itemId)
    }

    override suspend fun smartPlaylists(): List<SmartPlaylistResponse> = fenced { client ->
        client.smartPlaylists()
    }

    override suspend fun createSmartPlaylist(request: SmartPlaylistRequest): SmartPlaylistResponse =
        fenced { client -> client.createSmartPlaylist(request) }

    override suspend fun smartPlaylist(id: String): SmartPlaylistResponse = fenced { client ->
        client.smartPlaylist(id)
    }

    override suspend fun updateSmartPlaylist(
        id: String,
        request: SmartPlaylistRequest
    ): SmartPlaylistResponse = fenced { client -> client.updateSmartPlaylist(id, request) }

    override suspend fun deleteSmartPlaylist(id: String) = fenced { client ->
        client.deleteSmartPlaylist(id)
    }

    override suspend fun smartPlaylistItems(
        id: String,
        offset: Long?,
        limit: Long?
    ): PaginatedLibraryEntries = fenced { client ->
        client.smartPlaylistItems(id, offset, limit)
    }

    override suspend fun genres(): List<GenreResponse> = fenced { client -> client.genres() }

    override suspend fun genre(id: String): GenreResponse = fenced { client -> client.genre(id) }

    override suspend fun genreItems(
        id: String,
        offset: Long?,
        limit: Long?
    ): PaginatedLibraryEntries = fenced { client ->
        client.genreItems(id, offset, limit)
    }

    override suspend fun people(
        offset: Long?,
        limit: Long?,
        sort: String?,
        direction: String?,
        role: String?
    ): PaginatedPeopleResponse = fenced { client ->
        client.people(offset, limit, sort, direction, role)
    }

    override suspend fun person(id: String): PersonResponse = fenced { client ->
        client.person(id)
    }

    override suspend fun personCredits(
        id: String,
        offset: Long?,
        limit: Long?
    ): PaginatedLibraryEntries = fenced { client ->
        client.personCredits(id, offset, limit)
    }

    override suspend fun libraries(): List<MediaLibrary> = fenced { client ->
        client.home().libraries
    }

    private suspend fun <T> fenced(block: suspend (MarinerApiClient) -> T): T {
        val session = sessionGateway.session.value ?: throw MarinerError.Unauthorized()
        val account = AccountIdentity.from(session)
        val client = sessionGateway.authenticatedClient() ?: throw MarinerError.Unauthorized()
        val result = try {
            block(client)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            throw error
        } catch (error: SerializationException) {
            throw MarinerError.Decoding(error)
        } catch (error: IllegalArgumentException) {
            throw MarinerError.Decoding(error)
        }
        val current = sessionGateway.session.value?.let(AccountIdentity::from)
        if (current != account) throw MarinerError.Unauthorized()
        return result
    }
}
