package blue.mariner.mariner.shell

import android.content.Context
import android.os.LocaleList
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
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
import blue.mariner.mariner.navigation.PrimaryDestination
import blue.mariner.mariner.theme.ThemeRuntimeEntryPoint
import dagger.hilt.android.EntryPointAccessors
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.robolectric.Shadows.shadowOf

/**
 * End-to-end smoke coverage for the real mobile MainActivity, production Hilt
 * graph and hiltViewModel lookups over a deterministic shared local server
 * fixture. Individual journeys can override the default compact phone viewport.
 */
internal abstract class ProductionShellFixture {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    protected val harness = ProductionShellTestHarness(composeRule)
    protected val context get() = harness.context
    protected val server get() = harness.server

    @Before
    fun setUp() = harness.setUp()

    @After
    fun tearDown() = harness.tearDown()

    protected fun launchHome(
        title: String = ShellWireFixtures.ITEM_TITLE
    ): ActivityScenario<MainActivity> {
        harness.persistSignedInSession()
        val scenario = harness.launch()
        harness.awaitHomeItem(title)
        return scenario
    }

    protected fun openDetail(title: String = ShellWireFixtures.ITEM_TITLE) {
        composeRule.onNodeWithText(title).performClick()
        harness.awaitSignedInText(title)
    }

    protected fun tapBack() {
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .performClick()
    }

    protected fun openLibrary() {
        harness.selectTab(PrimaryDestination.Library)
        harness.awaitSignedInText("Movies")
    }

    protected fun openSearch() {
        harness.selectTab(PrimaryDestination.Search)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    protected fun assertSingleRequest(path: String, reason: String = "Unexpected request count") {
        assertEquals("$reason: $path", 1, server.requestsTo(path).size)
    }
}

internal fun heading(title: String) = hasText(title) and
    SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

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
    fun awaitMainLooperCondition(
        description: () -> String = { "server response" },
        condition: () -> Boolean
    ) {
        try {
            composeRule.waitUntil(timeoutMillis = 10_000) {
                idleMainLooper()
                condition()
            }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError(
                "Timed out waiting for ${description()}; requests=${server.requestTargets()}",
                error
            )
        }
    }

    fun awaitServerRequest(path: String) {
        awaitMainLooperCondition({ path }) { server.requestsTo(path).isNotEmpty() }
    }

    fun awaitThemeBootCompleted() {
        val themeStore = EntryPointAccessors.fromApplication(
            context.applicationContext,
            ThemeRuntimeEntryPoint::class.java
        ).themeStore()
        awaitMainLooperCondition(
            description = {
                val state = themeStore.state.value
                "theme boot completion; settled=${state.bootSettled}; loading=${state.bootLoading}"
            }
        ) {
            server.requestsTo("/api/v1/theme/boot.js").isNotEmpty() &&
                themeStore.state.value.bootSettled
        }
        idleMainLooper()
    }

    fun awaitEventStreamOpens(minimum: Int) {
        awaitMainLooperCondition(
            description = {
                "$minimum viewer event stream(s); opened=${server.eventStreamOpenCount}"
            }
        ) { server.eventStreamOpenCount >= minimum }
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

    fun selectTab(destination: PrimaryDestination) {
        composeRule.onNodeWithTag("nav-tab-${destination.name}")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
    }

    fun assertPrimaryDestinationsVisible() {
        PrimaryDestination.entries.forEach { destination ->
            composeRule.onNodeWithTag("nav-tab-${destination.name}").assertIsDisplayed()
        }
    }

    fun assertHomeTitleVisible() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(heading(context.getString(R.string.home_title)))
                .fetchSemanticsNodes().isNotEmpty()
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
        protected.forEach(::assertAuthenticated)
    }

    fun assertAuthenticated(request: ShellFixtureServer.RequestRecord) {
        val target = "${request.method} ${request.path}"
        assertEquals(
            "Authorization for $target",
            "Bearer ${ShellWireFixtures.SESSION_TOKEN}",
            request.header("Authorization")
        )
        assertEquals(
            "Device header for $target",
            ShellWireFixtures.DEVICE_TOKEN,
            request.header("X-Mariner-Device")
        )
    }

    fun launch(): ActivityScenario<MainActivity> =
        ActivityScenario.launch(MainActivity::class.java).also { scenarios += it }

