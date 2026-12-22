package blue.mariner.mariner.tv.shell

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageFactory
import blue.mariner.mariner.core.testing.ShellWireFixtures
import blue.mariner.mariner.core.testing.TestAndroidKeyStore
import blue.mariner.mariner.tv.MainActivity
import blue.mariner.mariner.tv.R
import java.io.Closeable
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * End-to-end smoke coverage for the real TV MainActivity, production Hilt
 * graph and hiltViewModel lookups over a deterministic local server fixture.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w960dp-h540dp")
class ProductionTvShellSmokeTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val server = ShellFixtureServer().start()
    private val scenarios = mutableListOf<ActivityScenario<MainActivity>>()

    @Before
    fun setUp() {
        TestAndroidKeyStore.install()
        runBlocking {
            SessionStorageFactory.createSessionPersistence(context).clear()
            SessionStorageFactory.createServerAddressPreferences(context).clear()
            SessionStorageFactory.createThemeCachePreferences(context).clear()
        }
        MarinerThemeRuntime.reset()
        Locale.setDefault(Locale.US)
    }

    @After
    fun tearDown() {
        scenarios.forEach(ActivityScenario<MainActivity>::close)
        scenarios.clear()
        server.close()
        TestAndroidKeyStore.uninstall()
        MarinerThemeRuntime.reset()
        Locale.setDefault(Locale.US)
    }

    @Test
    fun `sign in opens home detail back and survives activity recreation`() {
        val scenario = launch()
        awaitLogin()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput(server.baseUrl())
        fields[1].performTextInput(ShellWireFixtures.USERNAME)
        fields[2].performTextInput(ShellWireFixtures.PASSWORD)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_connect))
            .assertIsEnabled()
            .performClick()

        awaitSignedInText(ShellWireFixtures.ITEM_TITLE, allowTransientLogin = true)
        composeRule.onNodeWithText(context.getString(R.string.tvShell_home)).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.tvShell_signedInAs, "Alex")
        ).assertIsDisplayed()

        val login = server.requestsTo("/api/v1/auth/login").single()
        assertEquals("POST", login.method)
        val home = server.requestsTo("/api/v1/home").single()
        assertEquals("Bearer ${ShellWireFixtures.SESSION_TOKEN}", home.headers["Authorization"])
        assertEquals(ShellWireFixtures.DEVICE_TOKEN, home.headers["X-Mariner-Device"])

        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).performClick()
        awaitSignedInText(context.getString(R.string.tvDetail_itemTitle))
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsDisplayed()
        composeRule.onNodeWithText("A linguist meets visitors.").assertIsDisplayed()
        assertEquals(
            1,
            server.requestsTo("/api/v1/items/${ShellWireFixtures.ITEM_ID}").size
        )

        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back)).performClick()
        awaitSignedInText(context.getString(R.string.tvShell_home))
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsDisplayed()

        scenario.recreate()
        composeRule.waitForIdle()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(context.getString(R.string.tvShell_home)).assertIsDisplayed()
        assertEquals(1, server.requestsTo("/api/v1/auth/login").size)
        assertTrue(server.unexpectedRequests.isEmpty())
    }

    @Test
    fun `persisted signed in session restores home without showing login`() {
        runBlocking {
            SessionStorageFactory.createSessionPersistence(context).write(
                Session(
                    serverUrl = server.baseUrl(),
                    sessionToken = ShellWireFixtures.SESSION_TOKEN,
                    deviceToken = ShellWireFixtures.DEVICE_TOKEN,
                    userId = "user-1",
                    username = ShellWireFixtures.USERNAME,
                    displayName = "Alex",
                    profileId = "profile-1",
                    profileKind = "standard"
                )
            )
            SessionStorageFactory.createServerAddressPreferences(context)
                .remember(server.baseUrl())
        }

        launch()
        awaitSignedInText(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(context.getString(R.string.tvShell_home)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_title))
            .assertDoesNotExist()
        assertTrue(server.requestsTo("/api/v1/auth/login").isEmpty())
        val me = server.requestsTo("/api/v1/auth/me")
        assertTrue(me.isNotEmpty())
        assertEquals(
            "Bearer ${ShellWireFixtures.SESSION_TOKEN}",
            me.first().headers["Authorization"]
        )
        assertEquals(ShellWireFixtures.DEVICE_TOKEN, me.first().headers["X-Mariner-Device"])
        val home = server.requestsTo("/api/v1/home")
        assertEquals(1, home.size)
        assertEquals(
            "Bearer ${ShellWireFixtures.SESSION_TOKEN}",
            home.single().headers["Authorization"]
        )
        assertTrue(server.unexpectedRequests.isEmpty())
    }

    private fun launch(): ActivityScenario<MainActivity> =
        ActivityScenario.launch(MainActivity::class.java).also { scenarios += it }

    private fun awaitLogin() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(context.getString(R.string.tvLogin_title))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onNodeWithText(context.getString(R.string.tvLogin_title)).assertIsDisplayed()
    }

    private fun awaitSignedInText(text: String, allowTransientLogin: Boolean = false) {
        val loginTitle = context.getString(R.string.tvLogin_title)
        val connectText = context.getString(R.string.tvLogin_connect)
        val sessionNotices = listOf(
            R.string.tvLogin_sessionExpired,
            R.string.tvLogin_sessionNotSaved,
            R.string.tvLogin_sessionRestoreFailed,
            R.string.tvLogin_signOutClearFailed
        ).map(context::getString)
        var failure: AssertionError? = null
        try {
            composeRule.waitUntil(timeoutMillis = 10_000) {
                if (hasText(text)) return@waitUntil true
                val notice = sessionNotices.firstOrNull(::hasText)
                if (notice != null) {
                    failure = AssertionError(
                        "Unexpected session notice on login screen while waiting for '$text': " +
                            "'$notice'; requests=${server.requestTargets()}; " +
                            "unexpected=${server.unexpectedRequests}"
                    )
                    return@waitUntil true
                }
                val loginVisible = hasText(loginTitle)
                val loginReady = hasText(connectText)
                val bounced = loginVisible && (loginReady || !allowTransientLogin)
                if (bounced) {
                    failure = AssertionError(
                        "Unexpected login bounce while waiting for '$text'; " +
                            "requests=${server.requestTargets()}; " +
                            "unexpected=${server.unexpectedRequests}"
                    )
                    return@waitUntil true
                }
                false
            }
        } catch (error: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError(
                "Timed out waiting for '$text'; requests=${server.requestTargets()}; " +
                    "unexpected=${server.unexpectedRequests}",
                error
            )
        }
        failure?.let { throw it }
        composeRule.onNodeWithText(text).assertIsDisplayed()
    }

    private fun hasText(text: String): Boolean =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
}

