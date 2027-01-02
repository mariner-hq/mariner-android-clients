package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.AddCollectionItemRequest
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SmartPlaylistRequest
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SessionDiscoveryBreadthGatewayTest {
    @Test
    fun `every breadth call throws typed unauthorized without an authenticated client`() = runTest {
        val gateway = SessionDiscoveryBreadthGateway(FakeSessionGateway(initialSession = null))
        assertUnauthorized {
            gateway.browse(BrowseRequest(BrowseScope(kind = "library", id = "lib-1")))
        }
        assertUnauthorized { gateway.favorites() }
        assertUnauthorized { gateway.addFavorite("item-1") }
        assertUnauthorized { gateway.removeFavorite("item-1") }
        assertEquals(0L, gateway.favoritesRevision)
        assertUnauthorized {
            gateway.browseFavorites(BrowseRequest(BrowseScope(kind = "favorites")))
        }
        assertUnauthorized { gateway.collections() }
        assertUnauthorized { gateway.createCollection("Name") }
        assertUnauthorized { gateway.collection("collection-1") }
        assertUnauthorized { gateway.updateCollection("collection-1", "Name") }
        assertUnauthorized { gateway.deleteCollection("collection-1") }
        assertUnauthorized { gateway.collectionItems("collection-1") }
        assertUnauthorized {
            gateway.addCollectionItem(
                "collection-1",
                AddCollectionItemRequest(mediaItemId = "item-1")
            )
        }
        assertUnauthorized { gateway.removeCollectionItem("collection-1", "item-1") }
        assertUnauthorized { gateway.smartPlaylists() }
        assertUnauthorized { gateway.createSmartPlaylist(SmartPlaylistRequest("Name")) }
        assertUnauthorized { gateway.smartPlaylist("playlist-1") }
        assertUnauthorized {
            gateway.updateSmartPlaylist("playlist-1", SmartPlaylistRequest("Name"))
        }
        assertUnauthorized { gateway.deleteSmartPlaylist("playlist-1") }
        assertUnauthorized { gateway.smartPlaylistItems("playlist-1") }
        assertUnauthorized { gateway.genres() }
        assertUnauthorized { gateway.genre("genre-1") }
        assertUnauthorized { gateway.genreItems("genre-1") }
        assertUnauthorized { gateway.people() }
        assertUnauthorized { gateway.person("person-1") }
        assertUnauthorized { gateway.personCredits("person-1") }
        assertUnauthorized { gateway.libraries() }
    }

    @Test
    fun `wraps favorites and collections endpoints with verified params and bodies`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                json(
                    200,
                    """{"items":[{"id":"i1","title":"Arrival"}],"total":1,"offset":0,"limit":20}"""
                )
            )
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(json(200, """{"items":[],"total":0,"offset":0,"limit":1}"""))
            server.enqueue(json(200, "[${collectionJson(contains = true)}]"))
            server.enqueue(json(200, "[${collectionJson(contains = true)}]"))
            server.enqueue(json(201, collectionJson(name = "New", contains = false, count = 0)))
            server.enqueue(json(200, collectionJson()))
            server.enqueue(json(200, collectionJson(name = "Renamed")))
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(
                json(
                    200,
                    """{"items":[{"kind":"movie","item":{"id":"m1","title":"Film"}}],"total":1,"offset":0,"limit":20}"""
                )
            )
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(
                json(
                    200,
                    """{"libraries":[{"id":"lib-1","name":"Movies","type":"movie","item_count":5}]}"""
                )
            )
            server.enqueue(json(200, """{"items":[],"total":0,"offset":0,"limit":24}"""))
            server.enqueue(json(200, """{"items":[],"total":0,"offset":20,"limit":20}"""))
            server.start()
            val gateway = gatewayFor(server)

            val favorites = gateway.favorites(offset = 0, limit = 20)
            gateway.addFavorite("item/1")
            assertEquals(1L, gateway.favoritesRevision)
            gateway.removeFavorite("item/1")
            assertEquals(2L, gateway.favoritesRevision)
            gateway.browseFavorites(
                BrowseRequest(
                    scope = BrowseScope(kind = "favorites"),
                    filter = buildJsonObject { put("kind", "group") },
                    sorts = listOf("added_desc"),
                    offset = 0,
                    limit = 1
                )
            )
            val itemCollections = gateway.collections(containsItemId = "item-1")
            val showCollections = gateway.collections(containsShowId = "show-1")
            val created = gateway.createCollection("New")
            val fetched = gateway.collection("collection/1")
            val updated = gateway.updateCollection("collection/1", "Renamed")
            gateway.deleteCollection("collection/1")
            val items = gateway.collectionItems("collection/1", offset = 0, limit = 20)
            gateway.addCollectionItem(
                "collection/1",
                AddCollectionItemRequest(mediaItemId = "item-1")
            )
            gateway.addCollectionItem(
                "collection/1",
                AddCollectionItemRequest(showId = "show-1")
            )
            gateway.removeCollectionItem("collection/1", "item/1")
            val libraries = gateway.libraries()
            val filteredBrowse = gateway.browse(
                BrowseRequest(
                    scope = BrowseScope(kind = "library", id = "lib-1"),
                    sorts = listOf("rating_desc", "year_asc"),
                    cursor = "cursor-1",
                    limit = 24,
                    filter = buildJsonObject { put("kind", "group") }
                )
            )
            val offsetBrowse = gateway.browse(
                BrowseRequest(
                    scope = BrowseScope(kind = "person", id = "person-1"),
                    sorts = listOf("title_asc"),
                    offset = 20,
                    limit = 20
                )
            )
            assertEquals(0, filteredBrowse.total)
            assertEquals(20L, offsetBrowse.offset)

            assertEquals("i1", favorites.items.single().id)
            assertEquals(1, itemCollections.size)
            assertEquals(true, itemCollections.single().containsTarget)
            assertEquals(1, showCollections.size)
            assertEquals("New", created.name)
            assertEquals("Weekend", fetched.name)
            assertEquals("Renamed", updated.name)
            assertEquals(1, items.total)
            assertEquals(listOf("lib-1"), libraries.map { it.id })

            val favoritesRequest = server.takeRequest()
            assertEquals("GET", favoritesRequest.method)
            assertTrue(favoritesRequest.target.contains("/api/v1/favorites"))
            assertTrue(favoritesRequest.target.contains("offset=0"))
            assertTrue(favoritesRequest.target.contains("limit=20"))
            assertTrue(favoritesRequest.headers["Authorization"].orEmpty().startsWith("Bearer "))

            val addRequest = server.takeRequest()
            assertEquals("PUT", addRequest.method)
            assertEquals("/api/v1/favorites/item%2F1", addRequest.target)

            val removeRequest = server.takeRequest()
            assertEquals("DELETE", removeRequest.method)
            assertEquals("/api/v1/favorites/item%2F1", removeRequest.target)

            val browseRequest = server.takeRequest()
            assertEquals("POST", browseRequest.method)
            assertEquals("/api/v1/browse/favorites", browseRequest.target)
            val browseBody = body(browseRequest)
            assertTrue(browseBody.contains("\"favorites\""))
            assertTrue(browseBody.contains("\"added_desc\""))
            assertTrue(browseBody.contains("\"filter\""))

            val itemProbe = server.takeRequest()
            assertTrue(itemProbe.target.contains("/api/v1/collections"))
            assertTrue(itemProbe.target.contains("contains_item_id=item-1"))
            val showProbe = server.takeRequest()
            assertTrue(showProbe.target.contains("contains_show_id=show-1"))

            val createRequest = server.takeRequest()
            assertEquals("POST", createRequest.method)
            assertEquals("/api/v1/collections", createRequest.target)
            assertTrue(body(createRequest).contains("\"name\":\"New\""))

            val collectionRequest = server.takeRequest()
            assertEquals("GET", collectionRequest.method)
            assertEquals("/api/v1/collections/collection%2F1", collectionRequest.target)

            val updateRequest = server.takeRequest()
            assertEquals("PUT", updateRequest.method)
            assertEquals("/api/v1/collections/collection%2F1", updateRequest.target)
            assertTrue(body(updateRequest).contains("\"name\":\"Renamed\""))

            val deleteRequest = server.takeRequest()
            assertEquals("DELETE", deleteRequest.method)
            assertEquals("/api/v1/collections/collection%2F1", deleteRequest.target)

            val itemsRequest = server.takeRequest()
            assertEquals("GET", itemsRequest.method)
            assertTrue(itemsRequest.target.contains("/api/v1/collections/collection%2F1/items"))
            assertTrue(itemsRequest.target.contains("offset=0"))
            assertTrue(itemsRequest.target.contains("limit=20"))

            val addItemRequest = server.takeRequest()
            assertEquals("POST", addItemRequest.method)
            assertEquals("/api/v1/collections/collection%2F1/items", addItemRequest.target)
            val addItemBody = body(addItemRequest)
            assertTrue(addItemBody.contains("\"media_item_id\":\"item-1\""))
            assertFalse(addItemBody.contains("show_id"))

            val addShowRequest = server.takeRequest()
            val addShowBody = body(addShowRequest)
            assertTrue(addShowBody.contains("\"show_id\":\"show-1\""))
            assertFalse(addShowBody.contains("media_item_id"))

            val removeItemRequest = server.takeRequest()
            assertEquals("DELETE", removeItemRequest.method)
            assertEquals(
                "/api/v1/collections/collection%2F1/items/item%2F1",
                removeItemRequest.target
            )

            val librariesRequest = server.takeRequest()
            assertEquals("GET", librariesRequest.method)
            assertEquals("/api/v1/home", librariesRequest.target)

            val libraryBrowseRequest = server.takeRequest()
            assertEquals("POST", libraryBrowseRequest.method)
            assertEquals("/api/v1/browse", libraryBrowseRequest.target)
            val libraryBrowseBody = body(libraryBrowseRequest)
            assertTrue(libraryBrowseBody.contains("\"kind\":\"library\""))
            assertTrue(libraryBrowseBody.contains("\"id\":\"lib-1\""))
            assertTrue(libraryBrowseBody.contains("\"sorts\":[\"rating_desc\",\"year_asc\"]"))
            assertTrue(libraryBrowseBody.contains("\"cursor\":\"cursor-1\""))
            assertTrue(libraryBrowseBody.contains("\"limit\":24"))
            assertTrue(libraryBrowseBody.contains("\"filter\""))
            assertFalse(libraryBrowseBody.contains("\"offset\""))

            val offsetBrowseRequest = server.takeRequest()
            assertEquals("POST", offsetBrowseRequest.method)
            assertEquals("/api/v1/browse", offsetBrowseRequest.target)
            val offsetBrowseBody = body(offsetBrowseRequest)
            assertTrue(offsetBrowseBody.contains("\"kind\":\"person\""))
            assertTrue(offsetBrowseBody.contains("\"id\":\"person-1\""))
            assertTrue(offsetBrowseBody.contains("\"sorts\":[\"title_asc\"]"))
            assertTrue(offsetBrowseBody.contains("\"offset\":20"))
            assertTrue(offsetBrowseBody.contains("\"limit\":20"))
            assertFalse(offsetBrowseBody.contains("\"cursor\""))
            assertFalse(offsetBrowseBody.contains("\"filter\""))
        }
    }

    @Test
    fun `browse and browseFavorites route 401 and fence account switches after the call`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(
                    json(401, """{"code":"unauthorized","message":"authentication required"}""")
                )
                server.enqueue(
                    json(401, """{"code":"unauthorized","message":"authentication required"}""")
                )
                server.enqueue(json(200, """{"items":[],"total":0,"offset":0,"limit":20}"""))
                server.enqueue(json(200, """{"items":[],"total":0,"offset":0,"limit":20}"""))
                server.start()
                val session = FakeSessionGateway()
                val client = MarinerApiClient(
                    baseUrl = server.url("/").toString().trimEnd('/'),
                    credentials = AuthCredentialsProvider {
                        AuthCredentials("session-token", "device-token")
                    }
                )
                session.client = client
                val gateway = SessionDiscoveryBreadthGateway(session)
                val browse = BrowseRequest(BrowseScope(kind = "library", id = "lib-1"))
                val browseFavorites = BrowseRequest(BrowseScope(kind = "favorites"))
                assertUnauthorized { gateway.browse(browse) }
                assertUnauthorized { gateway.browseFavorites(browseFavorites) }

                val switchingClient = MarinerApiClient(
                    baseUrl = server.url("/").toString().trimEnd('/'),
                    credentials = AuthCredentialsProvider {
                        AuthCredentials("session-token", "device-token")
                    },
                    okHttpClient = OkHttpClient.Builder()
                        .addInterceptor { chain ->
                            session.sessionState.value = testSession(
                                userId = "user-2",
                                username = "other"
                            )
                            chain.proceed(chain.request())
                        }
                        .build()
                )
                session.client = switchingClient
                assertUnauthorized { gateway.browse(browse) }
                session.sessionState.value = testSession()
                assertUnauthorized { gateway.browseFavorites(browseFavorites) }
            }
        }

    @Test
    fun `wraps smart playlist genre and people endpoints plus typed errors`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                json(
                    200,
                    """[{"id":"p1","name":"Dramas","rules":null,"sorts":null,"created_at":1,"updated_at":2}]"""
                )
            )
            server.enqueue(
                json(
                    201,
                    """{"id":"p2","name":"New","rules":null,"sorts":"title_asc","created_at":1,"updated_at":2}"""
                )
            )
            server.enqueue(
                json(
                    200,
                    """{"id":"p1","name":"Dramas","rules":null,"sorts":"rating_desc,unknown_asc","created_at":1,"updated_at":2}"""
                )
            )
            server.enqueue(
                json(
                    200,
                    """{"id":"p1","name":"Renamed","rules":null,"sorts":null,"created_at":1,"updated_at":3}"""
                )
            )
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(json(200, """{"items":[],"total":0,"offset":0,"limit":20}"""))
            server.enqueue(
                json(
                    200,
                    """[{"id":"g1","key":"drama","name":"Drama","item_count":4,"created_at":1,"updated_at":2}]"""
                )
            )
            server.enqueue(
                json(
                    200,
                    """{"id":"g1","key":"drama","name":"Drama","item_count":4,"created_at":1,"updated_at":2}"""
                )
            )
            server.enqueue(json(200, """{"items":[],"total":0,"offset":0,"limit":20}"""))
            server.enqueue(
                json(
                    200,
                    """{"people":[{"id":"person-1","name":"Jane Doe","credit_count":4,"created_at":1,"updated_at":2}],"total":1,"offset":0,"limit":20}"""
                )
            )
            server.enqueue(
                json(
                    200,
                    """{"id":"person-1","name":"Jane Doe","credit_count":4,"created_at":1,"updated_at":2}"""
                )
            )
            server.enqueue(json(200, """{"items":[],"total":0,"offset":0,"limit":20}"""))
            server.enqueue(json(422, """{"code":"unprocessable","message":"invalid rules"}"""))
            server.start()
            val gateway = gatewayFor(server)

            val playlists = gateway.smartPlaylists()
            val created = gateway.createSmartPlaylist(
                SmartPlaylistRequest(
                    name = "New",
                    rules = buildJsonObject { put("kind", "clause") },
                    sorts = listOf("title_asc")
                )
            )
            val fetched = gateway.smartPlaylist("p1")
            val updated = gateway.updateSmartPlaylist(
                "p1",
                SmartPlaylistRequest(name = "Renamed", rules = null, sorts = listOf("rating_desc"))
            )
            gateway.deleteSmartPlaylist("p1")
            val playlistItems = gateway.smartPlaylistItems("p1", offset = 0, limit = 20)
            val genres = gateway.genres()
            val genre = gateway.genre("g1")
            val genreItems = gateway.genreItems("g1", offset = 0, limit = 20)
            val people = gateway.people(
                offset = 0,
                limit = 20,
                sort = "name",
                direction = "asc",
                role = "actor"
            )
            val person = gateway.person("person-1")
            val credits = gateway.personCredits("person-1", offset = 0, limit = 20)

            assertEquals(listOf("p1"), playlists.map { it.id })
            assertEquals("New", created.name)
            assertEquals("rating_desc,unknown_asc", fetched.sorts)
            assertEquals("Renamed", updated.name)
            assertEquals(0, playlistItems.total)
            assertEquals("drama", genres.single().key)
            assertEquals("g1", genre.id)
            assertEquals(0, genreItems.total)
            assertEquals("person-1", people.people.single().id)
            assertEquals("Jane Doe", person.name)
            assertEquals(0, credits.total)

            val listRequest = server.takeRequest()
            assertEquals("GET", listRequest.method)
            assertEquals("/api/v1/smart-playlists", listRequest.target)
            val createRequest = server.takeRequest()
            assertEquals("POST", createRequest.method)
            val createBody = body(createRequest)
            assertTrue(createBody.contains("\"name\":\"New\""))
            assertTrue(createBody.contains("\"sorts\":[\"title_asc\"]"))
            assertTrue(createBody.contains("\"rules\""))
            assertEquals("/api/v1/smart-playlists/p1", server.takeRequest().target)
            val updateRequest = server.takeRequest()
            assertEquals("PUT", updateRequest.method)
            assertTrue(body(updateRequest).contains("\"name\":\"Renamed\""))
            assertEquals("DELETE", server.takeRequest().method)
            val itemsRequest = server.takeRequest()
            assertTrue(itemsRequest.target.contains("/api/v1/smart-playlists/p1/items"))
            assertEquals("/api/v1/genres", server.takeRequest().target)
            assertEquals("/api/v1/genres/g1", server.takeRequest().target)
            assertTrue(server.takeRequest().target.contains("/api/v1/genres/g1/items"))
            val peopleRequest = server.takeRequest()
            assertTrue(peopleRequest.target.contains("sort=name"))
            assertTrue(peopleRequest.target.contains("direction=asc"))
            assertTrue(peopleRequest.target.contains("role=actor"))
            assertEquals("/api/v1/people/person-1", server.takeRequest().target)
            assertTrue(server.takeRequest().target.contains("/api/v1/people/person-1/credits"))

            try {
                gateway.smartPlaylist("bad")
                fail("Expected typed server error")
            } catch (error: MarinerError.Server) {
                assertEquals(422, error.statusCode)
                assertEquals("unprocessable", error.code)
            }
        }
    }

    @Test
    fun `routes 401 as typed unauthorized and fences account switches after the call`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                json(401, """{"code":"unauthorized","message":"authentication required"}""")
            )
            server.enqueue(json(200, """{"items":[],"total":0,"offset":0,"limit":20}"""))
            server.start()
            val session = FakeSessionGateway()
            val client = MarinerApiClient(
                baseUrl = server.url("/").toString().trimEnd('/'),
                credentials = AuthCredentialsProvider {
                    AuthCredentials("session-token", "device-token")
                }
            )
            session.client = client
            val gateway = SessionDiscoveryBreadthGateway(session)
            assertUnauthorized { gateway.favorites() }

            val switchingClient = MarinerApiClient(
                baseUrl = server.url("/").toString().trimEnd('/'),
                credentials = AuthCredentialsProvider {
                    AuthCredentials("session-token", "device-token")
                },
                okHttpClient = OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        session.sessionState.value = testSession(
                            userId = "user-2",
                            username = "other"
                        )
                        chain.proceed(chain.request())
                    }
                    .build()
            )
            session.client = switchingClient
            assertUnauthorized { gateway.favorites() }
        }
    }

    @Test
    fun `collections rejects both membership probes before sending a request`() = runTest {
        MockWebServer().use { server ->
            server.start()
            val gateway = gatewayFor(server)
            val error = runCatching {
                gateway.collections(containsItemId = "item-1", containsShowId = "show-1")
            }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
            assertTrue(error?.message.orEmpty().contains("not both"))
            assertEquals(0, server.requestCount)
        }
    }

    private fun gatewayFor(server: MockWebServer): SessionDiscoveryBreadthGateway {
        val client = MarinerApiClient(
            baseUrl = server.url("/").toString().trimEnd('/'),
            credentials = AuthCredentialsProvider {
                AuthCredentials("session-token", "device-token")
            }
        )
        val session = FakeSessionGateway().apply { this.client = client }
        return SessionDiscoveryBreadthGateway(session)
    }

    private fun json(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun collectionJson(
        id: String = "c1",
        name: String = "Weekend",
        count: Long = 2,
        contains: Boolean? = null
    ): String {
        val containsField = contains?.let { ",\"contains_target\":$it" }.orEmpty()
        return """{"id":"$id","name":"$name","item_count":$count$containsField,""" +
            """"created_at":1,"updated_at":2}"""
    }

    private fun body(request: RecordedRequest): String = checkNotNull(request.body).utf8()

    private suspend fun assertUnauthorized(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected MarinerError.Unauthorized")
        } catch (error: MarinerError.Unauthorized) {
            assertEquals(MarinerError.Unauthorized::class.java, error::class.java)
        }
    }
}