    fun signInThroughForm(requireServerEntry: Boolean = false) {
        awaitLogin()
        val continueLabel = context.getString(R.string.login_continue)
        val enteringServer = composeRule.onAllNodesWithText(continueLabel)
            .fetchSemanticsNodes().isNotEmpty()
        if (requireServerEntry) assertTrue("Expected the server address step", enteringServer)
        if (enteringServer) {
            val serverField = composeRule.onAllNodes(hasSetTextAction())[0]
                .performScrollTo()
            serverField.performTextClearance()
            serverField.performTextInput(server.baseUrl())
            composeRule.waitForIdle()
            composeRule.onNodeWithText(continueLabel)
                .performScrollTo()
                .assertIsEnabled()
                .performClick()
            composeRule.waitForIdle()
        }
        val fields = composeRule.onAllNodes(hasSetTextAction())
        fields[0].performScrollTo().performTextInput(ShellWireFixtures.USERNAME)
        fields[1].performScrollTo().performTextInput(ShellWireFixtures.PASSWORD)
        composeRule.waitForIdle()
        val loginPath = "/api/v1/auth/login"
        val expectedRequests = server.requestsTo(loginPath).size + 1
        composeRule.onNodeWithText(context.getString(R.string.login_connect))
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        // A quiet Compose tree can still be waiting for HTTP or encrypted persistence.
        // Only start enforcing signed-in navigation once the form has actually exited.
        awaitMainLooperCondition {
            !showsText(context.getString(R.string.login_title)) &&
                composeRule.onAllNodes(
                    hasTestTag("nav-tab-Home")
                ).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(expectedRequests, server.requestsTo(loginPath).size)
    }

    fun pressBack(scenario: ActivityScenario<MainActivity>) {
        scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        idleMainLooper()
    }

    fun awaitLogin() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            showsText(context.getString(R.string.login_title))
        }
        composeRule.onNodeWithText(context.getString(R.string.login_title)).assertIsDisplayed()
    }

    fun awaitHomeItem(text: String) {
        awaitCondition(text) { findOrScrollTo(text) }
        scrollToText(text)
    }

    fun scrollToText(text: String) {
        composeRule.waitUntil(timeoutMillis = 10_000) { findOrScrollTo(text) }
        composeRule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }

    private fun findOrScrollTo(text: String): Boolean {
        if (showsText(text)) return true
        if (!hasScrollable()) return false
        // The lazy list may still be waiting for its first page.
        runCatching {
            composeRule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(text))
        }
        return showsText(text)
    }

    fun awaitSignedInText(text: String) {
        awaitCondition(text) { showsText(text) }
        composeRule.onAllNodesWithText(text)[0].assertIsDisplayed()
    }

    fun awaitAccountSectionsLoaded() {
        val settled = listOf(
            context.getString(R.string.account_statsEmpty),
            context.getString(R.string.account_devicesEmpty),
            context.getString(R.string.account_sessionsEmpty),
            ShellWireFixtures.THEME_NAME
        )
        awaitMainLooperCondition(
            description = { "account sections; missing=${settled.filterNot(::showsText)}" }
        ) { settled.all(::showsText) }
    }

    private fun awaitCondition(description: String, condition: () -> Boolean) {
        val loginTitle = context.getString(R.string.login_title)
        val sessionNotices = listOf(
            R.string.login_sessionExpired,
            R.string.login_sessionNotSaved,
            R.string.login_sessionRestoreFailed,
            R.string.login_signOutClearFailed
        ).map(context::getString)
        fun diagnostics() = "while waiting for '$description'; " +
            "requests=${server.requestTargets()}; unexpected=${server.unexpectedRequests}"
        try {
            composeRule.waitUntil(timeoutMillis = 10_000) {
                if (condition()) return@waitUntil true
                val notice = sessionNotices.firstOrNull(::showsText)
                if (notice != null) {
                    throw AssertionError("Unexpected session notice '$notice' ${diagnostics()}")
                }
                if (showsText(loginTitle)) {
                    throw AssertionError("Unexpected login bounce ${diagnostics()}")
                }
                false
            }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError("Timed out ${diagnostics()}", error)
        }
    }

    fun showsText(text: String): Boolean =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun hasScrollable(): Boolean = runCatching {
        composeRule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)
}