class ShellFixtureServer : Closeable {
    private val mock = MockWebServer()
    private val recorded = CopyOnWriteArrayList<RecordedRequest>()
    private val unexpected = CopyOnWriteArrayList<String>()

    val requests: List<RecordedRequest>
        get() = recorded

    val unexpectedRequests: List<String>
        get() = unexpected

    fun start(): ShellFixtureServer {
        mock.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recorded += request
                return dispatchRequest(request)
            }
        }
        mock.start()
        return this
    }

    fun baseUrl(): String = mock.url("/").toString().trimEnd('/')

    fun requestTargets(): List<String> = recorded.map { it.target.substringBefore('?') }

    fun requestsTo(path: String): List<RecordedRequest> =
        recorded.filter { it.target.substringBefore('?') == path }

    override fun close() {
        mock.close()
    }

    private fun dispatchRequest(request: RecordedRequest): MockResponse {
        val path = request.target.substringBefore('?')
        return when {
            request.method == "POST" && path == "/api/v1/auth/login" -> login(request)
            request.method == "POST" && path == "/api/v1/auth/logout" -> authorized(request) {
                json(200, ShellWireFixtures.LOGOUT_RESPONSE_JSON)
            }
            request.method == "GET" && path == "/api/v1/auth/me" -> authorized(request) {
                json(200, ShellWireFixtures.USER_JSON)
            }
            request.method == "GET" && path == "/api/v1/home" -> authorized(request) {
                json(200, ShellWireFixtures.HOME_RESPONSE_JSON)
            }
            request.method == "GET" &&
                path == "/api/v1/items/${ShellWireFixtures.ITEM_ID}" -> authorized(request) {
                json(200, ShellWireFixtures.ITEM_DETAIL_JSON)
            }
            request.method == "GET" && path == "/api/v1/theme/boot.js" ->
                script(ShellWireFixtures.THEME_BOOT_SCRIPT)
            else -> {
                unexpected += "${request.method} $path"
                json(404, NOT_FOUND_JSON)
            }
        }
    }

    private fun login(request: RecordedRequest): MockResponse {
        val body = request.body?.utf8().orEmpty().filterNot(Char::isWhitespace)
        val valid = body.contains("\"username\":\"${ShellWireFixtures.USERNAME}\"") &&
            body.contains("\"password\":\"${ShellWireFixtures.PASSWORD}\"")
        if (!valid) {
            return json(
                401,
                """{"code":"unauthorized","message":"invalid username or password"}"""
            )
        }
        return MockResponse.Builder()
            .code(200)
            .addHeader("Content-Type", "application/json")
            .addHeader(
                "Set-Cookie",
                "mariner_session=${ShellWireFixtures.SESSION_TOKEN}; HttpOnly; Path=/"
            )
            .addHeader(
                "Set-Cookie",
                "mariner_device=${ShellWireFixtures.DEVICE_TOKEN}; HttpOnly; Path=/"
            )
            .body(ShellWireFixtures.LOGIN_RESPONSE_JSON)
            .build()
    }

    private fun authorized(request: RecordedRequest, block: () -> MockResponse): MockResponse {
        if (request.headers["Authorization"] != "Bearer ${ShellWireFixtures.SESSION_TOKEN}" ||
            request.headers["X-Mariner-Device"] != ShellWireFixtures.DEVICE_TOKEN
        ) {
            return json(401, """{"code":"unauthorized","message":"authentication required"}""")
        }
        return block()
    }

    private fun json(code: Int, body: String): MockResponse = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun script(body: String): MockResponse = MockResponse.Builder()
        .code(200)
        .addHeader("Content-Type", "application/javascript; charset=utf-8")
        .addHeader("Cache-Control", "no-store")
        .body(body)
        .build()

    private companion object {
        const val NOT_FOUND_JSON = """{"code":"not_found","message":"not found"}"""
    }
}
