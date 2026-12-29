package blue.mariner.mariner.core.testing

import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellFixtureServerTest {
    private val server = ShellFixtureServer().start()
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    @After
    fun tearDown() {
        client.dispatcher.cancelAll()
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdownNow()
        server.close()
    }

    @Test
    fun `authenticated event stream stays open and fixture close ends it`() {
        get("events").use { response ->
            val source = response.connectedStream()
            assertStreamCount(1)
            val request = server.requestsTo("/api/v1/events").single()
            assertEquals("GET", request.method)
            assertEquals(
                "Bearer ${ShellWireFixtures.SESSION_TOKEN}",
                request.header("Authorization")
            )
            assertEquals(ShellWireFixtures.DEVICE_TOKEN, request.header("X-Mariner-Device"))
            assertExpectedRequests()
            server.close()
            source.assertEnded()
        }
    }

    @Test
    fun `multiple authenticated event streams stay open and close together`() {
        get("events").use { first ->
            get("events").use { second ->
                val sources = listOf(first.connectedStream(), second.connectedStream())
                assertStreamCount(2)
                server.close()
                sources.forEach { it.assertEnded() }
            }
        }
    }

    @Test
    fun `canceling a stream allows a replacement before teardown`() {
        val call = client.newCall(request("events").build())
        call.execute().use {
            it.connectedStream()
            assertStreamCount(1)
            call.cancel()
        }
        get("events").use {
            it.connectedStream()
            assertStreamCount(2)
        }
        assertExpectedRequests()
    }

    @Test
    fun `held home response stays pending until updated shelves are published`() {
        val executor = Executors.newSingleThreadExecutor()
        try {
            server.holdNextHomeResponse()
            val response = executor.submit<String> { homeBody() }
            assertTrue(server.awaitHeldHomeRequest(2_000))
            assertTrue(server.requestsTo("/api/v1/home").isNotEmpty())
            assertFalse(response.isDone)
            server.publishHomeResponse(ShellWireFixtures.UPDATED_HOME_RESPONSE_JSON)
            val body = response.get(5, TimeUnit.SECONDS)
            assertTrue(body.contains("Updated Show"))
            assertTrue(body.contains("Sample Show"))
            assertEquals(body, homeBody())
            assertExpectedRequests()
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `publishing before home arrives releases the pending hold`() {
        server.holdNextHomeResponse()
        server.publishHomeResponse(ShellWireFixtures.UPDATED_HOME_RESPONSE_JSON)
        assertEquals(ShellWireFixtures.UPDATED_HOME_RESPONSE_JSON, homeBody())
        assertExpectedRequests()
    }

    @Test
    fun `close releases canceled home without a publish and ends waits`() {
        val executor = Executors.newSingleThreadExecutor()
        val call = client.newCall(request("home").build())
        try {
            server.holdNextHomeResponse()
            val canceled = executor.submit<Boolean> {
                try {
                    call.execute().use { false }
                } catch (_: IOException) {
                    call.isCanceled()
                }
            }
            assertTrue(server.awaitHeldHomeRequest(2_000))
            call.cancel()
            assertTrue(canceled.get(2, TimeUnit.SECONDS))
            executor.submit { server.close() }.get(5, TimeUnit.SECONDS)
            assertFalse(server.awaitHeldHomeRequest())
            assertFalse(server.awaitEventStreamOpens(1))
            assertExpectedRequests()
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `unauthenticated event stream is rejected without opening a stream`() {
        get("events", authenticated = false).use { response ->
            assertEquals(401, response.code)
            assertEquals("application/json", response.header("Content-Type"))
            assertTrue(response.body.string().contains("unauthorized"))
        }
        assertEquals(0, server.eventStreamOpenCount)
        assertEquals("/api/v1/events", server.missingAuthRequests.single().path)
        assertEquals(1, server.requestsTo("/api/v1/events").size)
        assertTrue(server.unexpectedRequests.isEmpty())
    }

    @Test
    fun `unknown routes and wrong methods stay unexpected even without credentials`() {
        get("browse?limit=1", authenticated = false).use { assertEquals(404, it.code) }
        get("items/item-1/extra").use { assertEquals(404, it.code) }
        val post = request("home").post("{}".toRequestBody()).build()
        client.newCall(post).execute().use { assertEquals(404, it.code) }
        assertEquals(
            listOf("GET /api/v1/browse", "GET /api/v1/items/item-1/extra", "POST /api/v1/home"),
            server.unexpectedRequests
        )
        assertEquals("/api/v1/browse?limit=1", server.missingAuthRequests.single().target)
        assertEquals(3, server.protectedRequests().size)
    }

    @Test
    fun `search decodes query and honors first limit and offset`() {
        get("search?q=%41rrival+&limit=1&limit=10&offset=8").use {
            assertEquals(200, it.code)
            val body = it.body.string()
            assertTrue(body.contains("Arrival"))
            assertTrue(body.contains("\"limit\":1"))
            assertTrue(body.contains("\"total\":9"))
            assertFalse(body.contains("Harbor Result"))
            assertFalse(body.contains("Ada Lovelace"))
        }
        assertExpectedRequests()
    }

    private fun request(path: String, authenticated: Boolean = true): Request.Builder =
        Request.Builder().url("${server.baseUrl()}/api/v1/$path").apply {
            if (path == "events") header("Accept", "text/event-stream")
            if (authenticated) {
                header("Authorization", "Bearer ${ShellWireFixtures.SESSION_TOKEN}")
                header("X-Mariner-Device", ShellWireFixtures.DEVICE_TOKEN)
            }
        }

    private fun get(path: String, authenticated: Boolean = true): Response =
        client.newCall(request(path, authenticated).build()).execute()

    private fun homeBody(): String = get("home").use {
        assertEquals(200, it.code)
        it.body.string()
    }

    private fun assertExpectedRequests() {
        assertTrue(server.unexpectedRequests.isEmpty())
        assertTrue(server.missingAuthRequests.isEmpty())
    }

    private fun assertStreamCount(count: Int) {
        assertTrue(server.awaitEventStreamOpens(count, 2_000))
        assertEquals(count, server.eventStreamOpenCount)
    }

    private fun Response.connectedStream(): BufferedSource {
        assertEquals(200, code)
        assertEquals("text/event-stream", header("Content-Type"))
        return body.source().also {
            assertEquals(": connected", it.readUtf8Line())
            assertEquals("", it.readUtf8Line())
        }
    }

    private fun BufferedSource.assertEnded() {
        try {
            assertEquals(-1, read(ByteArray(16)))
        } catch (timeout: SocketTimeoutException) {
            throw AssertionError("Event stream remained open after teardown", timeout)
        } catch (_: IOException) {
            // Fixture cancellation can reset the connection instead of returning EOF.
        }
    }
}
