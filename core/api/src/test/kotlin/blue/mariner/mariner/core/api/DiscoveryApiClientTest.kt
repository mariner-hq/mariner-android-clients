package blue.mariner.mariner.core.api

import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryApiClientTest {
    @Test
    fun `browse posts the request shape and decodes a paginated page`() =
        apiTest(::defaultLocaleClient) {
            server.enqueue(jsonResponse(200, fixture("PaginatedLibraryEntries")))

            val page = client.browse(
                BrowseRequest(
                    scope = BrowseScope(kind = "library", id = "library-1"),
                    sorts = listOf("title_asc"),
                    cursor = "opaque-cursor",
                    offset = 10L,
                    limit = 20L
                )
            )

            val request = server.expectRequest("POST", "/api/v1/browse")
            request.assertAuthenticated()
            assertEquals(
                "application/json",
                request.headers["Content-Type"]?.substringBefore(';')
            )
            val body = request.jsonBody()
            val scope = body.getValue("scope").jsonObject
            assertEquals("library", scope.getValue("kind").jsonPrimitive.content)
            assertEquals("library-1", scope.getValue("id").jsonPrimitive.content)
            assertEquals(
                listOf("title_asc"),
                body.getValue("sorts").jsonArray.map { it.jsonPrimitive.content }
            )
            assertEquals("opaque-cursor", body.getValue("cursor").jsonPrimitive.content)
            assertEquals(10L, body.getValue("offset").jsonPrimitive.content.toLong())
            assertEquals(20L, body.getValue("limit").jsonPrimitive.content.toLong())
            assertEquals(1, page.items.size)
            assertEquals("movie", page.items.single().kind)
            assertEquals("Sample Movie", page.items.single().item?.title)
            assertEquals(1L, page.total)
            assertEquals(0L, page.offset)
            assertEquals(20L, page.limit)
            assertEquals("next-cursor", page.nextCursor)
        }

    @Test
    fun `browse omits unset optional request fields`() = apiTest(::defaultLocaleClient) {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "application/json")
                .body("""{"items":[],"total":0,"offset":0,"limit":20}""")
                .build()
        )

        val page = client.browse(BrowseRequest(scope = BrowseScope(kind = "all")))

        val request = server.takeRequest()
        val body = request.jsonBody()
        assertEquals(setOf("scope"), body.keys)
        val scope = body.getValue("scope").jsonObject
        assertEquals(setOf("kind"), scope.keys)
        assertEquals("all", scope.getValue("kind").jsonPrimitive.content)
        assertTrue(page.items.isEmpty())
        assertNull(page.nextCursor)
    }

    @Test
    fun `item sends an escaped path and decodes detail metadata`() =
        apiTest(::defaultLocaleClient) {
            server.enqueue(jsonResponse(200, fixture("ItemDetail")))

            val detail = client.item("item-1")

            val request = server.expectRequest("GET", "/api/v1/items/item-1")
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("item-1", detail.id)
            assertEquals("library-1", detail.libraryId)
            assertEquals("Sample Movie", detail.title)
            assertEquals(2024L, detail.year)
            assertEquals(120L, detail.runtime)
            assertTrue(detail.artChainResolved)
            assertEquals(1, detail.genres.size)
            assertEquals("science_fiction", detail.genres.single().key)
            assertEquals("Jordan Actor", detail.cast.single().name)
            assertEquals("Director", detail.crew.single().job)
            assertEquals("Mariner Pictures", detail.companies.single().name)
            assertEquals("Official Trailer", detail.trailers.single().name)
            assertTrue(detail.favorited)
            assertTrue(detail.hasOverrides)

            server.enqueue(jsonResponse(200, fixture("ItemDetail")))
            client.item("a/b?c")

            assertEquals("/api/v1/items/a%2Fb%3Fc", server.takeRequest().target)
        }

    @Test
    fun `parameterized reads reject traversal ids before sending a request`() =
        apiTest(::defaultLocaleClient) {
            listOf("..", "../secret", "a\\b", "").forEach { unsafe ->
                assertRejected { client.item(unsafe) }
                assertRejected { client.show(unsafe) }
                assertRejected { client.season(unsafe) }
                assertRejected { client.seasonItems(unsafe) }
            }
            assertEquals(0, server.requestCount)
        }

    @Test
    fun `show season and season items decode their detail responses`() =
        apiTest(::defaultLocaleClient) {
            server.enqueue(jsonResponse(200, fixture("ShowDetail")))
            server.enqueue(jsonResponse(200, fixture("SeasonDetail")))
            server.enqueue(jsonResponse(200, fixture("PaginatedMediaItems")))
            server.enqueue(jsonResponse(200, fixture("PaginatedMediaItems")))

            val show = client.show("show/1")
            val season = client.season("season-1")
            val page = client.seasonItems("season-1", offset = 5, limit = 10)
            val defaultPage = client.seasonItems("season-1")

            assertEquals("/api/v1/shows/show%2F1", server.takeRequest().target)
            assertEquals("/api/v1/seasons/season-1", server.takeRequest().target)
            assertEquals(
                "/api/v1/seasons/season-1/items?offset=5&limit=10",
                server.takeRequest().target
            )
            assertEquals("/api/v1/seasons/season-1/items", server.takeRequest().target)
            assertEquals("Sample Show", show.show.title)
            assertEquals(1, show.seasons.size)
            assertEquals(1L, show.seasons.single().seasonNumber)
            assertEquals("Mariner Network", show.show.originalNetwork)
            assertEquals(1, show.cast.size)
            assertEquals(1, show.crew.size)
            assertEquals(1, show.companies.size)
            assertEquals(1, show.genres.size)
            assertEquals(1, show.trailers.size)
            assertEquals("season-1", season.season.id)
            assertEquals("show-1", season.show.id)
            assertEquals("Sample Show", season.show.title)
            assertEquals(1, season.cast.size)
            assertEquals(1, season.crew.size)
            assertEquals(1, season.trailers.size)
            assertEquals(1, season.genres.size)
            assertEquals(1, page.items.size)
            assertEquals("Sample Movie", page.items.single().title)
            assertEquals(1L, page.total)
            assertEquals("next-cursor", page.nextCursor)
            assertEquals("next-cursor", defaultPage.nextCursor)
        }

    @Test
    fun `search sends query parameters and decodes items people and suggestion`() =
        apiTest(::defaultLocaleClient) {
            server.enqueue(jsonResponse(200, fixture("SearchResponse")))
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"additive":"ignored"}""")
                    .build()
            )

            val result = client.search(
                query = "sample show",
                type = "tv",
                offset = 10,
                limit = 5
            )
            val empty = client.search(query = "missing")

            assertEquals(
                "/api/v1/search?q=sample%20show&type=tv&offset=10&limit=5",
                server.takeRequest().target
            )
            assertEquals("/api/v1/search?q=missing", server.takeRequest().target)
            assertEquals(1, result.items.size)
            assertEquals("Sample Movie", result.items.single().item?.title)
            assertEquals(1, result.people.size)
            assertEquals("Jordan Actor", result.people.single().name)
            assertEquals(12L, result.people.single().creditCount)
            assertEquals("Sample Movie", result.suggestion)
            assertEquals(1L, result.total)
            assertEquals(0L, result.offset)
            assertEquals(20L, result.limit)
            assertTrue(empty.items.isEmpty())
            assertTrue(empty.people.isEmpty())
            assertNull(empty.suggestion)
            assertEquals(0L, empty.total)
            assertEquals(0L, empty.offset)
            assertEquals(0L, empty.limit)
        }

    @Test
    fun `discovery session 401 responses map to Unauthorized`() = apiTest(::defaultLocaleClient) {
        repeat(6) {
            server.enqueue(unauthorizedResponse())
        }

        assertUnauthorized { client.browse(BrowseRequest(scope = BrowseScope(kind = "all"))) }
        assertUnauthorized { client.item("item-1") }
        assertUnauthorized { client.show("show-1") }
        assertUnauthorized { client.season("season-1") }
        assertUnauthorized { client.seasonItems("season-1") }
        assertUnauthorized { client.search("sample") }
    }

    @Test
    fun `discovery server errors preserve status code message and code`() =
        apiTest(::defaultLocaleClient) {
            server.enqueue(
                jsonResponse(
                    422,
                    """{"code":"unprocessable_entity","message":"invalid sort token: nope"}"""
                )
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(404)
                    .body("missing")
                    .build()
            )

            val browseError = runCatching {
                client.browse(
                    BrowseRequest(
                        scope = BrowseScope(kind = "all"),
                        sorts = listOf("nope")
                    )
                )
            }.exceptionOrNull()
            assertEquals(
                MarinerError.Server(422, "invalid sort token: nope", "unprocessable_entity"),
                browseError
            )
            val itemError = runCatching { client.item("missing") }.exceptionOrNull()
            assertEquals(MarinerError.Server(404, null, null), itemError)
        }

    @Test
    fun `discovery cancellation is preserved instead of mapping to a network error`() =
        apiTest(::defaultLocaleClient) {
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("{}")
                    .headersDelay(5, TimeUnit.SECONDS)
                    .build()
            )
            assertCancelledInFlight { client.search("sample") }
        }
}
