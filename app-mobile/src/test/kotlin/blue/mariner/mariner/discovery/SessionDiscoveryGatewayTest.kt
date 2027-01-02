package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.BrowseRequest
import blue.mariner.mariner.core.api.BrowseScope
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SessionDiscoveryGatewayTest {
    @Test
    fun `checking watched status uses GET without registering a playback launch`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .body(
                        """{"version":1,"viewer_id":"user-1","revision":0,"state":null,
                            "outcome":"current","transport_read_only":true}"""
                    )
                    .build()
            )
            server.start()
            val gateway = SessionDiscoveryGateway(
                FakeSessionGateway().apply {
                    client = MarinerApiClient(baseUrl = server.url("/").toString().trimEnd('/'))
                }
            )
            assertEquals(0L, gateway.watchedSnapshot("item-1")?.revision)
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/items/item-1/playback-sync", request.target)
        }
    }

    @Test
    fun `every discovery call throws typed unauthorized when there is no authenticated client`() =
        runTest {
            val gateway = SessionDiscoveryGateway(FakeSessionGateway(initialSession = null))

            assertUnauthorized {
                gateway.browse(
                    BrowseRequest(scope = BrowseScope(kind = "library", id = "lib-1"))
                )
            }
            assertUnauthorized { gateway.item("item-1") }
            assertUnauthorized { gateway.show("show-1") }
            assertUnauthorized { gateway.season("season-1") }
            assertUnauthorized { gateway.seasonItems("season-1") }
            assertUnauthorized { gateway.search("arrival") }
        }

    @Test
    fun `wraps the authenticated client for browse and search requests`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"items":[],"total":3,"offset":0,"limit":24}""")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"items":[],"people":[],"suggestion":"arrival","total":0}""")
                    .build()
            )
            server.start()
            val client = MarinerApiClient(
                baseUrl = server.url("/").toString().trimEnd('/'),
                credentials = AuthCredentialsProvider {
                    AuthCredentials("session-token", "device-token")
                }
            )
            val sessionGateway = FakeSessionGateway().apply { this.client = client }
            val gateway = SessionDiscoveryGateway(sessionGateway)

            val page = gateway.browse(
                BrowseRequest(
                    scope = BrowseScope(kind = "library", id = "lib-1"),
                    offset = 0,
                    limit = 24
                )
            )
            val search = gateway.search("arrival")

            assertEquals(3, page.total)
            assertEquals("arrival", search.suggestion)
            val browseRequest = server.takeRequest()
            assertEquals("POST", browseRequest.method)
            assertEquals("/api/v1/browse", browseRequest.target)
            assertTrue(checkNotNull(browseRequest.body).utf8().contains("\"library\""))
            val searchRequest = server.takeRequest()
            assertEquals("GET", searchRequest.method)
            assertTrue(searchRequest.target.orEmpty().startsWith("/api/v1/search"))
            assertTrue(searchRequest.target.orEmpty().contains("q=arrival"))
        }
    }

    private suspend fun assertUnauthorized(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected MarinerError.Unauthorized")
        } catch (error: MarinerError.Unauthorized) {
            assertEquals(MarinerError.Unauthorized::class.java, error::class.java)
        }
    }
}
