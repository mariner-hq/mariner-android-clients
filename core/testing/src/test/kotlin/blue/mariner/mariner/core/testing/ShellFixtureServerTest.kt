package blue.mariner.mariner.core.testing

import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.BufferedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellFixtureServerTest {
    @Test
    fun `authenticated event stream stays open and fixture close ends it`() {
        val client = testClient()
        try {
            ShellFixtureServer().start().use { server ->
                client.newCall(eventRequest(server, authenticated = true))
                    .execute()
                    .use { response ->
                        assertEquals(200, response.code)
                        assertEquals("text/event-stream", response.header("Content-Type"))
                        val source = response.body.source()
                        assertEquals(": connected", source.readUtf8Line())
                        assertEquals("", source.readUtf8Line())
                        assertTrue(server.awaitEventStreamOpens(1, 2_000))
                        assertEquals(1, server.eventStreamOpenCount)

                        val request = server.requestsTo("/api/v1/events").single()
                        assertEquals("GET", request.method)
                        assertEquals(
                            "Bearer ${ShellWireFixtures.SESSION_TOKEN}",
                            request.header("Authorization")
                        )
                        assertEquals(
                            ShellWireFixtures.DEVICE_TOKEN,
                            request.header("X-Mariner-Device")
                        )
                        assertTrue(server.unexpectedRequests.isEmpty())
                        assertTrue(server.missingAuthRequests.isEmpty())

                        server.close()
                        assertTrue(
                            "Event stream body should end when the fixture closes",
                            source.hasEnded()
                        )
                    }
            }
        } finally {
            client.closeResources()
        }
    }

    @Test
    fun `multiple authenticated event streams stay open and close together`() {
        val client = testClient()
        try {
            ShellFixtureServer().start().use { server ->
                val responses = mutableListOf<Response>()
                try {
                    repeat(2) {
                        responses += client.newCall(eventRequest(server, authenticated = true))
                            .execute()
                    }
                    val sources = responses.map { response ->
                        assertEquals(200, response.code)
                        response.body.source().also { source ->
                            assertEquals(": connected", source.readUtf8Line())
                            assertEquals("", source.readUtf8Line())
                        }
                    }
                    assertTrue(server.awaitEventStreamOpens(2, 2_000))
                    assertEquals(2, server.eventStreamOpenCount)

                    server.close()
                    assertTrue(
                        "First event stream should end when the fixture closes",
                        sources[0].hasEnded()
                    )
                    assertTrue(
                        "Second event stream should end when the fixture closes",
                        sources[1].hasEnded()
                    )
                } finally {
                    responses.forEach { it.close() }
                }
            }
        } finally {
            client.closeResources()
        }
    }

    @Test
    fun `held home response stays pending until updated shelves are published`() {
        val client = testClient()
        val executor = Executors.newSingleThreadExecutor()
        try {
            ShellFixtureServer().start().use { server ->
                server.holdNextHomeResponse()
                val response = executor.submit<String> {
                    client.newCall(homeRequest(server)).execute().use { result ->
                        assertEquals(200, result.code)
                        result.body.string()
                    }
                }
                assertTrue(server.awaitHeldHomeRequest(2_000))
                assertTrue(server.requestsTo("/api/v1/home").isNotEmpty())

                server.publishHomeResponse(ShellWireFixtures.UPDATED_HOME_RESPONSE_JSON)
                val body = response.get(5, TimeUnit.SECONDS)
                assertTrue(body.contains("Updated Show"))
                assertTrue(body.contains("Sample Show"))
                client.newCall(homeRequest(server)).execute().use { result ->
                    assertEquals(200, result.code)
                    assertTrue(result.body.string().contains("Updated Show"))
                }
                assertTrue(server.unexpectedRequests.isEmpty())
                assertTrue(server.missingAuthRequests.isEmpty())
            }
        } finally {
            executor.shutdownNow()
            client.closeResources()
        }
    }

    @Test
    fun `unauthenticated event stream is rejected without opening a stream`() {
        val client = testClient()
        try {
            ShellFixtureServer().start().use { server ->
                client.newCall(eventRequest(server, authenticated = false))
                    .execute()
                    .use { response ->
                        assertEquals(401, response.code)
                        assertEquals("application/json", response.header("Content-Type"))
                        assertTrue(response.body.string().contains("unauthorized"))
                    }
                assertEquals(0, server.eventStreamOpenCount)
                assertEquals(1, server.missingAuthRequests.size)
                assertEquals("/api/v1/events", server.missingAuthRequests.single().path)
                assertEquals(1, server.requestsTo("/api/v1/events").size)
                assertTrue(server.unexpectedRequests.isEmpty())
            }
        } finally {
            client.closeResources()
        }
    }

    private fun eventRequest(server: ShellFixtureServer, authenticated: Boolean): Request =
        Request.Builder()
            .url("${server.baseUrl()}/api/v1/events")
            .header("Accept", "text/event-stream")
            .apply {
                if (authenticated) {
                    header("Authorization", "Bearer ${ShellWireFixtures.SESSION_TOKEN}")
                    header("X-Mariner-Device", ShellWireFixtures.DEVICE_TOKEN)
                }
            }
            .get()
            .build()

    private fun homeRequest(server: ShellFixtureServer): Request = Request.Builder()
        .url("${server.baseUrl()}/api/v1/home")
        .header("Authorization", "Bearer ${ShellWireFixtures.SESSION_TOKEN}")
        .header("X-Mariner-Device", ShellWireFixtures.DEVICE_TOKEN)
        .get()
        .build()

    private fun testClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private fun OkHttpClient.closeResources() {
        dispatcher.executorService.shutdown()
        connectionPool.evictAll()
    }

    private fun BufferedSource.hasEnded(): Boolean = try {
        read(ByteArray(16)) == -1
    } catch (_: IOException) {
        true
    }
}
