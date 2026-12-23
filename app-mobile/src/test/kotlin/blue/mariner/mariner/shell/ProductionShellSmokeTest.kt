package blue.mariner.mariner.shell

import android.content.Context
import android.os.LocaleList
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.ComposeTestRule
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
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageResult
import blue.mariner.mariner.core.design.MarinerImageUnavailableReason
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.offline.DownloadWorkRuntimeRegistry
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionStorageFactory
import blue.mariner.mariner.core.testing.ShellFixtureServer
import blue.mariner.mariner.core.testing.ShellWireFixtures
import blue.mariner.mariner.core.testing.TestAndroidKeyStore
import blue.mariner.mariner.language.AppLocaleRuntime
import blue.mariner.mariner.language.MarinerLocaleResources
import blue.mariner.mariner.theme.ThemeRuntimeEntryPoint
import dagger.hilt.android.EntryPointAccessors
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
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

    private val harness = ProductionShellTestHarness(composeRule)
    private val context get() = harness.context
    private val server get() = harness.server

    @Before
    fun setUp() = harness.setUp()

    @After
    fun tearDown() = harness.tearDown()

    @Test
    fun `sign in opens home detail back and survives activity recreation`() {
        val scenario = harness.launch()
        harness.awaitLogin()

        composeRule.onAllNodes(hasSetTextAction())[0]
            .performScrollTo()
            .performTextInput(server.baseUrl())
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.login_continue))
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performScrollTo().performTextInput(ShellWireFixtures.USERNAME)
        fields[1].performScrollTo().performTextInput(ShellWireFixtures.PASSWORD)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .performScrollTo()
            .assertIsEnabled()
            .performClick()

        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE, allowTransientLogin = true)
        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.home_more))
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithText("Alex").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_close))
            .performClick()
        composeRule.onNodeWithText("Alex").assertDoesNotExist()
        harness.awaitEventStreamOpens(1)
        assertNotNull(
            "Expected the signed-in session to configure the shared artwork loader",
            MarinerImageLoader.Shared.namespace
        )
        assertNotNull(
            "Expected the production application to install a download work runtime",
            DownloadWorkRuntimeRegistry.current()
        )
        val eventStreamsBeforeRecreate = server.eventStreamOpenCount
        assertEquals(
            "Expected one authenticated viewer event stream before recreation",
            1,
            eventStreamsBeforeRecreate
        )
        assertEquals(1, server.requestsTo("/api/v1/events").size)

        val login = server.requestsTo("/api/v1/auth/login").single()
        assertEquals("POST", login.method)
        val home = server.requestsTo("/api/v1/home").single()
        assertEquals("Bearer ${ShellWireFixtures.SESSION_TOKEN}", home.header("Authorization"))
        assertEquals(ShellWireFixtures.DEVICE_TOKEN, home.header("X-Mariner-Device"))

        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).performClick()
        harness.awaitSignedInText(context.getString(R.string.detail_itemTitle))
        harness.scrollToText(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(ShellWireFixtures.ITEM_TITLE).assertIsDisplayed()
        harness.scrollToText("A linguist meets visitors.")
        composeRule.onNodeWithText("A linguist meets visitors.").assertIsDisplayed()
        assertEquals(
            1,
            server.requestsTo("/api/v1/items/${ShellWireFixtures.ITEM_ID}").size
        )

        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()

        scenario.recreate()
        composeRule.waitForIdle()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()
        harness.awaitEventStreamOpens(eventStreamsBeforeRecreate + 1)
        assertEquals(
            "Expected one new authenticated viewer event stream after recreation",
            eventStreamsBeforeRecreate + 1,
            server.eventStreamOpenCount
        )
        assertEquals(server.eventStreamOpenCount, server.requestsTo("/api/v1/events").size)
        assertEquals(1, server.requestsTo("/api/v1/auth/login").size)
        harness.assertRequestContract()
    }

    @Test
    fun `persisted signed in session restores home without showing login`() {
        harness.persistSignedInSession()

        harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)
        composeRule.onNodeWithText(context.getString(R.string.home_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertDoesNotExist()
        harness.awaitEventStreamOpens(1)
        assertEquals(
            "Expected one authenticated viewer event stream after session restore",
            1,
            server.eventStreamOpenCount
        )
        assertEquals(1, server.requestsTo("/api/v1/events").size)
        assertTrue(server.requestsTo("/api/v1/auth/login").isEmpty())
        assertTrue(server.requestsTo("/api/v1/auth/me").isNotEmpty())
        val home = server.requestsTo("/api/v1/home")
        assertEquals(1, home.size)
        harness.assertRequestContract()
    }

    @Test
    fun `account sign out confirms this account offline copies and returns to login`() {
        harness.persistSignedInSession()
        harness.launch()
        harness.awaitHomeItem(ShellWireFixtures.ITEM_TITLE)

        composeRule.onNodeWithContentDescription(context.getString(R.string.home_openAccount))
            .assertIsDisplayed()
            .performClick()
        harness.awaitSignedInText(context.getString(R.string.account_title))
        harness.awaitAccountSectionsLoaded()
        harness.scrollToText(context.getString(R.string.common_signOut))
        composeRule.onNodeWithText(context.getString(R.string.common_signOut)).performClick()

        val dialogTitle = context.getString(R.string.account_signOutTitle)
        composeRule.waitUntil(timeoutMillis = 10_000) { harness.showsText(dialogTitle) }
        composeRule.onNodeWithText(dialogTitle).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.account_signOutMessage))
            .assertIsDisplayed()
        composeRule.onNode(
            hasText(context.getString(R.string.common_cancel)) and
                hasClickAction() and
                hasAnyAncestor(isDialog())
        ).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(dialogTitle).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.account_title)).assertIsDisplayed()

        composeRule.onNodeWithText(context.getString(R.string.common_signOut))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) { harness.showsText(dialogTitle) }
        composeRule.onNodeWithText(context.getString(R.string.account_signOutConfirm))
            .performClick()
        harness.awaitLogin()
        harness.awaitServerRequest("/api/v1/auth/logout")
        assertNull(
            runBlocking { SessionStorageFactory.createSessionPersistence(context).read() }
        )
        val logout = server.requestsTo("/api/v1/auth/logout").single()
        assertEquals("POST", logout.method)
        assertEquals(
            "Bearer ${ShellWireFixtures.SESSION_TOKEN}",
            logout.header("Authorization")
        )
        assertEquals(ShellWireFixtures.DEVICE_TOKEN, logout.header("X-Mariner-Device"))
        assertTrue(
            "Protected requests missing auth: ${server.missingAuthRequests.map { it.path }}",
            server.missingAuthRequests.isEmpty()
        )
        assertTrue(
            "Sign out must not delete server downloads: ${server.unexpectedRequests}",
            server.unexpectedRequests.none { it.contains("DELETE", ignoreCase = true) }
        )
        harness.assertRequestContract()
    }
}

