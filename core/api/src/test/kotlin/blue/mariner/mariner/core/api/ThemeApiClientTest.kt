package blue.mariner.mariner.core.api

import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okio.BufferedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeApiClientTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `themes lists catalog with scoped headers`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(
                    200,
                    """[{"id":"mariner-dark","name":"Mariner Dark",""" +
                        """"description":"Default","source":"builtin","active":true},""" +
                        """{"id":"paper","name":"Paper","source":"upload","active":false}]"""
                )
            )
            server.start()
            val client = client(server)

            val themes = client.themes()

            assertEquals(2, themes.size)
            assertEquals("mariner-dark", themes[0].id)
            assertEquals("Mariner Dark", themes[0].name)
            assertEquals("Default", themes[0].description)
            assertEquals("builtin", themes[0].source)
            assertEquals(true, themes[0].active)
            assertEquals("paper", themes[1].id)
            assertEquals(null, themes[1].description)
            assertEquals("upload", themes[1].source)
            assertEquals(false, themes[1].active)

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/themes", request.target)
            assertEquals("Bearer session-token", request.headers["Authorization"])
            assertEquals("device-token", request.headers["X-Mariner-Device"])
            assertEquals("fr-CA", request.headers["Accept-Language"])
        }
    }

    @Test
    fun `set theme sends theme id or explicit null and decodes profile`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(jsonResponse(200, fixture("UserProfile")))
            server.enqueue(jsonResponse(200, fixture("UserProfile")))
            server.start()
            val client = client(server)

            val selected = client.setTheme("mariner-light")
            val cleared = client.setTheme(null)

            assertEquals("profile-1", selected.id)
            assertEquals("mariner-dark", selected.themeId)
            assertEquals("mariner-dark", cleared.themeId)

            val first = server.takeRequest()
            assertEquals("PUT", first.method)
            assertEquals("/api/v1/me/theme", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            val firstBody = json.parseToJsonElement(checkNotNull(first.body).utf8()).jsonObject
            assertEquals("mariner-light", firstBody.getValue("theme_id").jsonPrimitive.content)

            val second = server.takeRequest()
            assertEquals("PUT", second.method)
            assertEquals("/api/v1/me/theme", second.target)
            val secondBodyRaw = checkNotNull(second.body).utf8()
            val secondBody = json.parseToJsonElement(secondBodyRaw).jsonObject
            assertTrue(secondBody.containsKey("theme_id"))
            assertTrue(secondBodyRaw.contains("null"))
            assertEquals("null", secondBody.getValue("theme_id").toString())
        }
    }

    @Test
    fun `set theme maps 401 404 and 422 to typed errors`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                jsonResponse(401, """{"code":"unauthorized","message":"authentication required"}""")
            )
            server.enqueue(
                jsonResponse(404, """{"code":"not_found","message":"profile not found"}""")
            )
            server.enqueue(
                jsonResponse(
                    422,
                    """{"code":"unprocessable_entity","message":"unknown theme"}"""
                )
            )
            server.start()
            val client = client(server)

            val unauthorized = runCatching { client.setTheme("mariner-light") }.exceptionOrNull()
            val notFound = runCatching { client.setTheme("mariner-light") }.exceptionOrNull()
            val unprocessable = runCatching { client.setTheme("missing") }.exceptionOrNull()

            assertEquals(MarinerError.Unauthorized(), unauthorized)
            assertEquals(
                MarinerError.Server(404, "profile not found", "not_found"),
                notFound
            )
            assertEquals(
                MarinerError.Server(422, "unknown theme", "unprocessable_entity"),
                unprocessable
            )
        }
    }

    @Test
    fun `theme boot parses script with metadata and scoped headers`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(themeBootResponse(themeScript(engine = "true")))
            server.enqueue(themeBootResponse(themeScript(engine = "false")))
            server.enqueue(themeBootResponse(themeScript(engine = null)))
            server.start()
            val signedIn = client(server)
            val anonymous = MarinerApiClient(
                server.url("/").toString(),
                languageProvider = { "es-MX" }
            )

            val enabled = signedIn.themeBoot()
            assertEquals("mariner-light", enabled.theme.id)
            assertEquals("Mariner Light", enabled.theme.name)
            assertEquals("Light canvas", enabled.theme.description)
            assertEquals(1, enabled.theme.schema)
            assertEquals("#f8fafc", enabled.theme.tokens["background"])
            assertEquals("light", enabled.theme.tokens["color-scheme"])
            assertEquals("rail", enabled.theme.layout.nav)
            assertEquals("full", enabled.theme.layout.navSet)
            assertEquals("standard", enabled.theme.layout.targets)
            assertEquals("comfortable", enabled.theme.layout.density)
            assertEquals("wide", enabled.theme.layout.content)
            assertEquals("cinema", enabled.theme.layout.hero)
            assertEquals("poster", enabled.theme.layout.cards)
            assertEquals("full", enabled.theme.layout.motion)
            assertEquals("glass", enabled.theme.layout.chrome)
            assertEquals("subtle", enabled.theme.layout.focus)
            assertEquals("large", enabled.theme.layout.typeScale)
            assertFalse(enabled.theme.capabilities.showRatingText)
            assertTrue(enabled.engineEnabled)

            val first = server.takeRequest()
            assertEquals("GET", first.method)
            assertEquals("/api/v1/theme/boot.js", first.target)
            assertEquals("application/javascript", first.headers["Accept"])
            assertEquals("Bearer session-token", first.headers["Authorization"])
            assertEquals("device-token", first.headers["X-Mariner-Device"])
            assertEquals("fr-CA", first.headers["Accept-Language"])

            val disabled = anonymous.themeBoot()
            assertFalse(disabled.engineEnabled)
            assertEquals("mariner-light", disabled.theme.id)
            val second = server.takeRequest()
            assertEquals(null, second.headers["Authorization"])
            assertEquals(null, second.headers["X-Mariner-Device"])
            assertEquals("es-MX", second.headers["Accept-Language"])

            val defaultEnabled = signedIn.themeBoot()
            assertTrue(defaultEnabled.engineEnabled)
            assertTrue(server.takeRequest().headers["Authorization"] != null)
        }
    }

    @Test
    fun `theme boot parses delimiters inside display text and layout defaults`() = runTest {
        MockWebServer().use { server ->
            val name = "Paper;var r=window.__MARINER_THEME_ENGINE__=true"
            val body = "(function(){var t={\"id\":\"paper\",\"name\":\"$name\"," +
                "\"tokens\":{\"background\":\"#f8fafc\",\"color-scheme\":\"light\"}};" +
                "var r=document.documentElement;window.__MARINER_THEME_ENGINE__=false;" +
                "window.__MARINER_THEME__=t;})();"
            server.enqueue(themeBootResponse(body))
            server.start()
            val client = client(server)

            val payload = client.themeBoot()

            assertEquals(name, payload.theme.name)
            assertEquals("paper", payload.theme.id)
            assertFalse(payload.engineEnabled)
            assertEquals(ThemeLayout(), payload.theme.layout)
            assertEquals(ThemeCapabilities(), payload.theme.capabilities)
            assertEquals(1, payload.theme.schema)
            assertEquals(null, payload.theme.description)
        }
    }

    @Test
    fun `theme boot rejects wrong content types malformed scripts and missing fields`() = runTest {
        MockWebServer().use { server ->
            val bodies = listOf(
                """window.__MARINER_THEME__={};""",
                """(function(){var t={"id":1,"name":"Broken"};var r=document;})();""",
                """(function(){var t={"id":"paper"};var r=document;})();""",
                """(function(){var t={"id":"","name":""};var r=document;})();""",
                """(function(){var t=[];var r=document;})();""",
                """(function(){var t={"id":"paper","name":"Paper","tokens":{"a":1}};var r=document;})();"""
            )
            bodies.forEach { body ->
                server.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "text/html")
                        .body(body)
                        .build()
                )
                server.enqueue(themeBootResponse(body))
            }
            server.start()
            val client = client(server)

            val wrongType = runCatching { client.themeBoot() }.exceptionOrNull()
            assertTrue("expected Decoding but was $wrongType", wrongType is MarinerError.Decoding)
            assertTrue(server.takeRequest(5, TimeUnit.SECONDS) != null)

            bodies.forEachIndexed { index, _ ->
                val error = runCatching { client.themeBoot() }.exceptionOrNull()
                assertTrue(
                    "case $index expected Decoding but was $error",
                    error is MarinerError.Decoding
                )
            }
        }
    }

    @Test
    fun `theme boot rejects missing content type and oversized chunked bodies`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder().code(200).body(themeScript()).build()
            )
            val oversizedBody = "x".repeat(4096 * 260)
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/javascript")
                    .chunkedBody(oversizedBody, 4096)
                    .build()
            )
            server.start()
            val client = client(server)

            val missingType = runCatching { client.themeBoot() }.exceptionOrNull()
            assertTrue(
                "expected Decoding but was $missingType",
                missingType is MarinerError.Decoding
            )
            val oversized = runCatching { client.themeBoot() }.exceptionOrNull()
            assertTrue("expected Decoding but was $oversized", oversized is MarinerError.Decoding)
        }
    }

    @Test
    fun `theme boot closes bodies and maps server errors`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/javascript")
                    .body(themeScript())
                    .build()
            )
            server.enqueue(
                jsonResponse(500, """{"code":"internal_error","message":"server busy"}""")
            )
            server.enqueue(
                jsonResponse(401, """{"code":"unauthorized","message":"authentication required"}""")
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
                baseUrl = server.url("/").toString(),
                credentials = AuthCredentialsProvider {
                    AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
                },
                okHttpClient = trackingClient,
                languageProvider = { "fr-CA" }
            )

            client.themeBoot()
            assertTrue(closed.get())

            val serverError = runCatching { client.themeBoot() }.exceptionOrNull()
            assertEquals(MarinerError.Server(500, "server busy", "internal_error"), serverError)
            val unauthorized = runCatching { client.themeBoot() }.exceptionOrNull()
            assertEquals(MarinerError.Unauthorized(), unauthorized)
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

    private fun themeScript(engine: String? = "true"): String {
        val engineLine = if (engine == null) {
            ""
        } else {
            "window.__MARINER_THEME_ENGINE__=$engine;"
        }
        val themeJson = """{"schema":1,"id":"mariner-light","name":"Mariner Light",""" +
            """"description":"Light canvas","tokens":{"background":"#f8fafc",""" +
            """"color-scheme":"light","on-primary":"#ffffff"},"layout":{"nav":"rail",""" +
            """"navSet":"full","targets":"standard","density":"comfortable","content":"wide",""" +
            """"hero":"cinema","cards":"poster","motion":"full","chrome":"glass",""" +
            """"focus":"subtle","typeScale":"large"},"capabilities":{"showRatingText":false}}"""
        return "(function(){var t=$themeJson;var r=document.documentElement;" +
            "${engineLine}window.__MARINER_THEME__=t;})();"
    }

    private fun jsonResponse(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun fixture(name: String): String = fixtures().getValue(name).toString()

    private fun fixtures(): JsonObject {
        val stream = checkNotNull(
            javaClass.classLoader?.getResourceAsStream("contracts/openapi-dto-fixtures.json")
        ) { "missing contract fixtures" }
        return json.parseToJsonElement(stream.bufferedReader().use { it.readText() }).jsonObject
    }

    private fun themeBootResponse(body: String): MockResponse = MockResponse.Builder()
        .code(200)
        .addHeader("Content-Type", "application/javascript; charset=utf-8")
        .addHeader("Cache-Control", "no-store")
        .body(body)
        .build()

    private fun client(server: MockWebServer): MarinerApiClient = MarinerApiClient(
        baseUrl = server.url("/").toString(),
        credentials = AuthCredentialsProvider {
            AuthCredentials(sessionToken = "session-token", deviceToken = "device-token")
        },
        languageProvider = { "fr-CA" }
    )
}
