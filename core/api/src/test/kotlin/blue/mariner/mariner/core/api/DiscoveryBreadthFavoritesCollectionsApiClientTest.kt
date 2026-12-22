package blue.mariner.mariner.core.api

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryBreadthFavoritesCollectionsApiClientTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `favorites list sends pagination and decodes item summaries`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("PaginatedMediaItems")))
            server.enqueue(
                jsonResponse(200, """{"items":[],"total":0,"offset":0,"limit":20}""")
            )
            server.start()
            val client = client(server)

            val page = client.favorites(offset = 5L, limit = 10L)
            val defaultPage = client.favorites()

            val paged = server.takeRequest()
            assertEquals("GET", paged.method)
            assertEquals("/api/v1/favorites?offset=5&limit=10", paged.target)
            assertEquals("Bearer session-token", paged.headers["Authorization"])
            assertEquals("device-token", paged.headers["X-Mariner-Device"])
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
    }

    @Test
    fun `add and remove favorite escape item ids and send no body on 204`() = runTest {
        MockWebServer().use { server ->
            repeat(2) { server.enqueue(MockResponse.Builder().code(204).build()) }
            server.start()
            val client = client(server)

            client.addFavorite("item/1?raw")
            client.removeFavorite("item/2 raw")

            val add = server.takeRequest()
            assertEquals("PUT", add.method)
            assertEquals("/api/v1/favorites/item%2F1%3Fraw", add.target)
            assertEquals("Bearer session-token", add.headers["Authorization"])
            assertEquals(0, add.body?.size ?: 0)

            val remove = server.takeRequest()
            assertEquals("DELETE", remove.method)
            assertEquals("/api/v1/favorites/item%2F2%20raw", remove.target)
            assertEquals(0, remove.body?.size ?: 0)
        }
    }

    @Test
    fun `browse favorites posts the raw filter tree and decodes items`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("PaginatedMediaItems")))
            server.start()
            val client = client(server)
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

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/v1/browse/favorites", request.target)
            assertEquals(
                "application/json",
                request.headers["Content-Type"]?.substringBefore(';')
            )
            val body = json.parseToJsonElement(checkNotNull(request.body).utf8()).jsonObject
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
    }

    @Test
    fun `collections list sends optional membership probes and decodes counts`() = runTest {
        MockWebServer().use { server ->
            repeat(4) { server.enqueue(jsonResponse(200, "[${fixture("CollectionResponse")}]")) }
            server.start()
            val client = client(server)

            val all = client.collections()
            val byItem = client.collections(containsItemId = "item-1")
            val byShow = client.collections(containsShowId = "show-1")
            val both = client.collections(containsItemId = "item-1", containsShowId = "show-1")

            assertEquals("/api/v1/collections", server.takeRequest().target)
            assertEquals(
                "/api/v1/collections?contains_item_id=item-1",
                server.takeRequest().target
            )
            assertEquals(
                "/api/v1/collections?contains_show_id=show-1",
                server.takeRequest().target
            )
            assertEquals(
                "/api/v1/collections?contains_item_id=item-1&contains_show_id=show-1",
                server.takeRequest().target
            )
            listOf(all, byItem, byShow, both).forEach { collections ->
                val collection = collections.single()
                assertEquals("collection-1", collection.id)
                assertEquals("Favorites 2026", collection.name)
                assertEquals(2L, collection.itemCount)
                assertTrue(collection.containsTarget == true)
                assertEquals(1_704_067_200L, collection.createdAt)
            }
        }
    }

    @Test
    fun `collection create requires a 201 body and collection calls escape paths`() = runTest {
        MockWebServer().use { server ->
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
            server.start()
            val client = client(server)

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

            val createRequest = server.takeRequest()
            assertEquals("POST", createRequest.method)
            assertEquals("/api/v1/collections", createRequest.target)
            val createBody = json.parseToJsonElement(
                checkNotNull(createRequest.body).utf8()
            ).jsonObject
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
            val emptyBody = json.parseToJsonElement(
                checkNotNull(emptyCreate.body).utf8()
            ).jsonObject
            assertEquals("Empty", emptyBody.getValue("name").jsonPrimitive.content)

            val getRequest = server.takeRequest()
            assertEquals("GET", getRequest.method)
            assertEquals("/api/v1/collections/collection%2F1%3Fraw", getRequest.target)
            assertEquals("collection-1", loaded.id)

            val updateRequest = server.takeRequest()
            assertEquals("PUT", updateRequest.method)
            assertEquals("/api/v1/collections/collection%2F2", updateRequest.target)
            val updateBody = json.parseToJsonElement(
                checkNotNull(updateRequest.body).utf8()
            ).jsonObject
            assertEquals("Renamed", updateBody.getValue("name").jsonPrimitive.content)
            assertEquals("collection-1", updated.id)

            val deleteRequest = server.takeRequest()
            assertEquals("DELETE", deleteRequest.method)
            assertEquals("/api/v1/collections/collection%2F3", deleteRequest.target)
            assertEquals(0, deleteRequest.body?.size ?: 0)
        }
    }

    @Test
    fun `collection items paginate and add and remove members with nullable targets`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("PaginatedLibraryEntries")))
            server.enqueue(jsonResponse(200, fixture("PaginatedLibraryEntries")))
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(MockResponse.Builder().code(204).build())
            server.start()
            val client = client(server)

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

            val itemAdd = server.takeRequest()
            assertEquals("POST", itemAdd.method)
            assertEquals("/api/v1/collections/collection%2F1/items", itemAdd.target)
            val itemAddBody = json.parseToJsonElement(
                checkNotNull(itemAdd.body).utf8()
            ).jsonObject
            assertEquals(setOf("media_item_id"), itemAddBody.keys)
            assertEquals("item-1", itemAddBody.getValue("media_item_id").jsonPrimitive.content)

            val showAdd = server.takeRequest()
            val showAddBody = json.parseToJsonElement(
                checkNotNull(showAdd.body).utf8()
            ).jsonObject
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
    }

    @Test
    fun `favorites and collections map 401 404 422 and conflict errors`() = runTest {
        MockWebServer().use { server ->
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
            server.start()
            val client = client(server)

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
                runCatching {
                    client.collections(containsItemId = "item-1", containsShowId = "show-1")
                }.exceptionOrNull()
            )
        }
    }

    @Test
    fun `favorites and collection calls reject unsafe ids before sending requests`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val client = client(server)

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

    private suspend fun assertRejected(block: suspend () -> Unit) {
        val error = runCatching { block() }.exceptionOrNull()
        assertTrue(
            "expected IllegalArgumentException but was $error",
            error is IllegalArgumentException
        )
    }

    private fun client(server: MockWebServer): MarinerApiClient = MarinerApiClient(
        server.url("/").toString(),
        credentials = AuthCredentialsProvider {
            AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
        },
        languageProvider = { "fr-CA" }
    )

    private fun jsonResponse(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun fixture(name: String): String = fixtures().getValue(name).toString()

    private fun fixtures(): JsonObject {
        val stream = checkNotNull(
            javaClass.classLoader?.getResourceAsStream("contracts/openapi-dto-fixtures.json")
        ) { "missing contract fixtures" }
        return json.parseToJsonElement(stream.bufferedReader().use { it.readText() }).jsonObject
    }
}
