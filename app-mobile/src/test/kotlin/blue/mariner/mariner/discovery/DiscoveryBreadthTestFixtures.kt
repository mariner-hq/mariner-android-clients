package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.AddCollectionItemRequest
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.CollectionResponse
import blue.mariner.mariner.core.api.GenreResponse
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.PaginatedPeopleResponse
import blue.mariner.mariner.core.api.PersonResponse
import blue.mariner.mariner.core.api.SmartPlaylistRequest
import blue.mariner.mariner.core.api.SmartPlaylistResponse
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import org.junit.Test

internal data class FavoriteCall(val offset: Long?, val limit: Long?)

internal data class CollectionItemsCall(val id: String, val offset: Long?, val limit: Long?)

internal data class AddItemCall(val id: String, val request: AddCollectionItemRequest)

internal data class RemoveItemCall(val id: String, val itemId: String)

internal data class SmartPlaylistSaveCall(val id: String?, val request: SmartPlaylistRequest)

internal data class SmartPlaylistItemsCall(val id: String, val offset: Long?, val limit: Long?)

internal data class GenreItemsCall(val id: String, val offset: Long?, val limit: Long?)

internal data class PeopleCall(
    val offset: Long?,
    val limit: Long?,
    val sort: String?,
    val direction: String?,
    val role: String?
)

internal data class PersonCreditsCall(val id: String, val offset: Long?, val limit: Long?)

internal class FakeDiscoveryBreadthGateway : DiscoveryBreadthGateway {
    override var favoritesRevision = 0L
        private set
    val browseCalls = CopyOnWriteArrayList<BrowseRequest>()
    val favoriteCalls = CopyOnWriteArrayList<FavoriteCall>()
    val addFavoriteCalls = CopyOnWriteArrayList<String>()
    val removeFavoriteCalls = CopyOnWriteArrayList<String>()
    val browseFavoritesCalls = CopyOnWriteArrayList<BrowseRequest>()
    val collectionsCalls = CopyOnWriteArrayList<Pair<String?, String?>>()
    val createCollectionCalls = CopyOnWriteArrayList<String>()
    val collectionCalls = CopyOnWriteArrayList<String>()
    val updateCollectionCalls = CopyOnWriteArrayList<Pair<String, String>>()
    val deleteCollectionCalls = CopyOnWriteArrayList<String>()
    val collectionItemsCalls = CopyOnWriteArrayList<CollectionItemsCall>()
    val addCollectionItemCalls = CopyOnWriteArrayList<AddItemCall>()
    val removeCollectionItemCalls = CopyOnWriteArrayList<RemoveItemCall>()
    val smartPlaylistsCalls = CopyOnWriteArrayList<Unit>()
    val saveSmartPlaylistCalls = CopyOnWriteArrayList<SmartPlaylistSaveCall>()
    val smartPlaylistCalls = CopyOnWriteArrayList<String>()
    val deleteSmartPlaylistCalls = CopyOnWriteArrayList<String>()
    val smartPlaylistItemsCalls = CopyOnWriteArrayList<SmartPlaylistItemsCall>()
    val genresCalls = CopyOnWriteArrayList<Unit>()
    val genreCalls = CopyOnWriteArrayList<String>()
    val genreItemsCalls = CopyOnWriteArrayList<GenreItemsCall>()
    val peopleCalls = CopyOnWriteArrayList<PeopleCall>()
    val personCalls = CopyOnWriteArrayList<String>()
    val personCreditsCalls = CopyOnWriteArrayList<PersonCreditsCall>()
    val librariesCalls = CopyOnWriteArrayList<Unit>()

