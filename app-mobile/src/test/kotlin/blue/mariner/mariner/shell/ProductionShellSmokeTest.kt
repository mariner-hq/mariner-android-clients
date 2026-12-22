package blue.mariner.mariner.shell

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import blue.mariner.mariner.MainActivity
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageFactory
import blue.mariner.mariner.core.testing.ShellFixtureServer
import blue.mariner.mariner.core.testing.ShellWireFixtures
import blue.mariner.mariner.core.testing.TestAndroidKeyStore
import blue.mariner.mariner.language.AppLocaleRuntime
import java.util.Locale
import kotlinx.coroutines.runBlocking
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
 * End-to-end smoke coverage for the real mobile MainActivity, production Hilt
 * graph and hiltViewModel lookups over a deterministic shared local server
 * fixture at a compact phone viewport.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h640dp")
class ProductionShellSmokeTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val previousLocale = Locale.getDefault()
    private val previousEffectiveLocale = AppLocaleRuntime.effectiveLocale
    private val previousTheme = MarinerThemeRuntime.current
    private val server = ShellFixtureServer().start()
    private val scenarios = mutableListOf<ActivityScenario<MainActivity>>()

    @Before
    fun setUp() {
        TestAndroidKeyStore.install()
        initializeWorkManagerForTestProcess()
        clearStoredPreferences()
        MarinerThemeRuntime.reset()
        Locale.setDefault(Locale.US)
        AppLocaleRuntime.effectiveLocale = null
    }

    @After
    fun tearDown() {
        val failures = mutableListOf<Throwable>()
        fun attempt(action: () -> Unit) {
            try {
                action()
            } catch (error: Throwable) {
                failures += error
            }
        }
        attempt { scenarios.toList().forEach { it.close() } }
        scenarios.clear()
        attempt { clearStoredPreferences() }
        attempt { server.close() }
        attempt { TestAndroidKeyStore.uninstall() }
        attempt {
            MarinerThemeRuntime.reset()
            MarinerThemeRuntime.apply(previousTheme, cache = false)
        }
        attempt { AppLocaleRuntime.effectiveLocale = previousEffectiveLocale }
        attempt { Locale.setDefault(previousLocale) }
        if (failures.isNotEmpty()) {
            val first = failures.first()
            failures.drop(1).forEach(first::addSuppressed)
            throw first
        }
    }

    @Test
    fun `sign in opens home detail back and survives activity recreation`() {
        val scenario = launch()
        awaitLogin()

        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performScrollTo().performTextInput(server.baseUrl())
        fields[1].performScrollTo().performTextInput(ShellWireFixtures.USERNAME)
        fields[2].performScrollTo().performTextInput(ShellWireFixtures.PASSWORD)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .performScrollTo()
            .assertIsEnabled()
            .performClick()

        awaitHomeItem(ShellWireFixtures.ITEM_TITLE, allowTransientLogin = true)
        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Alex").assertIsDisplayed()

        val login = server.requestsTo("/api/v1/auth/login").single()
        assertEquals("POST", login.method)
        val home = server.requestsTo("/api/v1/home").single()
        assertEquals("Bearer ${ShellWireFixtures.SESSION_TOKEN}", home.header("Authorization"))
        assertEquals(ShellWireFixtures.DEVICE_TOKEN, home.header("X-Mariner-Device"))

        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).performClick()
        awaitSignedInText(context.getString(R.string.detail_itemTitle))
        scrollToText(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsDisplayed()
        scrollToText("A linguist meets visitors.")
        composeRule.onNodeWithText("A linguist meets visitors.").assertIsDisplayed()
        assertEquals(
            1,
            server.requestsTo("/api/v1/items/${ShellWireFixtures.ITEM_ID}").size
        )

        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()

        scenario.recreate()
        composeRule.waitForIdle()
        awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()
        assertEquals(1, server.requestsTo("/api/v1/auth/login").size)
        assertRequestContract()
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
        awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertDoesNotExist()
        assertTrue(server.requestsTo("/api/v1/auth/login").isEmpty())
        assertTrue(server.requestsTo("/api/v1/auth/me").isNotEmpty())
        val home = server.requestsTo("/api/v1/home")
        assertEquals(1, home.size)
        assertRequestContract()
    }

    private fun initializeWorkManagerForTestProcess() {
        if (WorkManager.isInitialized()) return
        // Robolectric does not run the manifest WorkManagerInitializer provider.
        // Each task runs on a short-lived daemon thread so teardown owns no executor.
        val executor = java.util.concurrent.Executor { runnable ->
            Thread(runnable, "shell-smoke-work-manager").apply {
                isDaemon = true
                start()
            }
        }
        WorkManager.initialize(
            context,
            Configuration.Builder()
                .setExecutor(executor)
                .setTaskExecutor(executor)
                .build()
        )
    }

    private fun clearStoredPreferences() {
        runBlocking {
            SessionStorageFactory.createSessionPersistence(context).clear()
            SessionStorageFactory.createServerAddressPreferences(context).clear()
            SessionStorageFactory.createAppLanguagePreferences(context).clear()
            SessionStorageFactory.createThemeCachePreferences(context).clear()
        }
    }

    private fun assertRequestContract() {
        assertTrue(
            "Unexpected requests: ${server.unexpectedRequests}",
            server.unexpectedRequests.isEmpty()
        )
        assertTrue(
            "Protected requests missing auth: ${server.missingAuthRequests.map { it.path }}",
            server.missingAuthRequests.isEmpty()
        )
        val protected = server.protectedRequests()
        assertTrue("Expected protected requests", protected.isNotEmpty())
        protected.forEach { request ->
            assertEquals(
                "Authorization for ${request.method} ${request.path}",
                "Bearer ${ShellWireFixtures.SESSION_TOKEN}",
                request.header("Authorization")
            )
            assertEquals(
                "Device header for ${request.method} ${request.path}",
                ShellWireFixtures.DEVICE_TOKEN,
                request.header("X-Mariner-Device")
            )
        }
    }

    private fun launch(): ActivityScenario<MainActivity> =
        ActivityScenario.launch(MainActivity::class.java).also { scenarios += it }

    private fun awaitLogin() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            showsText(context.getString(R.string.login_title))
        }
        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertIsDisplayed()
    }

    private fun awaitHomeItem(text: String, allowTransientLogin: Boolean = false) {
        awaitCondition(
            description = text,
            allowTransientLogin = allowTransientLogin,
            condition = {
                if (showsText(text)) return@awaitCondition true
                if (hasScrollable()) {
                    runCatching {
                        composeRule.onAllNodes(hasScrollAction())[0]
                            .performScrollToNode(hasText(text))
                    }
                    return@awaitCondition showsText(text)
                }
                false
            }
        )
        scrollToText(text)
    }

    private fun scrollToText(text: String) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            if (showsText(text)) return@waitUntil true
            if (hasScrollable()) {
                runCatching {
                    composeRule.onAllNodes(hasScrollAction())[0]
                        .performScrollToNode(hasText(text))
                }
                return@waitUntil showsText(text)
            }
            false
        }
        composeRule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }

    private fun awaitSignedInText(text: String, allowTransientLogin: Boolean = false) {
        awaitCondition(
            description = text,
            allowTransientLogin = allowTransientLogin,
            condition = { showsText(text) }
        )
        composeRule.onNodeWithText(text).assertIsDisplayed()
    }

    private fun awaitCondition(
        description: String,
        allowTransientLogin: Boolean,
        condition: () -> Boolean
    ) {
        val loginTitle = context.getString(R.string.login_title)
        val connectText = context.getString(R.string.login_connect)
        val sessionNotices = listOf(
            R.string.login_sessionExpired,
            R.string.login_sessionNotSaved,
            R.string.login_sessionRestoreFailed,
            R.string.login_signOutClearFailed
        ).map(context::getString)
        var failure: AssertionError? = null
        try {
            composeRule.waitUntil(timeoutMillis = 10_000) {
                if (condition()) return@waitUntil true
                val notice = sessionNotices.firstOrNull(::showsText)
                if (notice != null) {
                    failure = AssertionError(
                        "Unexpected session notice on login screen while waiting for " +
                            "'$description': '$notice'; requests=${server.requestTargets()}; " +
                            "unexpected=${server.unexpectedRequests}"
                    )
                    return@waitUntil true
                }
                val loginVisible = showsText(loginTitle)
                val loginReady = showsText(connectText)
                val bounced = loginVisible && (loginReady || !allowTransientLogin)
                if (bounced) {
                    failure = AssertionError(
                        "Unexpected login bounce while waiting for '$description'; " +
                            "requests=${server.requestTargets()}; " +
                            "unexpected=${server.unexpectedRequests}"
                    )
                    return@waitUntil true
                }
                false
            }
        } catch (error: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError(
                "Timed out waiting for '$description'; requests=${server.requestTargets()}; " +
                    "unexpected=${server.unexpectedRequests}",
                error
            )
        }
        failure?.let { throw it }
    }

    private fun showsText(text: String): Boolean =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun hasScrollable(): Boolean = runCatching {
        composeRule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)
}
