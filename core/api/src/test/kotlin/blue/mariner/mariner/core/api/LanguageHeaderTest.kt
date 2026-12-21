package blue.mariner.mariner.core.api

import java.util.Locale
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageHeaderTest {
    private val credentials = AuthCredentialsProvider {
        AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
    }

    @Test
    fun `attaches accept language inside the configured scope`() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(okResponse())
            val client = scopedClient(server, languageProvider = { "ar-SA" })

            client.newCall(Request.Builder().url(server.url("/api/v1/items")).build())
                .execute()
                .use { response -> assertEquals(200, response.code) }

            val recorded = server.takeRequest()
            assertEquals("ar-SA", recorded.headers["Accept-Language"])
            assertEquals("Bearer session-token", recorded.headers["Authorization"])
            assertEquals("device-token", recorded.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `omits accept language for null or blank values and evaluates per request`() {
        MockWebServer().use { server ->
            server.start()
            repeat(4) { server.enqueue(okResponse()) }
            var language: String? = null
            val client = scopedClient(server, languageProvider = { language })

            listOf<String?>(null, "", "   ").forEach { value ->
                language = value
                client.newCall(Request.Builder().url(server.url("/api/v1/items")).build())
                    .execute()
                    .use { response -> assertEquals(200, response.code) }
                assertNull(server.takeRequest().headers["Accept-Language"])
            }

            language = " fr-CA "
            client.newCall(Request.Builder().url(server.url("/api/v1/items")).build())
                .execute()
                .use { response -> assertEquals(200, response.code) }
            assertEquals("fr-CA", server.takeRequest().headers["Accept-Language"])
        }
    }

    @Test
    fun `omits accept language outside the configured origin and mount`() {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                other.enqueue(okResponse())
                val client = scopedClient(allowed, languageProvider = { "fr-CA" })

                client.newCall(Request.Builder().url(other.url("/poster.jpg")).build())
                    .execute()
                    .use { response -> assertEquals(200, response.code) }

                val recorded = other.takeRequest()
                assertNull(recorded.headers["Accept-Language"])
                assertNull(recorded.headers["Authorization"])
            }
        }
        MockWebServer().use { server ->
            server.start()
            server.enqueue(okResponse())
            server.enqueue(okResponse())
            val origin = server.url("/mariner/")
            val scope = ServerScope(origin)
            val client = OkHttpClient.Builder()
                .addInterceptor(AuthInterceptor(scope, credentials) { "fr-CA" })
                .addNetworkInterceptor(AuthInterceptor(scope, credentials) { "fr-CA" })
                .build()

            client.newCall(Request.Builder().url(server.url("/mariner/api/v1/items")).build())
                .execute()
                .use { response -> assertEquals(200, response.code) }
            client.newCall(Request.Builder().url(server.url("/other/api/v1/items")).build())
                .execute()
                .use { response -> assertEquals(200, response.code) }

            assertEquals("fr-CA", server.takeRequest().headers["Accept-Language"])
            assertNull(server.takeRequest().headers["Accept-Language"])
            assertTrue(server.requestCount == 2)
        }
    }

    @Test
    fun `strips accept language on cross-origin redirect`() {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                allowed.enqueue(
                    MockResponse.Builder()
                        .code(302)
                        .addHeader("Location", other.url("/poster.jpg").toString())
                        .build()
                )
                other.enqueue(okResponse())
                val client = scopedClient(allowed, languageProvider = { "ar-SA" })

                client.newCall(Request.Builder().url(allowed.url("/api/v1/items")).build())
                    .execute()
                    .use { response -> assertEquals(200, response.code) }

                val first = allowed.takeRequest()
                assertEquals("ar-SA", first.headers["Accept-Language"])
                val second = other.takeRequest()
                assertNull(second.headers["Accept-Language"])
                assertNull(second.headers["Authorization"])
                assertNull(second.headers["X-Mariner-Device"])
            }
        }
    }

    @Test
    fun `strips accept language on same-origin redirect outside mount`() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder()
                    .code(302)
                    .addHeader("Location", server.url("/other/poster.jpg").toString())
                    .build()
            )
            server.enqueue(okResponse())
            val origin = server.url("/mariner/")
            val scope = ServerScope(origin)
            val client = OkHttpClient.Builder()
                .addInterceptor(AuthInterceptor(scope, credentials) { "fr-CA" })
                .addNetworkInterceptor(AuthInterceptor(scope, credentials) { "fr-CA" })
                .build()

            client.newCall(Request.Builder().url(server.url("/mariner/api/v1/items")).build())
                .execute()
                .use { response -> assertEquals(200, response.code) }

            assertEquals("fr-CA", server.takeRequest().headers["Accept-Language"])
            assertNull(server.takeRequest().headers["Accept-Language"])
        }
    }

    @Test
    fun `mariner api client sends injected language provider header`() = runTest {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/json")
                    .body("{}")
                    .build()
            )
            val client = MarinerApiClient(
                server.url("/").toString(),
                credentials = credentials,
                languageProvider = { "fr-CA" }
            )

            val home = client.home()

            val request = server.takeRequest()
            assertEquals("/api/v1/home", request.target)
            assertEquals("fr-CA", request.headers["Accept-Language"])
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertTrue(home.libraries.isEmpty())
        }
    }

    @Test
    fun `default language provider follows system locale changes per request`() = runTest {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("fr-CA"))
            MockWebServer().use { server ->
                server.start()
                repeat(2) { server.enqueue(okResponse()) }
                val client = MarinerApiClient(server.url("/").toString(), credentials = credentials)

                client.logout()
                assertEquals("fr-CA", server.takeRequest().headers["Accept-Language"])

                Locale.setDefault(Locale.forLanguageTag("ar-SA"))
                client.logout()
                assertEquals("ar-SA", server.takeRequest().headers["Accept-Language"])
            }
        } finally {
            Locale.setDefault(original)
        }
    }

    private fun scopedClient(
        server: MockWebServer,
        basePath: String = "/",
        languageProvider: () -> String?
    ): OkHttpClient {
        val scope = ServerScope(server.url(basePath))
        return OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(scope, credentials, languageProvider))
            .addNetworkInterceptor(AuthInterceptor(scope, credentials, languageProvider))
            .build()
    }

    private fun okResponse(): MockResponse = MockResponse.Builder()
        .code(200)
        .body("{}")
        .build()
}
