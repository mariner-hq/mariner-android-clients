package blue.mariner.mariner.tv

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.InMemorySessionPersistence
import blue.mariner.mariner.core.session.SessionPersistence
import blue.mariner.mariner.core.session.SessionStore
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.account.SessionTvAccountGateway
import blue.mariner.mariner.tv.session.SessionStoreGateway
import blue.mariner.mariner.tv.theme.SessionTvThemeGateway
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvAccountGatewayTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun json(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun userJson(themeId: String? = null): String =
        """{"id":"user-1","username":"alex","display_name":"Alex","is_admin":false,""" +
            """"profile":{"id":"profile-1","display_name":"Alex","kind":"standard",""" +
            """"avatar_key":"12-1","theme_id":${themeId?.let { "\"$it\"" } ?: "null"}}}"""

    private fun profileJson(themeId: String?, avatarKey: String): String =
        """{"id":"profile-1","display_name":"Alex","kind":"standard",""" +
            """"avatar_key":"$avatarKey","theme_id":${themeId?.let { "\"$it\"" } ?: "null"}}"""

    private data class RestoredSession(
        val store: SessionStore,
        val persistence: SessionPersistence,
        val preferences: InMemoryServerAddressPreferences
    )

    private suspend fun restoredStore(
        server: MockWebServer,
        initialThemeId: String? = null
    ): RestoredSession {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val persistence = InMemorySessionPersistence(
            testTvSession(serverUrl = baseUrl, themeId = initialThemeId)
        )
        val preferences = InMemoryServerAddressPreferences(baseUrl)
        val store = SessionStore(persistence, preferences)
        store.restore()
        return RestoredSession(store, persistence, preferences)
    }

    @Test
    fun `session theme gateway lists saves clears and applies profile to persisted session`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(json(200, userJson()))
                server.enqueue(
                    json(
                        200,
                        """[{"id":"paper","name":"Paper","description":"Warm",""" +
                            """"source":"upload","active":true}]"""
                    )
                )
                server.enqueue(json(200, profileJson("paper", "12-1")))
                server.enqueue(json(200, profileJson(null, "12-1")))
                server.start()
                val restored = restoredStore(server)
                val store = restored.store
                val sessionGateway = SessionStoreGateway(store)
                val accountGateway = SessionTvAccountGateway(sessionGateway)
                val themeGateway = SessionTvThemeGateway(sessionGateway, accountGateway)

                val meRequest = server.takeRequest(5, TimeUnit.SECONDS)
                assertEquals("/api/v1/auth/me", meRequest?.target)
                val catalog = themeGateway.themes()
                assertEquals(listOf("paper"), catalog.map { it.id })
                val themesRequest = server.takeRequest(5, TimeUnit.SECONDS)
                assertEquals("GET", themesRequest?.method)
                assertEquals("/api/v1/themes", themesRequest?.target)
                assertEquals("Bearer session-token", themesRequest?.headers?.get("Authorization"))

                val selected = themeGateway.setTheme("paper")
                assertEquals("paper", selected.themeId)
                assertEquals("paper", store.session.value?.themeId)
                assertEquals("paper", restored.persistence.read()?.themeId)
                val setRequest = server.takeRequest(5, TimeUnit.SECONDS)
                assertEquals("PUT", setRequest?.method)
                assertEquals("/api/v1/me/theme", setRequest?.target)
                assertTrue(setRequest?.body?.utf8()?.contains("\"theme_id\":\"paper\"") == true)

                val cleared = themeGateway.setTheme(null)
                assertNull(cleared.themeId)
                assertNull(store.session.value?.themeId)
                assertNull(restored.persistence.read()?.themeId)
                val clearRequest = server.takeRequest(5, TimeUnit.SECONDS)
                assertTrue(clearRequest?.body?.utf8()?.contains("\"theme_id\":null") == true)
            }
        }

    @Test
    fun `update profile updates session avatar preserving display name and body`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(json(200, userJson()))
            server.enqueue(json(200, profileJson(null, "38")))
            server.start()
            val restored = restoredStore(server)
            val store = restored.store
            val gateway = SessionTvAccountGateway(SessionStoreGateway(store))
            server.takeRequest(5, TimeUnit.SECONDS)
            val updated = gateway.updateProfile("Alex", "38")
            assertEquals("38", updated.avatarKey)
            assertEquals("38", store.session.value?.avatarKey)
            assertEquals("Alex", store.session.value?.displayName)
            val persisted = restored.persistence.read()
            assertEquals("38", persisted?.avatarKey)
            assertEquals("Alex", persisted?.displayName)
            val request = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("PUT", request?.method)
            assertEquals("/api/v1/me/profile", request?.target)
            val body = request?.body?.utf8().orEmpty()
            assertTrue(body.contains("\"display_name\":\"Alex\""))
            assertTrue(body.contains("\"avatar_key\":\"38\""))
        }
    }

    @Test
    fun `set theme 401 maps unauthorized without touching the session profile`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(json(200, userJson("paper")))
            server.enqueue(
                json(401, """{"code":"unauthorized","message":"authentication required"}""")
            )
            server.start()
            val restored = restoredStore(server, initialThemeId = "paper")
            val gateway = SessionTvAccountGateway(SessionStoreGateway(restored.store))
            server.takeRequest(5, TimeUnit.SECONDS)
            val error = runCatching { gateway.setTheme("midnight") }.exceptionOrNull()
            assertEquals(MarinerError.Unauthorized(), error)
            assertEquals("paper", restored.store.session.value?.themeId)
            assertEquals("paper", restored.persistence.read()?.themeId)
        }
    }

    @Test
    fun `gateway fences stale themes response after account switch`() = runTest {
        MockWebServer().use { server ->
            val sessionGateway = FakeTvSessionGateway(
                initialSession = testTvSession()
            )
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    sessionGateway.sessionState.value = null
                    return MockResponse.Builder().code(200).body("[]").build()
                }
            }
            server.start()
            val baseUrl = server.url("/").toString().trimEnd('/')
            sessionGateway.sessionState.value = testTvSession(serverUrl = baseUrl)
            sessionGateway.client = blue.mariner.mariner.core.api.MarinerApiClient(
                baseUrl,
                blue.mariner.mariner.core.api.AuthCredentialsProvider {
                    blue.mariner.mariner.core.api.AuthCredentials("session-token", "device-token")
                }
            )
            val gateway = SessionTvAccountGateway(sessionGateway)
            val failure = runCatching { gateway.themes() }.exceptionOrNull()
            assertTrue(failure is MarinerError.Unauthorized)
        }
    }

    @Test
    fun `authenticated theme boot uses live client and auth headers`() = runTest {
        MockWebServer().use { server ->
            val script = "var t={\"schema\":1,\"id\":\"mariner-dark\",\"name\":\"Mariner Dark\"," +
                "\"tokens\":{\"background\":\"#131314\",\"color-scheme\":\"dark\"}};" +
                "var r=document.documentElement;window.__MARINER_THEME_ENGINE__=true;"
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/javascript")
                    .body(script)
                    .build()
            )
            server.start()
            val baseUrl = server.url("/").toString().trimEnd('/')
            val sessionGateway = FakeTvSessionGateway(
                initialSession = testTvSession(serverUrl = baseUrl)
            )
            sessionGateway.client = blue.mariner.mariner.core.api.MarinerApiClient(
                baseUrl,
                blue.mariner.mariner.core.api.AuthCredentialsProvider {
                    blue.mariner.mariner.core.api.AuthCredentials("session-token", "device-token")
                }
            )
            val accountGateway = SessionTvAccountGateway(sessionGateway)
            val themeGateway = SessionTvThemeGateway(sessionGateway, accountGateway)
            val payload = themeGateway.themeBoot()
            assertEquals("mariner-dark", payload?.theme?.id)
            val request = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("/api/v1/theme/boot.js", request?.target)
            assertEquals("Bearer session-token", request?.headers?.get("Authorization"))
        }
    }
}
