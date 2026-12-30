package blue.mariner.mariner.core.api

import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSyncApiTest {
    @Test
    fun `transport cannot retry launch when server requests immediate retry`() = apiTest {
        server.enqueue(jsonResponse(503, "{}", "Retry-After" to "0"))
        server.enqueue(jsonResponse(200, fixture("PlaybackSyncResponse")))
        val error = runCatching { client.playbackSync("item", true) }.exceptionOrNull()
        assertEquals(503, (error as MarinerError.Server).statusCode)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `launch snapshot and mutation use the same escaped scoped endpoint`() = apiTest {
        val path = "/api/v1/items/item%2F1/playback-sync"
        val snapshot = fixture("PlaybackSyncResponse")
        val sample = fixture("PlaybackSyncRequest")
        server.enqueue(jsonResponse(200, snapshot))
        server.enqueue(jsonResponse(200, snapshot))
        server.enqueue(jsonResponse(200, snapshot.replace("current", "conflict")))

        assertEquals(4L, client.playbackSync("item/1", true)?.revision)
        server.expectRequest("POST", path).assertScopedHeaders()
        assertEquals("current", client.playbackSync("item/1", false)?.outcome)
        server.expectRequest("GET", path).assertScopedHeaders()
        val body = MarinerJson.decodeFromString<PlaybackSyncRequest>(sample)
        assertEquals("conflict", client.updatePlaybackSync("item/1", body).outcome)
        val put = server.expectRequest("PUT", path)
        put.assertScopedHeaders()
        assertEquals(MarinerJson.parseToJsonElement(sample).jsonObject, put.jsonBody())
    }

    @Test
    fun `legacy detection excludes inaccessible items proxies and authentication failures`() =
        apiTest {
            val absent = """{"code":"not_found","message":"endpoint not found"}"""
            server.enqueue(jsonResponse(404, absent))
            assertNull(client.playbackSync("item", true))
            for (body in listOf("""{"code":"not_found","message":"item not found"}""", "404")) {
                server.enqueue(jsonResponse(404, body))
                val error = runCatching { client.playbackSync("item", true) }.exceptionOrNull()
                assertEquals(404, (error as MarinerError.Server).statusCode)
            }
            server.enqueue(unauthorizedResponse())
            assertUnauthorized { client.playbackSync("item", true) }
        }

    @Test
    fun `sync transport opts in on streams and every HLS start`() = apiTest {
        val stream = client.mediaRequests.streamRequest("item", playbackSync = true)
        assertTrue(stream.urlString.endsWith("/stream?playback_sync=true"))
        repeat(2) {
            server.enqueue(jsonResponse(200, fixture("HlsSessionResponse")))
            client.startHlsSession("item", playbackSync = true)
            server.expectRequest("GET", "/api/v1/items/item/hls?playback_sync=true")
                .assertScopedHeaders()
        }
    }

    @Test
    fun `cancelled launch propagates cancellation`() = apiTest {
        server.enqueue(MockResponse.Builder().headersDelay(5, TimeUnit.SECONDS).build())
        assertCancelledInFlight { client.playbackSync("item", true) }
    }
}
