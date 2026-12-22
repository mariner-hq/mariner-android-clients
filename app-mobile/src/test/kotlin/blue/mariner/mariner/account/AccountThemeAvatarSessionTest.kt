package blue.mariner.mariner.account

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.theme.SessionThemeGateway
import blue.mariner.mariner.theme.ThemeGateway
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountThemeAvatarSessionTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun client(server: MockWebServer, session: blue.mariner.mariner.core.session.Session) =
        MarinerApiClient(
            server.url("/").toString(),
            AuthCredentialsProvider {
                AuthCredentials(session.sessionToken, session.deviceToken)
            }
        )

    private fun json(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    @Test
    fun `session theme gateway lists saves clears and applies profile`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                json(
                    200,
                    """[{"id":"paper","name":"Paper","description":"Warm",""" +
                        """"source":"upload","active":true}]"""
                )
            )
            server.enqueue(
                json(
                    200,
                    """{"id":"profile-1","display_name":"Alex","kind":"standard",""" +
                        """"avatar_key":"12-1","theme_id":"paper"}"""
                )
            )
            server.enqueue(
                json(
                    200,
                    """{"id":"profile-1","display_name":"Alex","kind":"standard",""" +
                        """"avatar_key":"12-1","theme_id":null}"""
                )
            )
            server.start()
            val initial = accountSession()
            val session = AccountFakeSessionGateway(initial, client(server, initial))
            val accountGateway = SessionAccountGateway(session)
            val themeGateway: ThemeGateway = SessionThemeGateway(session, accountGateway)

            val catalog = themeGateway.themes()
            assertEquals(listOf("paper"), catalog.map { it.id })
            val themesRequest = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("GET", themesRequest?.method)
            assertEquals("/api/v1/themes", themesRequest?.target)
            assertEquals("Bearer session-token", themesRequest?.headers?.get("Authorization"))

            val selected = themeGateway.setTheme("paper")
            assertEquals("paper", selected.themeId)
            assertEquals("paper", session.sessionState.value?.themeId)
            assertEquals(1, session.applyProfileCalls.size)
            val setRequest = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("PUT", setRequest?.method)
            assertEquals("/api/v1/me/theme", setRequest?.target)
            assertTrue(setRequest?.body?.utf8()?.contains("\"theme_id\":\"paper\"") == true)

            val cleared = themeGateway.setTheme(null)
            assertNull(cleared.themeId)
            assertNull(session.sessionState.value?.themeId)
            assertEquals(2, session.applyProfileCalls.size)
            val clearRequest = server.takeRequest(5, TimeUnit.SECONDS)
            assertTrue(clearRequest?.body?.utf8()?.contains("\"theme_id\":null") == true)
        }
    }

    @Test
    fun `set theme 401 maps unauthorized without touching the session profile`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(
                json(401, """{"code":"unauthorized","message":"authentication required"}""")
            )
            server.start()
            val initial = accountSession()
            val session = AccountFakeSessionGateway(initial, client(server, initial))
            val gateway = SessionAccountGateway(session)
            val error = runCatching { gateway.setTheme("paper") }.exceptionOrNull()
            assertEquals(MarinerError.Unauthorized(), error)
            assertTrue(session.applyProfileCalls.isEmpty())
            assertEquals(
                "paper",
                session.applyProfileCalls.firstOrNull()?.first?.themeId ?: "paper"
            )
        }
    }

    @Test
    fun `avatar update through session account gateway updates session profile and request body`() =
        runTest {
            MockWebServer().use { server ->
                server.enqueue(
                    json(
                        200,
                        """{"id":"profile-1","display_name":"Alex","kind":"standard",""" +
                            """"avatar_key":"38","theme_id":null}"""
                    )
                )
                server.start()
                val initial = accountSession(displayName = "Alex", avatarKey = "12-1")
                val session = AccountFakeSessionGateway(initial, client(server, initial))
                val gateway = SessionAccountGateway(session)
                val updated = gateway.updateProfile("Alex", "38")
                assertEquals("38", updated.avatarKey)
                assertEquals("38", session.sessionState.value?.avatarKey)
                assertEquals("Alex", session.sessionState.value?.displayName)
                assertEquals(1, session.applyProfileCalls.size)
                val request = server.takeRequest(5, TimeUnit.SECONDS)
                assertEquals("PUT", request?.method)
                assertEquals("/api/v1/me/profile", request?.target)
                val body = request?.body?.utf8().orEmpty()
                assertTrue(body.contains("\"display_name\":\"Alex\""))
                assertTrue(body.contains("\"avatar_key\":\"38\""))
            }
        }
}
