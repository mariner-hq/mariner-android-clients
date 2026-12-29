package blue.mariner.mariner.core.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryBreadthPlaylistsGenresPeopleApiClientTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `smart playlist list decodes raw rules and comma separated sorts`() = apiTest {
        server.enqueue(
            jsonResponse(200, "[${fixture("SmartPlaylistResponse")}]")
        )

        val playlists = client.smartPlaylists()

        val request = server.expectRequest("GET", "/api/v1/smart-playlists")
        assertEquals("Bearer session-token", request.headers["Authorization"])
        val playlist = playlists.single()
        assertEquals("playlist-1", playlist.id)
        assertEquals("Recently Added", playlist.name)
        assertEquals("added_desc,title_asc", playlist.sorts)
        val rules = playlist.rules?.jsonObject
        assertEquals("group", rules?.getValue("kind")?.jsonPrimitive?.content)
        assertEquals("and", rules?.getValue("conjunction")?.jsonPrimitive?.content)
        assertEquals(2, rules?.getValue("children")?.jsonArray?.size)
        assertEquals(1_704_067_200L, playlist.createdAt)
        assertEquals(1_704_067_300L, playlist.updatedAt)
    }

    @Test
    fun `smart playlist create sends 201 body and requires a parseable body`() = apiTest {
        server.enqueue(jsonResponse(201, fixture("SmartPlaylistResponse")))
        server.enqueue(jsonResponse(201, fixture("SmartPlaylistResponse")))
        server.enqueue(
            MockResponse.Builder()
                .code(201)
                .addHeader("Content-Type", "application/json")
                .build()
        )
        val filterJson = """{"kind":"clause","field":"rating","operator":"gte",""" +
            """"value":{"type":"float","value":7.5}}"""
        val filter = json.parseToJsonElement(filterJson)

        val created = client.createSmartPlaylist(
            SmartPlaylistRequest(
                name = "Recently Added",
                rules = filter,
                sorts = listOf("added_desc", "title_asc")
            )
        )
        val defaulted = client.createSmartPlaylist(SmartPlaylistRequest(name = "Everything"))
        val emptyError = runCatching {
            client.createSmartPlaylist(SmartPlaylistRequest(name = "Empty"))
        }.exceptionOrNull()

        val first = server.expectRequest("POST", "/api/v1/smart-playlists")
        val firstBody = first.jsonBody()
        assertEquals(setOf("name", "rules", "sorts"), firstBody.keys)
        assertEquals("Recently Added", firstBody.getValue("name").jsonPrimitive.content)
        assertEquals(filter, firstBody.getValue("rules"))
        assertEquals(
            listOf("added_desc", "title_asc"),
            firstBody.getValue("sorts").jsonArray.map { it.jsonPrimitive.content }
        )
        assertEquals("playlist-1", created.id)
        assertEquals("added_desc,title_asc", created.sorts)

        val second = server.takeRequest()
        val secondBody = second.jsonBody()
        assertEquals(setOf("name"), secondBody.keys)
        assertEquals("playlist-1", defaulted.id)
        assertTrue(emptyError is MarinerError.Decoding)
    }

    @Test
    fun `smart playlist detail update delete and items escape ids`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("SmartPlaylistResponse")))
        server.enqueue(jsonResponse(200, fixture("SmartPlaylistResponse")))
        server.enqueue(MockResponse.Builder().code(204).build())
        server.enqueue(jsonResponse(200, fixture("PaginatedLibraryEntries")))
        server.enqueue(jsonResponse(200, fixture("PaginatedLibraryEntries")))

        val detail = client.smartPlaylist("playlist/1?raw")
        val updated = client.updateSmartPlaylist(
            "playlist/2",
            SmartPlaylistRequest(name = "Renamed", sorts = listOf("title_asc"))
        )
        client.deleteSmartPlaylist("playlist/3")
        val page = client.smartPlaylistItems("playlist/1", offset = 5L, limit = 10L)
        val defaultPage = client.smartPlaylistItems("playlist/1")

        server.expectRequest("GET", "/api/v1/smart-playlists/playlist%2F1%3Fraw")
        assertEquals("playlist-1", detail.id)

        val putRequest = server.expectRequest("PUT", "/api/v1/smart-playlists/playlist%2F2")
        val putBody = putRequest.jsonBody()
        assertEquals("Renamed", putBody.getValue("name").jsonPrimitive.content)
        assertEquals(
            listOf("title_asc"),
            putBody.getValue("sorts").jsonArray.map { it.jsonPrimitive.content }
        )
        assertEquals("playlist-1", updated.id)

        val deleteRequest = server.expectRequest("DELETE", "/api/v1/smart-playlists/playlist%2F3")
        assertEquals(0, deleteRequest.body?.size ?: 0)

        assertEquals(
            "/api/v1/smart-playlists/playlist%2F1/items?offset=5&limit=10",
            server.takeRequest().target
        )
        assertEquals(
            "/api/v1/smart-playlists/playlist%2F1/items",
            server.takeRequest().target
        )
        assertEquals(1, page.items.size)
        assertEquals("Sample Movie", page.items.single().item?.title)
        assertEquals(1, defaultPage.items.size)
    }

    @Test
    fun `genres list detail and items decode counts and artwork`() = apiTest {
        server.enqueue(jsonResponse(200, "[${fixture("GenreResponse")}]"))
        server.enqueue(jsonResponse(200, fixture("GenreResponse")))
        server.enqueue(jsonResponse(200, fixture("PaginatedLibraryEntries")))
        server.enqueue(jsonResponse(200, fixture("PaginatedLibraryEntries")))

        val genres = client.genres()
        val genre = client.genre("genre/1?raw")
        val page = client.genreItems("genre/1", offset = 5L, limit = 10L)
        val defaultPage = client.genreItems("genre/1")

        server.expectRequest("GET", "/api/v1/genres")
        val single = genres.single()
        assertEquals("genre-1", single.id)
        assertEquals("science_fiction", single.key)
        assertEquals("Science Fiction", single.name)
        assertEquals(12L, single.itemCount)
        assertEquals("/api/v1/items/item-1/images/poster", single.imageUrl)
        assertEquals(1_704_067_200L, single.createdAt)
        assertEquals(1_704_067_200L, single.updatedAt)

        assertEquals("/api/v1/genres/genre%2F1%3Fraw", server.takeRequest().target)
        assertEquals("genre-1", genre.id)
        assertEquals(
            "/api/v1/genres/genre%2F1/items?offset=5&limit=10",
            server.takeRequest().target
        )
        assertEquals("/api/v1/genres/genre%2F1/items", server.takeRequest().target)
        assertEquals(1, page.items.size)
        assertEquals("movie", page.items.single().kind)
        assertEquals(1, defaultPage.items.size)
    }

    @Test
    fun `people list sends sort direction role and decodes pagination`() = apiTest {
        repeat(2) { server.enqueue(jsonResponse(200, fixture("PaginatedPeopleResponse"))) }

        val page = client.people(
            offset = 1L,
            limit = 10L,
            sort = "name",
            direction = "asc",
            role = "actor,director"
        )
        val defaultPage = client.people()

        val filtered = server.takeRequest()
        assertEquals("GET", filtered.method)
        assertEquals("/api/v1/people", filtered.url.encodedPath)
        assertEquals("1", filtered.url.queryParameter("offset"))
        assertEquals("10", filtered.url.queryParameter("limit"))
        assertEquals("name", filtered.url.queryParameter("sort"))
        assertEquals("asc", filtered.url.queryParameter("direction"))
        assertEquals("actor,director", filtered.url.queryParameter("role"))
        assertEquals(1, page.people.size)
        val person = page.people.single()
        assertEquals("person-1", person.id)
        assertEquals("Jordan Actor", person.name)
        assertEquals("tmdb-1", person.providerId)
        assertEquals("/api/v1/people/person-1/images/headshot", person.headshotUrl)
        assertEquals(12L, person.creditCount)
        assertEquals(1_704_067_200L, person.createdAt)
        assertEquals(1, page.total)
        assertEquals(20L, page.limit)

        val plain = server.takeRequest()
        assertEquals("/api/v1/people", plain.target)
        assertEquals(1, defaultPage.people.size)
    }

    @Test
    fun `person and person credits escape ids and decode responses`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("PersonResponse")))
        server.enqueue(jsonResponse(200, fixture("PaginatedLibraryEntries")))
        server.enqueue(jsonResponse(200, fixture("PaginatedLibraryEntries")))

        val person = client.person("person/1?raw")
        val page = client.personCredits("person/1", offset = 5L, limit = 10L)
        val defaultPage = client.personCredits("person/1")

        server.expectRequest("GET", "/api/v1/people/person%2F1%3Fraw")
        assertEquals("person-1", person.id)
        assertEquals("Jordan Actor", person.name)
        assertEquals("tmdb-1", person.providerId)
        assertEquals(12L, person.creditCount)
        assertEquals(1_704_067_200L, person.createdAt)
        assertEquals(1_704_067_200L, person.updatedAt)

        assertEquals(
            "/api/v1/people/person%2F1/credits?offset=5&limit=10",
            server.takeRequest().target
        )
        assertEquals("/api/v1/people/person%2F1/credits", server.takeRequest().target)
        assertEquals(1, page.items.size)
        assertEquals("Sample Movie", page.items.single().item?.title)
        assertEquals(1, defaultPage.items.size)
    }

    @Test
    fun `discovery breadth endpoints map 401 to Unauthorized for session context`() = apiTest {
        repeat(24) {
            server.enqueue(unauthorizedResponse())
        }
        val collection = CollectionRequest(name = "Name")
        val playlist = SmartPlaylistRequest(name = "Name")

        val calls: List<suspend () -> Unit> = listOf(
            { client.favorites() },
            { client.addFavorite("item-1") },
            { client.removeFavorite("item-1") },
            { client.browseFavorites(BrowseRequest(scope = BrowseScope(kind = "favorites"))) },
            { client.collections() },
            { client.createCollection(collection) },
            { client.collection("collection-1") },
            { client.updateCollection("collection-1", collection) },
            { client.deleteCollection("collection-1") },
            { client.collectionItems("collection-1") },
            {
                client.addCollectionItem(
                    "collection-1",
                    AddCollectionItemRequest(mediaItemId = "item-1")
                )
            },
            { client.removeCollectionItem("collection-1", "item-1") },
            { client.smartPlaylists() },
            { client.createSmartPlaylist(playlist) },
            { client.smartPlaylist("playlist-1") },
            { client.updateSmartPlaylist("playlist-1", playlist) },
            { client.deleteSmartPlaylist("playlist-1") },
            { client.smartPlaylistItems("playlist-1") },
            { client.genres() },
            { client.genre("genre-1") },
            { client.genreItems("genre-1") },
            { client.people() },
            { client.person("person-1") },
            { client.personCredits("person-1") }
        )
        calls.forEach { call ->
            assertEquals(
                MarinerError.Unauthorized(),
                runCatching { call() }.exceptionOrNull()
            )
        }
    }

    @Test
    fun `smart playlist genre and person errors preserve status message and code`() = apiTest {
        server.enqueue(
            jsonResponse(404, """{"code":"not_found","message":"playlist missing"}""")
        )
        server.enqueue(
            jsonResponse(
                422,
                """{"code":"unprocessable_entity","message":"invalid sort token: nope"}"""
            )
        )
        server.enqueue(jsonResponse(404, """{"code":"not_found","message":"genre missing"}"""))
        server.enqueue(
            jsonResponse(422, """{"code":"unprocessable_entity","message":"bad sort"}""")
        )
        server.enqueue(jsonResponse(404, """{"code":"not_found","message":"person missing"}"""))
        server.enqueue(jsonResponse(409, """{"code":"conflict","message":"duplicate"}"""))

        assertEquals(
            MarinerError.Server(404, "playlist missing", "not_found"),
            runCatching { client.smartPlaylist("missing") }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(422, "invalid sort token: nope", "unprocessable_entity"),
            runCatching {
                client.createSmartPlaylist(
                    SmartPlaylistRequest(name = "Bad", sorts = listOf("nope"))
                )
            }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(404, "genre missing", "not_found"),
            runCatching { client.genre("missing") }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(422, "bad sort", "unprocessable_entity"),
            runCatching { client.people(sort = "nope") }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(404, "person missing", "not_found"),
            runCatching { client.person("missing") }.exceptionOrNull()
        )
        assertEquals(
            MarinerError.Server(409, "duplicate", "conflict"),
            runCatching { client.personCredits("person-1") }.exceptionOrNull()
        )
    }

    @Test
    fun `smart playlist genre and person calls reject unsafe ids before sending`() = apiTest {
        val playlist = SmartPlaylistRequest(name = "Name")

        listOf("", "..", "../secret", "a\\b", "a%2Fb").forEach { unsafe ->
            assertRejected { client.smartPlaylist(unsafe) }
            assertRejected { client.updateSmartPlaylist(unsafe, playlist) }
            assertRejected { client.deleteSmartPlaylist(unsafe) }
            assertRejected { client.smartPlaylistItems(unsafe) }
            assertRejected { client.genre(unsafe) }
            assertRejected { client.genreItems(unsafe) }
            assertRejected { client.person(unsafe) }
            assertRejected { client.personCredits(unsafe) }
        }
        assertEquals(0, server.requestCount)
    }
}