    var browseHandler: suspend (BrowseRequest) -> PaginatedLibraryEntries = {
        PaginatedLibraryEntries()
    }
    var favoritesHandler: suspend (Long?, Long?) -> PaginatedMediaItems = { _, _ ->
        PaginatedMediaItems()
    }
    var addFavoriteHandler: suspend (String) -> Unit = {}
    var removeFavoriteHandler: suspend (String) -> Unit = {}
    var browseFavoritesHandler: suspend (BrowseRequest) -> PaginatedMediaItems = {
        PaginatedMediaItems()
    }
    var collectionsHandler: suspend (String?, String?) -> List<CollectionResponse> = { _, _ ->
        emptyList()
    }
    var createCollectionHandler: suspend (String) -> CollectionResponse = { name ->
        sampleCollection(id = "collection-new", name = name, itemCount = 0)
    }
    var collectionHandler: suspend (String) -> CollectionResponse = { id ->
        sampleCollection(id = id, name = "Collection $id", itemCount = 0)
    }
    var updateCollectionHandler: suspend (String, String) -> CollectionResponse = { id, name ->
        sampleCollection(id = id, name = name, itemCount = 0)
    }
    var deleteCollectionHandler: suspend (String) -> Unit = {}
    var collectionItemsHandler: suspend (
        String,
        Long?,
        Long?
    ) -> PaginatedLibraryEntries = { _, _, _ ->
        PaginatedLibraryEntries()
    }
    var addCollectionItemHandler: suspend (String, AddCollectionItemRequest) -> Unit = { _, _ -> }
    var removeCollectionItemHandler: suspend (String, String) -> Unit = { _, _ -> }
    var smartPlaylistsHandler: suspend () -> List<SmartPlaylistResponse> = { emptyList() }
    var createSmartPlaylistHandler: suspend (
        SmartPlaylistRequest
    ) -> SmartPlaylistResponse = { request ->
        sampleSmartPlaylist(id = "playlist-new", name = request.name, request = request)
    }
    var smartPlaylistHandler: suspend (String) -> SmartPlaylistResponse = { id ->
        sampleSmartPlaylist(id = id, name = "Playlist $id")
    }
    var updateSmartPlaylistHandler: suspend (
        String,
        SmartPlaylistRequest
    ) -> SmartPlaylistResponse =
        { id, request ->
            sampleSmartPlaylist(id = id, name = request.name, request = request)
        }
    var deleteSmartPlaylistHandler: suspend (String) -> Unit = {}
    var smartPlaylistItemsHandler: suspend (String, Long?, Long?) -> PaginatedLibraryEntries =
        { _, _, _ -> PaginatedLibraryEntries() }
    var genresHandler: suspend () -> List<GenreResponse> = { emptyList() }
    var genreHandler: suspend (String) -> GenreResponse = { id ->
        sampleGenre(id = id, key = "drama", name = "Drama")
    }
    var genreItemsHandler: suspend (String, Long?, Long?) -> PaginatedLibraryEntries =
        { _, _, _ -> PaginatedLibraryEntries() }
    var peopleHandler: suspend (
        Long?,
        Long?,
        String?,
        String?,
        String?
    ) -> PaginatedPeopleResponse =
        { _, _, _, _, _ -> PaginatedPeopleResponse() }
    var personHandler: suspend (String) -> PersonResponse = { id ->
        samplePerson(id = id, name = "Person $id")
    }
    var personCreditsHandler: suspend (String, Long?, Long?) -> PaginatedLibraryEntries =
        { _, _, _ -> PaginatedLibraryEntries() }
    var librariesHandler: suspend () -> List<MediaLibrary> = { emptyList() }

    override suspend fun browse(request: BrowseRequest): PaginatedLibraryEntries {
        browseCalls += request
        return browseHandler(request)
    }

    override suspend fun favorites(offset: Long?, limit: Long?): PaginatedMediaItems {
        favoriteCalls += FavoriteCall(offset, limit)
        return favoritesHandler(offset, limit)
    }

    override suspend fun addFavorite(itemId: String) {
        addFavoriteCalls += itemId
        addFavoriteHandler(itemId)
        favoritesRevision++
    }

    override suspend fun removeFavorite(itemId: String) {
        removeFavoriteCalls += itemId
        removeFavoriteHandler(itemId)
        favoritesRevision++
    }

    override suspend fun browseFavorites(request: BrowseRequest): PaginatedMediaItems {
        browseFavoritesCalls += request
        return browseFavoritesHandler(request)
    }

    override suspend fun collections(
        containsItemId: String?,
        containsShowId: String?
    ): List<CollectionResponse> {
        collectionsCalls += containsItemId to containsShowId
        return collectionsHandler(containsItemId, containsShowId)
    }

    override suspend fun createCollection(name: String): CollectionResponse {
        createCollectionCalls += name
        return createCollectionHandler(name)
    }

    override suspend fun collection(id: String): CollectionResponse {
        collectionCalls += id
        return collectionHandler(id)
    }

    override suspend fun updateCollection(id: String, name: String): CollectionResponse {
        updateCollectionCalls += id to name
        return updateCollectionHandler(id, name)
    }

    override suspend fun deleteCollection(id: String) {
        deleteCollectionCalls += id
        deleteCollectionHandler(id)
    }

    override suspend fun collectionItems(
        id: String,
        offset: Long?,
        limit: Long?
    ): PaginatedLibraryEntries {
        collectionItemsCalls += CollectionItemsCall(id, offset, limit)
        return collectionItemsHandler(id, offset, limit)
    }

    override suspend fun addCollectionItem(id: String, request: AddCollectionItemRequest) {
        addCollectionItemCalls += AddItemCall(id, request)
        addCollectionItemHandler(id, request)
    }

    override suspend fun removeCollectionItem(id: String, itemId: String) {
        removeCollectionItemCalls += RemoveItemCall(id, itemId)
        removeCollectionItemHandler(id, itemId)
    }

