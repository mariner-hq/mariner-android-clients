package blue.mariner.mariner.core.playback

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackMediaRequestTest {
    private val source = PlaybackSource(
        url = "https://media.example.com/api/v1/items/item-1/stream",
        mode = PlaybackMode.Direct
    )

    @Test
    fun `copies headers immutably and redacts them from toString`() {
        val mutable = mutableMapOf(
            "Authorization" to "Bearer secret-session-token",
            "X-Mariner-Device" to "secret-device-token"
        )
        val request = PlaybackMediaRequest(source, mutable)
        mutable["Authorization"] = "changed"

        val headers = request.headerMap()
        assertEquals("Bearer secret-session-token", headers["Authorization"])
        assertEquals("secret-device-token", headers["X-Mariner-Device"])

        val text = request.toString()
        assertEquals(
            "PlaybackMediaRequest(source=$source, headerCount=2)",
            text
        )
        assertFalse(text.contains("secret-session-token"))
        assertFalse(text.contains("secret-device-token"))
        assertFalse(text.contains("Bearer"))
    }

    @Test
    fun `allows header-free requests`() {
        val request = PlaybackMediaRequest(source)

        assertTrue(request.headerMap().isEmpty())
        assertEquals("PlaybackMediaRequest(source=$source, headerCount=0)", request.toString())
    }

    @Test
    fun `accepts a scoped http client without exposing it in text`() {
        val client = ScopedTestHttpClient.create("https://media.example.com/".toHttpUrl())
        val request = PlaybackMediaRequest(
            source = source,
            headers = mapOf("Authorization" to "Bearer secret-session-token"),
            httpClient = client
        )

        assertEquals(client, request.httpClient)
        assertEquals(
            "PlaybackMediaRequest(source=$source, headerCount=1)",
            request.toString()
        )
        assertFalse(request.toString().contains("secret-session-token"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects blank header name`() {
        PlaybackMediaRequest(source, mapOf(" " to "value"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects newline in header value`() {
        PlaybackMediaRequest(source, mapOf("Authorization" to "Bearer token\r\nInjected: yes"))
    }
}
