package blue.mariner.mariner.core.api

import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okio.BufferedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocaleBootApiClientTest {
    @Test
    fun `parses locale boot script with scoped headers and public credentials`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                bootResponse(
                    "window.__MARINER_LOCALE__=" +
                        """{"serverDefault":"de","acceptLanguage":"fr-CA,fr;q=0.9","profileLanguage":"fr"};"""
                )
            )
            server.enqueue(
                bootResponse(
                    "window.__MARINER_LOCALE__=" +
                        """{"serverDefault":"en","acceptLanguage":"","profileLanguage":""};"""
                )
            )
            server.start()
            val signedIn = MarinerApiClient(
                baseUrl = server.url("/").toString(),
                credentials = AuthCredentialsProvider {
                    AuthCredentials("session-token", "device-token")
                },
                languageProvider = { "fr-CA" }
            )
            val anonymous = MarinerApiClient(
                baseUrl = server.url("/").toString(),
                credentials = AuthCredentialsProvider { null },
                languageProvider = { "es-MX" }
            )

            val boot = signedIn.localeBoot()
            assertEquals("de", boot.serverDefault)
            assertEquals("fr-CA,fr;q=0.9", boot.acceptLanguage)
            assertEquals("fr", boot.profileLanguage)

            val first = server.takeRequest()
            assertEquals("GET", first.method)
            assertEquals("/api/v1/locale/boot.js", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            assertEquals("device-token", first.headers["X-Mariner-Device"])
            assertEquals("fr-CA", first.headers["Accept-Language"])
            assertEquals("application/javascript", first.headers["Accept"])

            val public = anonymous.localeBoot()
            assertEquals("en", public.serverDefault)
            assertEquals("", public.profileLanguage)
            val second = server.takeRequest()
            assertEquals("/api/v1/locale/boot.js", second.target)
            assertEquals(null, second.headers["Authorization"])
            assertEquals(null, second.headers["X-Mariner-Device"])
            assertEquals("es-MX", second.headers["Accept-Language"])
        }
    }

    @Test
    fun `rejects wrong content types malformed scripts and missing fields`() = runTest {
        MockWebServer().use { server ->
            val bodies = listOf(
                """{"serverDefault":"en","acceptLanguage":"","profileLanguage":""}""",
                """window.__MARINER_LOCALE__={"serverDefault":1,"acceptLanguage":"","profileLanguage":""};""",
                """window.__MARINER_LOCALE__={"serverDefault":"en"};""",
                """window.__MARINER_LOCALE__=[];""",
                """window.__OTHER__={"serverDefault":"en"};"""
            )
            bodies.forEach { body ->
                server.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "text/html")
                        .body(body)
                        .build()
                )
                server.enqueue(bootResponse(body))
            }
            server.start()
            val client = MarinerApiClient(server.url("/").toString(), languageProvider = { "" })

            val wrongType = runCatching { client.localeBoot() }.exceptionOrNull()
            assertTrue("expected Decoding but was $wrongType", wrongType is MarinerError.Decoding)
            assertTrue(server.takeRequest(5, TimeUnit.SECONDS) != null)

            bodies.forEachIndexed { index, _ ->
                val error = runCatching { client.localeBoot() }.exceptionOrNull()
                assertTrue(
                    "case $index expected Decoding but was $error",
                    error is MarinerError.Decoding
                )
            }
        }
    }

    @Test
    fun `rejects missing content type and oversized bodies`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("window.__MARINER_LOCALE__={};")
                    .build()
            )
            val oversizedText = "x".repeat((LocaleBootReader.MAX_BYTES + 1L).toInt())
            server.enqueue(bootResponse(oversizedText))
            server.start()
            val client = MarinerApiClient(server.url("/").toString())
            val missingType = runCatching { client.localeBoot() }.exceptionOrNull()
            assertTrue(
                "expected Decoding but was $missingType",
                missingType is MarinerError.Decoding
            )
            val oversized = runCatching { client.localeBoot() }.exceptionOrNull()
            assertTrue("expected Decoding but was $oversized", oversized is MarinerError.Decoding)
        }
    }

    @Test
    fun `rejects chunked boot bodies beyond the byte cap and closes bodies`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/javascript")
                    .chunkedBody("x".repeat(64), 8)
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("window.__MARINER_LOCALE__={};")
                    .build()
            )
            server.start()
            val closed = AtomicBoolean(false)
            val trackingClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val response = chain.proceed(chain.request())
                    response.newBuilder()
                        .body(TrackingResponseBody(response.body, closed))
                        .build()
                }
                .build()
            val client = MarinerApiClient(
                server.url("/").toString(),
                okHttpClient = trackingClient
            )

            val chunked = runCatching { client.localeBoot() }.exceptionOrNull()
            assertTrue("expected Decoding but was $chunked", chunked is MarinerError.Decoding)
            val missingType = runCatching { client.localeBoot() }.exceptionOrNull()
            assertTrue(
                "expected Decoding but was $missingType",
                missingType is MarinerError.Decoding
            )
            assertTrue(closed.get())
        }
    }

    private class TrackingResponseBody(
        private val delegate: ResponseBody,
        private val closed: AtomicBoolean
    ) : ResponseBody() {
        override fun contentType(): MediaType? = delegate.contentType()

        override fun contentLength(): Long = delegate.contentLength()

        override fun source(): BufferedSource = delegate.source()

        override fun close() {
            closed.set(true)
            delegate.close()
        }
    }

    @Test
    fun `maps HTTP failures to typed errors`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(500)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"code":"internal_error","message":"server busy"}""")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(401)
                    .addHeader("Content-Type", "application/json")
                    .body("""{"code":"unauthorized","message":"authentication required"}""")
                    .build()
            )
            server.start()
            val client = MarinerApiClient(server.url("/").toString())

            val serverError = runCatching { client.localeBoot() }.exceptionOrNull()
            assertEquals(MarinerError.Server(500, "server busy", "internal_error"), serverError)
            val unauthorized = runCatching { client.localeBoot() }.exceptionOrNull()
            assertEquals(MarinerError.Unauthorized(), unauthorized)
        }
    }

    private fun bootResponse(body: String): MockResponse = MockResponse.Builder()
        .code(200)
        .addHeader("Content-Type", "application/javascript; charset=utf-8")
        .addHeader("Cache-Control", "no-store")
        .body(body)
        .build()
}
