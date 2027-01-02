package blue.mariner.mariner.core.api

import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackSelectionTest {
    @Test
    fun `previous episode distinguishes empty from inaccessible`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("ItemDetail")))
        server.enqueue(MockResponse.Builder().code(204).build())
        server.enqueue(jsonResponse(404, "{}"))
        assertEquals("item-1", client.previousEpisode("a/b")?.id)
        server.expectRequest("GET", "/api/v1/items/a%2Fb/previous-episode").assertAuthenticated()
        assertNull(client.previousEpisode("first"))
        val error = runCatching { client.previousEpisode("missing") }.exceptionOrNull()
        assertEquals(MarinerError.Server(404), error)
        assertRejected { client.previousEpisode("..") }
    }

    @Test
    fun `season filter preserves legacy omission and explicit false`() = apiTest {
        for (flag in listOf(null, false, true)) {
            server.enqueue(jsonResponse(200, fixture("PaginatedMediaItems")))
            client.seasonItems("s", 1, 3, presentableOnly = flag)
            val filter = flag?.let { "&presentable_only=$it" }.orEmpty()
            server.expectRequest("GET", "/api/v1/seasons/s/items?offset=1&limit=3$filter")
        }
    }

    @Test
    fun `absolute audio index keeps zero and large track indices on both paths`() = apiTest {
        for (index in listOf(null, 0L, 4_294_967_296L)) {
            server.enqueue(jsonResponse(200, fixture("HlsSessionResponse")))
            client.startHlsSession("i", audioIndex = index)
            val query = index?.let { "?audio_index=$it" }.orEmpty()
            server.expectRequest("GET", "/api/v1/items/i/hls$query")
            val stream = client.mediaRequests.streamRequest("i", audioIndex = index)
            assertEquals(index?.toString(), stream.url.queryParameter("audio_index"))
        }
        assertRejected { client.startHlsSession("i", audioIndex = -1) }
        assertRejected { client.mediaRequests.streamRequest("i", audioIndex = -1) }
    }

    @Test
    fun `explicit sync actions send only revision viewer mutation and intent`() = apiTest {
        val mutation = "737be4e6-4151-4bf3-bebc-5f40f96886e5"
        val viewer = "afde66ac-45ac-468f-aa63-053b8ebd3d9c"
        val watched = PlaybackSyncRequest.watched(mutation, 0, viewer)
        val reset = PlaybackSyncRequest.reset(mutation, 7, viewer)
        for (action in listOf(watched, reset)) {
            server.enqueue(jsonResponse(200, fixture("PlaybackSyncResponse")))
            client.updatePlaybackSync("i", action)
            val request = server.expectRequest("PUT", "/api/v1/items/i/playback-sync")
            val body = request.jsonBody()
            assertEquals(
                setOf("mutation_id", "base_revision", "expected_viewer", "intent"),
                body.keys
            )
            assertEquals(action.intent, body.getValue("intent").jsonPrimitive.content)
            assertEquals(mutation, body.getValue("mutation_id").jsonPrimitive.content)
            assertEquals(viewer, body.getValue("expected_viewer").jsonPrimitive.content)
            assertEquals(action, MarinerJson.decodeFromString<PlaybackSyncRequest>(body.toString()))
            assertRejected { action.copy(positionSeconds = 0.0) }
            assertRejected { action.copy(durationSeconds = 1.0) }
            assertRejected { action.copy(launchId = mutation) }
            assertRejected { action.copy(expectedViewer = "") }
            assertRejected { action.copy(baseRevision = -1) }
            assertRejected { action.copy(intent = "progress") }
            assertRejected { action.copy(intent = "replay") }
        }
    }
}