/**
 * Shared Robolectric shell fixture harness for tests that launch the real
 * mobile MainActivity. It owns process isolation, persisted session fixtures,
 * WorkManager setup and shared Compose wait helpers.
 */
internal class ProductionShellTestHarness(private val composeRule: ComposeTestRule) {
    private val previousLocale = Locale.getDefault()
    private val previousLocaleList = LocaleList.getDefault()
    private val previousEffectiveLocale = AppLocaleRuntime.effectiveLocale
    private val previousTheme = MarinerThemeRuntime.current
    val context: Context = ApplicationProvider.getApplicationContext()
    private val previousResourceLocale = context.resources.configuration.locales[0]
    val server = ShellFixtureServer().start()
    private val scenarios = mutableListOf<ActivityScenario<MainActivity>>()

    fun setUp() {
        TestAndroidKeyStore.install()
        initializeWorkManagerForTestProcess()
        clearStoredPreferences()
        isolateSharedImageLoader()
        MarinerThemeRuntime.reset()
        Locale.setDefault(Locale.US)
        LocaleList.setDefault(LocaleList(Locale.US))
        AppLocaleRuntime.effectiveLocale = null
    }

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
        attempt { isolateSharedImageLoader() }
        attempt { DownloadWorkRuntimeRegistry.clear() }
        attempt { TestAndroidKeyStore.uninstall() }
        attempt {
            MarinerThemeRuntime.reset()
            MarinerThemeRuntime.apply(previousTheme, cache = false)
        }
        attempt { AppLocaleRuntime.effectiveLocale = previousEffectiveLocale }
        attempt { Locale.setDefault(previousLocale) }
        attempt { LocaleList.setDefault(previousLocaleList) }
        attempt {
            (context.applicationContext as? MarinerLocaleResources)
                ?.applyLocaleResources(previousResourceLocale)
        }
        attempt { verifyIsolationRestored() }
        if (failures.isNotEmpty()) {
            val first = failures.first()
            failures.drop(1).forEach(first::addSuppressed)
            throw first
        }
    }

    fun persistSignedInSession() {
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
    }

    private fun initializeWorkManagerForTestProcess() {
        if (WorkManager.isInitialized()) return
        // Robolectric does not run the manifest WorkManagerInitializer provider.
        // A process-lifetime bounded daemon executor keeps the WorkManager
        // singleton usable and lets idle worker threads expire.
        val executor = ThreadPoolExecutor(
            0,
            1,
            1L,
            TimeUnit.SECONDS,
            LinkedBlockingQueue()
        ) { runnable ->
            Thread(runnable, "shell-smoke-work-manager").apply { isDaemon = true }
        }
        WorkManager.initialize(
            context,
            Configuration.Builder()
                .setExecutor(executor)
                .setTaskExecutor(executor)
                .build()
        )
    }

    private fun isolateSharedImageLoader() {
        MarinerImageLoader.Shared.configure(namespace = null, fetcher = null)
        MarinerImageLoader.Shared.clear()
    }

    private fun verifyIsolationRestored() {
        assertEquals("Locale default leaked across tests", previousLocale, Locale.getDefault())
        assertEquals(
            "LocaleList default leaked across tests",
            previousLocaleList.toString(),
            LocaleList.getDefault().toString()
        )
        assertEquals(
            "App locale override leaked across tests",
            previousEffectiveLocale,
            AppLocaleRuntime.effectiveLocale
        )
        assertEquals(
            "Theme runtime leaked across tests",
            previousTheme,
            MarinerThemeRuntime.current
        )
        assertNull(
            "Shared image loader namespace leaked across tests",
            MarinerImageLoader.Shared.namespace
        )
        val imageResult = runBlocking {
            MarinerImageLoader.Shared.load("/teardown-isolation.webp")
        }
        assertEquals(
            "Shared image loader fetcher leaked across tests",
            MarinerImageUnavailableReason.NoFetcher,
            (imageResult as? MarinerImageResult.Unavailable)?.reason
        )
        assertNull(
            "Download work runtime leaked across tests",
            DownloadWorkRuntimeRegistry.current()
        )
        val application = context.applicationContext
        val resourcesLocale = application.resources.configuration.locales[0]
        assertEquals(
            "App locale resources leaked across tests",
            previousResourceLocale,
            resourcesLocale
        )
    }

    fun idleMainLooper() {
        repeat(4) {
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    /**
     * Waits on Robolectric's paused main looper: Compose's waitUntil sleeps on
     * the test thread without draining queued main-thread continuations, so
     * server-facing waits must idle the looper on each poll.
     */
    private fun awaitMainLooperCondition(condition: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            idleMainLooper()
            condition()
        }
    }

    fun awaitServerRequest(path: String) {
        awaitMainLooperCondition { server.requestsTo(path).isNotEmpty() }
    }

    fun awaitThemeBootCompleted() {
        val themeStore = EntryPointAccessors.fromApplication(
            context.applicationContext,
            ThemeRuntimeEntryPoint::class.java
        ).themeStore()
        try {
            awaitMainLooperCondition {
                server.requestsTo("/api/v1/theme/boot.js").isNotEmpty() &&
                    themeStore.state.value.bootSettled
            }
        } catch (error: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError(
                "Timed out waiting for theme boot completion; " +
                    "requests=${server.requestTargets()}; " +
                    "bootSettled=${themeStore.state.value.bootSettled}; " +
                    "bootLoading=${themeStore.state.value.bootLoading}",
                error
            )
        }
        idleMainLooper()
    }

    fun awaitEventStreamOpens(minimum: Int) {
        try {
            awaitMainLooperCondition { server.eventStreamOpenCount >= minimum }
        } catch (error: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError(
                "Timed out waiting for $minimum authenticated viewer event stream(s); " +
                    "opened=${server.eventStreamOpenCount}; " +
                    "requests=${server.requestTargets()}",
                error
            )
        }
        assertTrue(
            "Expected at least $minimum authenticated viewer event stream(s); " +
                "opened=${server.eventStreamOpenCount}",
            server.eventStreamOpenCount >= minimum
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

    fun assertRequestContract() {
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

    fun launch(): ActivityScenario<MainActivity> =
        ActivityScenario.launch(MainActivity::class.java).also { scenarios += it }

    fun awaitLogin() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            showsText(context.getString(R.string.login_title))
        }
        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertIsDisplayed()
    }

    fun awaitHomeItem(text: String, allowTransientLogin: Boolean = false) {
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

    fun scrollToText(text: String) {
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

    fun awaitSignedInText(text: String, allowTransientLogin: Boolean = false) {
        awaitCondition(
            description = text,
            allowTransientLogin = allowTransientLogin,
            condition = { showsText(text) }
        )
        composeRule.onNodeWithText(text).assertIsDisplayed()
    }

    fun awaitAccountSectionsLoaded() {
        val settled = listOf(
            context.getString(R.string.account_statsEmpty),
            context.getString(R.string.account_devicesEmpty),
            context.getString(R.string.account_sessionsEmpty),
            ShellWireFixtures.THEME_NAME
        )
        try {
            awaitMainLooperCondition { settled.all(::showsText) }
        } catch (error: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError(
                "Timed out waiting for account sections to load; " +
                    "missing=${settled.filterNot(::showsText)}; " +
                    "requests=${server.requestTargets()}",
                error
            )
        }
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

    fun showsText(text: String): Boolean =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun hasScrollable(): Boolean = runCatching {
        composeRule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)
}
