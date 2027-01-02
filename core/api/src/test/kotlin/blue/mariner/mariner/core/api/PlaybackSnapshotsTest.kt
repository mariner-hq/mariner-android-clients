package blue.mariner.mariner.core.api

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSnapshotsTest {
    private val ids = listOf(
        "54f6f89d-3985-4b13-802c-4c197ec504ca",
        "52d83005-7387-4318-8ba4-37ec108478df"
    )

    @Test
    fun `ordered unavailable and empty snapshots remain distinct`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("PlaybackSnapshotsResponse")))
        val response = client.playbackSnapshots(ids)
        val request = server.expectRequest("POST", "/api/v1/playback-sync/snapshots")
        request.assertAuthenticated()
        assertEquals(fixture("PlaybackSnapshotsRequest"), request.jsonBody().toString())
        assertEquals(ids, response.items.map { it.mediaItemId })
        assertNull(response.items.first().snapshot)
        assertNull(checkNotNull(response.items.last().snapshot).state)
    }

    @Test
    fun `missing state is a decoding error`() = apiTest {
        val body = fixture("PlaybackSnapshotsResponse").replace("\"state\":null,", "")
        server.enqueue(jsonResponse(200, body))
        val error = runCatching { client.playbackSnapshots(ids) }.exceptionOrNull()
        assertTrue(error is MarinerError.Decoding)
    }

    @Test
    fun `rejects invalid batches before posting`() = apiTest {
        val full = List(50) { UUID(0, it.toLong()).toString() }
        val duplicate = listOf(ids.first(), ids.first().uppercase())
        for (invalid in listOf(emptyList(), full + ids.first(), duplicate, listOf("bad"))) {
            val error = runCatching { client.playbackSnapshots(invalid) }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
        }
        assertEquals(0, server.requestCount)
        assertEquals(full, PlaybackSnapshotsRequest(full).itemIds)
    }
}
