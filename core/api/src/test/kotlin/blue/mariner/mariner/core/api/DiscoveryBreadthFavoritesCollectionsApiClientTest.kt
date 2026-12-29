package blue.mariner.mariner.core.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryBreadthFavoritesCollectionsApiClientTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `favorites list sends pagination and decodes item summaries`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("PaginatedMediaItems")))
        server.enqueue(
            jsonResponse(200, """{"items":[],"total":0,"offset":0,"limit":20}""")
        )

        val page = client.favorites(offset = 5L, limit = 10L)
        val defaultPage = client.favorites()

        val paged = server.expectRequest("GET", "/api/v1/favorites?offset=5&limit=10")
        paged.assertAuthenticated()
        assertEquals("/api/v1/favorites", server.takeRequest().target)
        assertEquals(1, page.items.size)
        val item = page.items.single()
        assertEquals("item-1", item.id)
        assertEquals("album-1", item.albumId)
        assertEquals(1_704_067_500L, item.missingSince)
        assertTrue(item.favorited)
        assertEquals(1L, page.total)
        assertEquals(20L, page.limit)
        assertEquals("next-cursor", page.nextCursor)
        assertTrue(defaultPage.items.isEmpty())
    }

    @Test
    fun `add and remove favorite escape item ids and send no body on 204`() = apiTest {
        repeat(2) { server.enqueue(MockResponse.Builder().code(204).build()) }

        client.addFavorite("item/1?raw")
        client.removeFavorite("item/2 raw")

        val add = server.expectRequest("PUT", "/api/v1/favorites/item%2F1%3Fraw")
        assertEquals("Bearer session-token", add.headers["Authorization"])
        assertEquals(0, add.body?.size ?: 0)

        val remove = server.expectRequest("DELETE", "/api/v1/favorites/item%2F2%20raw")
        assertEquals(0, remove.body?.size ?: 0)
    }

    @Test
    fun `browse favorites posts the raw filter tree and decodes items`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("PaginatedMediaItems")))
        val filterJson = """{"kind":"clause","field":"year","operator":"gte",""" +
            """"value":{"type":"number","value":2020}}"""
        val filter = json.parseToJsonElement(filterJson)

        val page = client.browseFavorites(
            BrowseRequest(
                scope = BrowseScope(kind = "favorites"),
                filter = filter,
                sorts = listOf("added_desc"),
                offset = 0L,
                limit = 20L
            )
        )

        val request = server.expectRequest("POST", "/api/v1/browse/favorites")
        assertEquals(
            "application/json",
            request.headers["Content-Type"]?.substringBefore(';')
        )
        val body = request.jsonBody()
        val scope = body.getValue("scope").jsonObject
        assertEquals("favorites", scope.getValue("kind").jsonPrimitive.content)
        assertEquals(filter, body.getValue("filter"))
        assertEquals(
            listOf("added_desc"),
            body.getValue("sorts").jsonArray.map { it.jsonPrimitive.content }
        )
        assertEquals(1, page.items.size)
        assertEquals("Sample Movie", page.items.single().title)
    }

    @Test
    fun `collections list sends one optional membership probe and decodes counts`() = apiTest {
        repeat(3) { server.enqueue(jsonResponse(200, "[${fixture("CollectionResponse")}]")) }

        val all = client.collections()
        val byItem = client.collections(containsItemId = "item-1")
        val byShow = client.collections(containsShowId = "show-1")
        val both = runCatching {
            client.collections(containsItemId = "item-1", containsShowId = "show-1")
        }.exceptionOrNull()

        assertEquals("/api/v1/collections", server.takeRequest().target)
        assertEquals(
            "/api/v1/collections?contains_item_id=item-1",
            server.takeRequest().target
        )
        assertEquals(
            "/api/v1/collections?contains_show_id=show-1",
            server.takeRequest().target
        )
        assertTrue(both is IllegalArgumentException)
        assertTrue(both?.message.orEmpty().contains("not both"))
        assertEquals(3, server.requestCount)
        listOf(all, byItem, byShow).forEach { collections ->
            val collection = collections.single()
            assertEquals("collection-1", collection.id)
            assertEquals("Favorites 2026", collection.name)
            assertEquals(2L, collection.itemCount)
            assertTrue(collection.containsTarget == true)
            assertEquals(1_704_067_200L, collection.createdAt)
        }
    }

    @Test
    fun `collection create requires a 201 body and collection calls escape paths`() = apiTest {
        server.enqueue(jsonResponse(201, fixture("CollectionResponse")))
        server.enqueue(
            MockResponse.Builder()
                .code(201)
                .addHeader("Content-Type", "application/json")
                .build()
        )
        server.enqueue(jsonResponse(200, fixture("CollectionResponse")))
        server.enqueue(jsonResponse(200, fixture("CollectionResponse")))
        server.enqueue(MockResponse.Builder().code(204).build())

        val created = client.createCollection(CollectionRequest(name = "Favorites 2026"))
        val emptyError = runCatching {
            client.createCollection(CollectionRequest(name = "Empty"))
        }.exceptionOrNull()
        val loaded = client.collection("collection/1?raw")
        val updated = client.updateCollection(
            "collection/2",
            CollectionRequest(name = "Renamed")
        )
        client.deleteCollection("collection/3")

        val createRequest = server.expectRequest("POST", "/api/v1/collections")
        val createBody = createRequest.jsonBody()
        assertEquals(setOf("name"), createBody.keys)
        assertEquals(
            "Favorites 2026",
            createBody.getValue("name").jsonPrimitive.content
        )
        assertEquals("collection-1", created.id)
        assertEquals(2L, created.itemCount)
        assertTrue(emptyError is MarinerError.Decoding)
        val emptyCreate = server.takeRequest()
        assertEquals("POST", emptyCreate.method)
        val emptyBody = emptyCreate.jsonBody()
        assertEquals("Empty", emptyBody.getValue("name").jsonPrimitive.content)

        server.expectRequest("GET", "/api/v1/collections/collection%2F1%3Fraw")
        assertEquals("collection-1", loaded.id)

        val updateRequest = server.expectRequest("PUT", "/api/v1/collections/collection%2F2")
        val updateBody = updateRequest.jsonBody()
        assertEquals("Renamed", updateBody.getValue("name").jsonPrimitive.content)
        assertEquals("collection-1", updated.id)

        val deleteRequest = server.expectRequest("DELETE", "/api/v1/collections/collection%2F3")
        assertEquals(0, deleteRequest.body?.size ?: 0)
    }

    @Test
    fun `collection items paginate and add and remove members with nullable targets`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("PaginatedLibraryEntries")))
        server.enqueue(jsonResponse(200, fixture("PaginatedLibraryEntries")))
        server.enqueue(MockResponse.Builder().code(204).build())
        server.enqueue(MockResponse.Builder().code(204).build())
        server.enqueue(MockResponse.Builder().code(204).build())

        val page = client.collectionItems("collection/1", offset = 5L, limit = 10L)
        val defaultPage = client.collectionItems("collection/1")
        client.addCollectionItem(
            "collection/1",
            AddCollectionItemRequest(mediaItemId = "item-1")
        )
        client.addCollectionItem(
            "collection/1",
            AddCollectionItemRequest(showId = "show-1")
        )
        client.removeCollectionItem("collection/1", "item/2?raw")

        assertEquals(
            "/api/v1/collections/collection%2F1/items?offset=5&limit=10",
            server.takeRequest().target
        )
        assertEquals(
            "/api/v1/collections/collection%2F1/items",
            server.takeRequest().target
        )
        assertEquals(1, page.items.size)
        assertEquals("Sample Movie", page.items.single().item?.title)
        assertEquals("movie", page.items.single().kind)
        assertEquals("next-cursor", page.nextCursor)
        assertEquals(1, defaultPage.items.size)

        val itemAdd = server.expectRequest("POST", "/api/v1/collections/collection%2F1/items")
        val itemAddBody = itemAdd.jsonBody()
        assertEquals(setOf("media_item_id"), itemAddBody.keys)
        assertEquals("item-1", itemAddBody.getValue("media_item_id").jsonPrimitive.content)

        val showAdd = server.takeRequest()
        val showAddBody = showAdd.jsonBody()
        assertEquals(setOf("show_id"), showAddBody.keys)
        assertEquals("show-1", showAddBody.getValue("show_id").jsonPrimitive.content)

        val remove = server.takeRequest()
        assertEquals("DELETE", remove.method)
        assertEquals(
            "/api/v1/collections/collection%2F1/items/item%2F2%3Fraw",
            remove.target
        )
        assertEquals(0, remove.body?.size ?: 0)
    }

    @Test
    fun `favorites and collections map 401 404 422 and conflict errors`() = apiTest {
        server.enqueue(jsonResponse(401, """{"code":"unauthorized","message":"no"}"""))
        server.enqueue(jsonResponse(404, """{"code":"not_found","message":"item missing"}"""))
        server.enqueue(jsonResponse(422, """{"code":"unprocessable_entity","message":"bad"}"""))
        server.enqueue(jsonResponse(409, """{"code":"conflict","message":"duplicate"}"""))
        server.enqueue(
            jsonResponse(
                422,
                """{"code":"unprocessable_entity","message":"one target only"}"""
            )
        )

        assertEquals(
            MarinerError.Unauthorized(),
            runCatching { client.favorites() }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(404, "item missing", "not_found"),
            runCatching { client.addFavorite("missing") }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(422, "bad", "unprocessable_entity"),
            runCatching { client.collection("bad") }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(409, "duplicate", "conflict"),
            runCatching { client.createCollection(CollectionRequest("Dup")) }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(422, "one target only", "unprocessable_entity"),
            runCatching { client.collections() }.exceptionOrNull()
        )
    }

    @Test
    fun `favorites and collection calls reject unsafe ids before sending requests`() = apiTest {
        listOf("", "..", "../secret", "a\\b", "a%2Fb").forEach { unsafe ->
            assertRejected { client.addFavorite(unsafe) }
            assertRejected { client.removeFavorite(unsafe) }
            assertRejected { client.collection(unsafe) }
            assertRejected {
                client.updateCollection(unsafe, CollectionRequest(name = "Name"))
            }
            assertRejected { client.deleteCollection(unsafe) }
            assertRejected { client.collectionItems(unsafe) }
            assertRejected {
                client.addCollectionItem(unsafe, AddCollectionItemRequest(mediaItemId = "i"))
            }
            assertRejected { client.removeCollectionItem(unsafe, "item-1") }
            assertRejected { client.removeCollectionItem("collection-1", unsafe) }
        }
        assertEquals(0, server.requestCount)
    }
}
