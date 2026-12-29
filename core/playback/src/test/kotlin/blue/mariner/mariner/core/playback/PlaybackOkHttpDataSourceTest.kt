package blue.mariner.mariner.core.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.HttpDataSource.HttpDataSourceException
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackOkHttpDataSourceTest {
    @Test
    fun `maps DataSpec position and length to HTTP Range and reads 206`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(206)
                    .addHeader("Content-Range", "bytes 100-109/1000")
                    .body("0123456789")
                    .build()
            )
            server.start()
            val url = server.url("/api/v1/items/i/stream").toString()
            val source = PlaybackOkHttpDataSource(OkHttpClient())

            try {
                val opened = source.open(DataSpec(Uri.parse(url), 100L, 10L))
                assertEquals(10L, opened)
                val buffer = ByteArray(10)
                val read = readFully(source, buffer)
                assertEquals("0123456789", buffer.copyOf(read).decodeToString())
                assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(4), 0, 4))
                assertEquals(
                    listOf("bytes 100-109/1000"),
                    source.getResponseHeaders()["Content-Range"]
                )
                assertEquals(url, source.getUri()?.toString())
            } finally {
                source.close()
            }

            val request = server.takeRequest()
            assertEquals("bytes=100-109", request.headers["Range"])
            assertEquals("identity", request.headers["Accept-Encoding"])
        }
    }

    @Test
    fun `open ended range sends open ended Range and reads 206`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(206)
                    .addHeader("Content-Range", "bytes 100-109/1000")
                    .body("abcdefghij")
                    .build()
            )
            server.start()
            val url = server.url("/api/v1/items/i/stream").toString()
            val source = PlaybackOkHttpDataSource(OkHttpClient())

            try {
                val opened = source.open(DataSpec(Uri.parse(url), 100L, C.LENGTH_UNSET.toLong()))
                assertEquals(10L, opened)
                val buffer = ByteArray(20)
                val read = readFully(source, buffer)
                assertEquals("abcdefghij", buffer.copyOf(read).decodeToString())
            } finally {
                source.close()
            }

            assertEquals("bytes=100-", server.takeRequest().headers["Range"])
        }
    }

    @Test
    fun `200 full response to a ranged request skips leading bytes`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("0123456789")
                    .build()
            )
            server.start()
            val url = server.url("/api/v1/items/i/stream").toString()
            val source = PlaybackOkHttpDataSource(OkHttpClient())

            try {
                val opened = source.open(DataSpec(Uri.parse(url), 5L, 4L))
                assertEquals(4L, opened)
                val buffer = ByteArray(4)
                assertEquals(4, readFully(source, buffer))
                assertEquals("5678", buffer.decodeToString())
                assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(4), 0, 4))
            } finally {
                source.close()
            }

            assertEquals("bytes=5-8", server.takeRequest().headers["Range"])
        }
    }

    @Test
    fun `416 at document end returns zero bytes`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(416)
                    .addHeader("Content-Range", "bytes */1000")
                    .build()
            )
            server.start()
            val url = server.url("/api/v1/items/i/stream").toString()
            val source = PlaybackOkHttpDataSource(OkHttpClient())

            try {
                val opened = source.open(
                    DataSpec(Uri.parse(url), 1000L, C.LENGTH_UNSET.toLong())
                )
                assertEquals(0L, opened)
                assertEquals(416, source.getResponseCode())
                assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(4), 0, 4))
            } finally {
                source.close()
            }

            assertEquals("bytes=1000-", server.takeRequest().headers["Range"])
        }
    }

    @Test
    fun `416 before document end throws InvalidResponseCodeException`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(416)
                    .addHeader("Content-Range", "bytes */1000")
                    .build()
            )
            server.start()
            val url = server.url("/api/v1/items/i/stream").toString()
            val source = PlaybackOkHttpDataSource(OkHttpClient())

            try {
                val error = runCatching {
                    source.open(DataSpec(Uri.parse(url), 500L, 10L))
                }.exceptionOrNull()
                assertTrue(error is HttpDataSource.InvalidResponseCodeException)
                assertEquals(
                    416,
                    (error as HttpDataSource.InvalidResponseCodeException).responseCode
                )
            } finally {
                source.close()
            }
        }
    }

    @Test
    fun `401 throws InvalidResponseCodeException for unauthorized mapping`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(401)
                    .body("""{"code":"unauthorized","message":"auth required"}""")
                    .build()
            )
            server.start()
            val url = server.url("/api/v1/items/i/stream").toString()
            val source = PlaybackOkHttpDataSource(OkHttpClient())

            try {
                val error = runCatching {
                    source.open(DataSpec(Uri.parse(url)))
                }.exceptionOrNull()
                assertTrue(error is HttpDataSource.InvalidResponseCodeException)
                assertEquals(
                    401,
                    (error as HttpDataSource.InvalidResponseCodeException).responseCode
                )
            } finally {
                source.close()
            }
        }
    }

    @Test
    fun `oversized error body is bounded and preserves status mapping`() {
        MockWebServer().use { server ->
            val oversized =
                ByteArray(MAX_INVALID_RESPONSE_BODY_BYTES + 256 * 1024) { 'x'.code.toByte() }
            server.enqueue(
                MockResponse.Builder()
                    .code(500)
                    .body(okio.Buffer().write(oversized))
                    .build()
            )
            server.start()
            val url = server.url("/api/v1/items/i/stream").toString()
            val source = PlaybackOkHttpDataSource(OkHttpClient())

            try {
                val error = runCatching {
                    source.open(DataSpec(Uri.parse(url)))
                }.exceptionOrNull()
                assertTrue(error is HttpDataSource.InvalidResponseCodeException)
                val invalid = error as HttpDataSource.InvalidResponseCodeException
                assertEquals(500, invalid.responseCode)
                assertEquals(MAX_INVALID_RESPONSE_BODY_BYTES, invalid.responseBody.size)
                assertTrue(invalid.responseBody.all { it == 'x'.code.toByte() })
            } finally {
                source.close()
            }
        }
    }

    @Test
    fun `close is idempotent and stream can reopen`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder().code(200).body("hello").build()
            )
            server.enqueue(
                MockResponse.Builder().code(200).body("world").build()
            )
            server.start()
            val url = server.url("/api/v1/items/i/stream").toString()
            val source = PlaybackOkHttpDataSource(OkHttpClient())

            source.open(DataSpec(Uri.parse(url)))
            val first = ByteArray(5)
            assertEquals(5, readFully(source, first))
            assertEquals("hello", first.decodeToString())
            source.close()
            source.close()

            source.open(DataSpec(Uri.parse(url)))
            val second = ByteArray(5)
            assertEquals(5, readFully(source, second))
            assertEquals("world", second.decodeToString())
            source.close()
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `cancel before registration prevents the request and close permits reuse`() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().body("next").build())
            server.start()
            val spec = DataSpec(Uri.parse(server.url("/transfer").toString()))
            val source = PlaybackOkHttpDataSource(OkHttpClient())
            source.cancel()
            try {
                val error = assertThrows(HttpDataSourceException::class.java) { source.open(spec) }
                assertTrue(error.cause is InterruptedIOException)
                assertEquals(0, server.requestCount)
            } finally {
                source.close()
            }
            try {
                assertEquals(4L, source.open(spec))
                val buffer = ByteArray(4)
                assertEquals(4, readFully(source, buffer))
                assertEquals("next", buffer.decodeToString())
                assertEquals(1, server.requestCount)
            } finally {
                source.close()
            }
        }
    }

    @Test
    fun `cancel interrupts only the owned open on a shared client`() {
        MockWebServer().use { server ->
            val releaseOther = CountDownLatch(1)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.target == "/other") {
                        releaseOther.await()
                        return MockResponse.Builder().body("other").build()
                    }
                    return MockResponse.Builder().onResponseStart(SocketEffect.Stall).build()
                }
            }
            server.start()
            val client = OkHttpClient()
            val blocked = PlaybackOkHttpDataSource(client)
            val other = PlaybackOkHttpDataSource(client)
            val workers = Executors.newFixedThreadPool(2)
            try {
                val pending = workers.submit<Long> {
                    other.open(DataSpec(Uri.parse(server.url("/other").toString())))
                }
                assertEquals("/other", server.takeRequest(2, TimeUnit.SECONDS)?.target)
                val cancelled = workers.submit<HttpDataSourceException> {
                    assertThrows(HttpDataSourceException::class.java) {
                        blocked.open(DataSpec(Uri.parse(server.url("/blocked").toString())))
                    }
                }
                assertEquals("/blocked", server.takeRequest(2, TimeUnit.SECONDS)?.target)
                blocked.cancel()
                assertTrue(cancelled.get(2, TimeUnit.SECONDS).cause is InterruptedIOException)
                releaseOther.countDown()
                assertEquals(5L, pending.get(2, TimeUnit.SECONDS))
                assertEquals(2, server.requestCount)
            } finally {
                releaseOther.countDown()
                blocked.close()
                other.close()
                workers.shutdownNow()
            }
        }
    }

    @Test
    fun `close cancels a blocked open call`() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("late")
                    .headersDelay(5, TimeUnit.SECONDS)
                    .build()
            )
            server.start()
            val url = server.url("/api/v1/items/i/stream").toString()
            val source = PlaybackOkHttpDataSource(OkHttpClient())
            val executor = Executors.newSingleThreadExecutor()
            try {
                val openFuture = executor.submit<IOException?> {
                    try {
                        source.open(DataSpec(Uri.parse(url)))
                        null
                    } catch (error: IOException) {
                        error
                    }
                }
                assertNotNull(server.takeRequest(2, TimeUnit.SECONDS))
                source.close()
                val error = openFuture.get(2, TimeUnit.SECONDS)
                assertNotNull(error)
                assertTrue(error is HttpDataSourceException)
            } finally {
                source.close()
                executor.shutdownNow()
            }
        }
    }

    private fun readFully(source: HttpDataSource, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = source.read(buffer, total, buffer.size - total)
            if (read < 0) break
            total += read
        }
        return total
    }
}
