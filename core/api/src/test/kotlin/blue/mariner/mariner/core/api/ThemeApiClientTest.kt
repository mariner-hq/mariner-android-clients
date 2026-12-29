package blue.mariner.mariner.core.api

import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeApiClientTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `themes lists catalog with scoped headers`() = apiTest {
        server.enqueue(
            jsonResponse(
                200,
                """[{"id":"mariner-dark","name":"Mariner Dark",""" +
                    """"description":"Default","source":"builtin","active":true},""" +
                    """{"id":"paper","name":"Paper","source":"upload","active":false}]"""
            )
        )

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

        val request = server.expectRequest("GET", "/api/v1/themes")
        request.assertScopedHeaders()
    }

    @Test
    fun `set theme sends theme id or explicit null and decodes profile`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("UserProfile")))
        server.enqueue(jsonResponse(200, fixture("UserProfile")))

        val selected = client.setTheme("mariner-light")
        val cleared = client.setTheme(null)

        assertEquals("profile-1", selected.id)
        assertEquals("mariner-dark", selected.themeId)
        assertEquals("mariner-dark", cleared.themeId)

        val first = server.expectRequest("PUT", "/api/v1/me/theme")
        assertEquals("Bearer session-token", first.headers["Authorization"])
        val firstBody = first.jsonBody()
        assertEquals("mariner-light", firstBody.getValue("theme_id").jsonPrimitive.content)

        val second = server.expectRequest("PUT", "/api/v1/me/theme")
        val secondBodyRaw = checkNotNull(second.body).utf8()
        val secondBody = json.parseToJsonElement(secondBodyRaw).jsonObject
        assertTrue(secondBody.containsKey("theme_id"))
        assertTrue(secondBodyRaw.contains("null"))
        assertEquals("null", secondBody.getValue("theme_id").toString())
    }

    @Test
    fun `set theme maps 401 404 and 422 to typed errors`() = apiTest {
        server.enqueue(unauthorizedResponse())
        server.enqueue(
            jsonResponse(404, """{"code":"not_found","message":"profile not found"}""")
        )
        server.enqueue(
            jsonResponse(
                422,
                """{"code":"unprocessable_entity","message":"unknown theme"}"""
            )
        )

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

    @Test
    fun `theme boot parses script with metadata and scoped headers`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(bootResponse(themeScript(engine = "true")))
            server.enqueue(bootResponse(themeScript(engine = "false")))
            server.enqueue(bootResponse(themeScript(engine = null)))
            server.start()
            val signedIn = authenticatedClient(server.url("/").toString())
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

            val first = server.expectRequest("GET", "/api/v1/theme/boot.js")
            assertEquals("application/javascript", first.headers["Accept"])
            first.assertScopedHeaders()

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
    fun `theme boot parses delimiters inside display text and layout defaults`() = apiTest {
        val name = "Paper;var r=window.__MARINER_THEME_ENGINE__=true"
        val body = "(function(){var t={\"id\":\"paper\",\"name\":\"$name\"," +
            "\"tokens\":{\"background\":\"#f8fafc\",\"color-scheme\":\"light\"}};" +
            "var r=document.documentElement;window.__MARINER_THEME_ENGINE__=false;" +
            "window.__MARINER_THEME__=t;})();"
        server.enqueue(bootResponse(body))

        val payload = client.themeBoot()

        assertEquals(name, payload.theme.name)
        assertEquals("paper", payload.theme.id)
        assertFalse(payload.engineEnabled)
        assertEquals(ThemeLayout(), payload.theme.layout)
        assertEquals(ThemeCapabilities(), payload.theme.capabilities)
        assertEquals(1, payload.theme.schema)
        assertEquals(null, payload.theme.description)
    }

    @Test
    fun `theme boot rejects wrong content types malformed scripts and missing fields`() = apiTest {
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
            server.enqueue(bootResponse(body))
        }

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

    @Test
    fun `theme boot rejects missing content type and oversized chunked bodies`() = apiTest {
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

        val missingType = runCatching { client.themeBoot() }.exceptionOrNull()
        assertTrue(
            "expected Decoding but was $missingType",
            missingType is MarinerError.Decoding
        )
        val oversized = runCatching { client.themeBoot() }.exceptionOrNull()
        assertTrue("expected Decoding but was $oversized", oversized is MarinerError.Decoding)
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
            server.enqueue(unauthorizedResponse())
            server.start()
            val closed = AtomicBoolean(false)
            val trackingClient = trackingHttpClient(closed)
            val client = MarinerApiClient(
                baseUrl = server.url("/").toString(),
                credentials = sessionCredentials,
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
}