    override suspend fun smartPlaylists(): List<SmartPlaylistResponse> {
        smartPlaylistsCalls += Unit
        return smartPlaylistsHandler()
    }

    override suspend fun createSmartPlaylist(request: SmartPlaylistRequest): SmartPlaylistResponse {
        saveSmartPlaylistCalls += SmartPlaylistSaveCall(null, request)
        return createSmartPlaylistHandler(request)
    }

    override suspend fun smartPlaylist(id: String): SmartPlaylistResponse {
        smartPlaylistCalls += id
        return smartPlaylistHandler(id)
    }

    override suspend fun updateSmartPlaylist(
        id: String,
        request: SmartPlaylistRequest
    ): SmartPlaylistResponse {
        saveSmartPlaylistCalls += SmartPlaylistSaveCall(id, request)
        return updateSmartPlaylistHandler(id, request)
    }

    override suspend fun deleteSmartPlaylist(id: String) {
        deleteSmartPlaylistCalls += id
        deleteSmartPlaylistHandler(id)
    }

    override suspend fun smartPlaylistItems(
        id: String,
        offset: Long?,
        limit: Long?
    ): PaginatedLibraryEntries {
        smartPlaylistItemsCalls += SmartPlaylistItemsCall(id, offset, limit)
        return smartPlaylistItemsHandler(id, offset, limit)
    }

    override suspend fun genres(): List<GenreResponse> {
        genresCalls += Unit
        return genresHandler()
    }

    override suspend fun genre(id: String): GenreResponse {
        genreCalls += id
        return genreHandler(id)
    }

    override suspend fun genreItems(
        id: String,
        offset: Long?,
        limit: Long?
    ): PaginatedLibraryEntries {
        genreItemsCalls += GenreItemsCall(id, offset, limit)
        return genreItemsHandler(id, offset, limit)
    }

    override suspend fun people(
        offset: Long?,
        limit: Long?,
        sort: String?,
        direction: String?,
        role: String?
    ): PaginatedPeopleResponse {
        peopleCalls += PeopleCall(offset, limit, sort, direction, role)
        return peopleHandler(offset, limit, sort, direction, role)
    }

    override suspend fun person(id: String): PersonResponse {
        personCalls += id
        return personHandler(id)
    }

    override suspend fun personCredits(
        id: String,
        offset: Long?,
        limit: Long?
    ): PaginatedLibraryEntries {
        personCreditsCalls += PersonCreditsCall(id, offset, limit)
        return personCreditsHandler(id, offset, limit)
    }

    override suspend fun libraries(): List<MediaLibrary> {
        librariesCalls += Unit
        return librariesHandler()
    }
}

internal fun sampleCollection(
    id: String = "collection-1",
    name: String = "Weekend",
    itemCount: Long = 2,
    containsTarget: Boolean? = null
): CollectionResponse = CollectionResponse(
    id = id,
    name = name,
    itemCount = itemCount,
    containsTarget = containsTarget,
    createdAt = 1L,
    updatedAt = 2L
)

internal fun sampleGenre(
    id: String = "genre-1",
    key: String = "science_fiction",
    name: String = "Science fiction",
    itemCount: Long = 3,
    imageUrl: String? = null
): GenreResponse = GenreResponse(
    id = id,
    key = key,
    name = name,
    itemCount = itemCount,
    imageUrl = imageUrl,
    createdAt = 1L,
    updatedAt = 2L
)

internal fun samplePerson(
    id: String = "person-1",
    name: String = "Jane Doe",
    creditCount: Long = 4
): PersonResponse = PersonResponse(
    id = id,
    name = name,
    creditCount = creditCount,
    createdAt = 1L,
    updatedAt = 2L
)

internal fun sampleSmartPlaylist(
    id: String = "playlist-1",
    name: String = "Recent dramas",
    rules: JsonElement? = null,
    sorts: String? = null,
    request: SmartPlaylistRequest? = null
): SmartPlaylistResponse = SmartPlaylistResponse(
    id = id,
    name = request?.name ?: name,
    rules = request?.rules ?: rules ?: JsonNull,
    sorts = request?.sorts?.joinToString(",") ?: sorts,
    createdAt = 1L,
    updatedAt = 2L
)

internal class DiscoveryBreadthTestFixturesTest {
    @Test
    fun `fake breadth gateway exposes empty default responses and records calls`() =
        kotlinx.coroutines.test.runTest {
            val gateway = FakeDiscoveryBreadthGateway()
            org.junit.Assert.assertEquals(0L, gateway.favorites().total)
            org.junit.Assert.assertEquals(1, gateway.favoriteCalls.size)
            org.junit.Assert.assertEquals("Collection c1", gateway.collection("c1").name)
            org.junit.Assert.assertEquals(listOf("c1"), gateway.collectionCalls)
        }
}
