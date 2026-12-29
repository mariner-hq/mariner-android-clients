package blue.mariner.mariner.theme

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.account.AccountFakeSessionGateway
import blue.mariner.mariner.account.accountSession
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.InMemorySessionPersistence
import blue.mariner.mariner.core.session.InMemoryThemeCachePreferences
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionStore
import blue.mariner.mariner.core.testing.FakeThemeGateway
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.core.testing.ThemeContractFixture
import blue.mariner.mariner.core.testing.sampleTheme
import blue.mariner.mariner.core.testing.sampleThemePayload
import blue.mariner.mariner.core.testing.sampleThemeSummary
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.session.SessionStoreGateway
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ThemeRepositoryTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val gateway = FakeThemeGateway()
    private val cache = InMemoryThemeCachePreferences()

    @After
    fun tearDown() {
        scope.cancel()
        MarinerThemeRuntime.reset()
    }

    private fun repository(
        session: SessionGateway = AccountFakeSessionGateway(accountSession())
    ): ThemeRepository = ThemeRepository(
        themeGateway = gateway,
        sessionGateway = session,
        errorMessages = MarinerErrorMessages(context),
        cachePreferences = cache,
        scope = scope
    )

    private fun contract() = ThemeContractFixture(repository(), gateway, cache)

    @Test
    fun `authenticated boot applies resolved palette tracks engine and caches snapshot`() =
        runTest {
            contract().authenticatedBoot()
        }

    @Test
    fun `boot failure keeps cached snapshot settles open and does not block`() = runTest {
        contract().cachedBootFailure()
    }

    @Test
    fun `catalog waits for boot boundary and engine flag then reports loading error and retry`() =
        runTest {
            contract().catalogRetry(context.getString(blue.mariner.mariner.R.string.errors_offline))
        }

    @Test
    fun `engine disabled hides catalog loading and keeps server default package`() = runTest {
        contract().disabledEngine()
    }

    @Test
    fun `select theme saves profile reloads boot and applies new colors immediately`() = runTest {
        val paper = sampleTheme(
            id = "paper",
            name = "Paper",
            background = "#faf7f2",
            accent = "#b45309"
        )
        var bootTheme = sampleTheme(id = "mariner-dark", scheme = "dark", background = "#131314")
        gateway.bootHandler = { sampleThemePayload(bootTheme) }
        gateway.themesHandler = {
            listOf(sampleThemeSummary("paper", "Paper"))
        }
        gateway.setThemeHandler = { themeId ->
            bootTheme = if (themeId == "paper") paper else bootTheme
            blue.mariner.mariner.core.api.UserProfile(
                id = "profile-1",
                displayName = "Alex",
                kind = "standard",
                themeId = themeId
            )
        }
        val repository = repository()
        repository.start()
        repository.awaitReady()
        repository.onRestoreCompleted(signedIn = true)
        awaitThemeCondition { repository.state.value.bootSettled }
        repository.loadCatalog()
        awaitThemeCondition { repository.state.value.catalog.size == 1 }

        repository.selectTheme("paper")
        awaitThemeCondition {
            gateway.setThemeCalls.size == 1 &&
                !repository.state.value.selectingTheme &&
                repository.state.value.resolvedThemeId == "paper"
        }

        assertEquals(listOf<String?>("paper"), gateway.setThemeCalls)
        assertEquals("paper", MarinerThemeRuntime.current.id)
        assertEquals("#faf7f2", MarinerThemeRuntime.current.tokenValue("background"))
        assertEquals(2, gateway.bootCalls)
        assertEquals("paper", cache.stored?.theme?.id)

        repository.selectTheme(null)
        awaitThemeCondition {
            gateway.setThemeCalls.size == 2 && !repository.state.value.selectingTheme
        }
        assertEquals(listOf<String?>("paper", null), gateway.setThemeCalls)
    }

    @Test
    fun `selection 401 routes session expiry once and stale account switches ignore results`() =
        runTest {
            val session = AccountFakeSessionGateway(accountSession())
            gateway.setThemeHandler = { throw MarinerError.Unauthorized() }
            gateway.themesHandler = { listOf(sampleThemeSummary("paper")) }
            val repository = repository(session)
            repository.start()
            repository.awaitReady()
            repository.onRestoreCompleted(signedIn = true)
            awaitThemeCondition { repository.state.value.bootSettled }
            repository.loadCatalog()
            awaitThemeCondition { repository.state.value.catalog.size == 1 }

            repository.selectTheme("paper")
            awaitThemeCondition { session.unauthorizedCalls == 1 }
            assertNull(session.session.value)
            assertTrue(repository.state.value.authExpired || repository.state.value.bootSettled)

            val switched = AccountFakeSessionGateway(accountSession(userId = "user-2"))
            val staleGate = CompletableDeferred<Unit>()
            val selectionGateway = FakeThemeGateway()
            selectionGateway.bootHandler = { sampleThemePayload(engineEnabled = true) }
            selectionGateway.themesHandler = { listOf(sampleThemeSummary("paper")) }
            selectionGateway.setThemeHandler = {
                staleGate.await()
                throw MarinerError.Unauthorized()
            }
            val staleRepository = ThemeRepository(
                themeGateway = selectionGateway,
                sessionGateway = switched,
                errorMessages = MarinerErrorMessages(context),
                cachePreferences = InMemoryThemeCachePreferences(),
                scope = scope
            )
            staleRepository.start()
            staleRepository.awaitReady()
            staleRepository.onRestoreCompleted(signedIn = true)
            awaitThemeCondition { staleRepository.state.value.bootSettled }
            staleRepository.loadCatalog()
            awaitThemeCondition { staleRepository.state.value.catalog.size == 1 }
            staleRepository.selectTheme("paper")
            awaitThemeCondition { selectionGateway.setThemeCalls.size == 1 }
            switched.sessionState.value = accountSession(userId = "user-3")
            staleGate.complete(Unit)
            awaitThemeCondition { staleRepository.state.value.bootSettled }
            assertEquals(0, switched.unauthorizedCalls)
        }

    @Test
    fun `authenticated boot and catalog 401 route session expiry once`() = runTest {
        val bootSession = AccountFakeSessionGateway(accountSession())
        gateway.bootHandler = { throw MarinerError.Unauthorized() }
        val bootRepository = repository(bootSession)
        bootRepository.start()
        bootRepository.awaitReady()
        bootRepository.onRestoreCompleted(signedIn = true)
        awaitThemeCondition { bootSession.unauthorizedCalls == 1 }
        assertNull(bootSession.sessionState.value)

        val catalogSession = AccountFakeSessionGateway(accountSession(userId = "user-2"))
        val catalogGateway = FakeThemeGateway()
        catalogGateway.bootHandler = { sampleThemePayload() }
        catalogGateway.themesHandler = { throw MarinerError.Unauthorized() }
        val catalogRepository = ThemeRepository(
            themeGateway = catalogGateway,
            sessionGateway = catalogSession,
            errorMessages = MarinerErrorMessages(context),
            cachePreferences = InMemoryThemeCachePreferences(),
            scope = scope
        )
        catalogRepository.start()
        catalogRepository.awaitReady()
        catalogRepository.onRestoreCompleted(signedIn = true)
        awaitThemeCondition { catalogRepository.state.value.bootSettled }
        catalogRepository.loadCatalog()
        awaitThemeCondition { catalogSession.unauthorizedCalls == 1 }
        assertNull(catalogSession.sessionState.value)
    }

    @Test
    fun `signed out remembered server applies public boot without caching it`() = runTest {
        val session = AccountFakeSessionGateway(initialSession = null)
        val publicTheme = sampleTheme(
            id = "public-server",
            name = "Public Server",
            background = "#eef2ff"
        )
        gateway.bootHandler = { sampleThemePayload(publicTheme, engineEnabled = true) }
        val repository = repository(session)
        repository.start()
        repository.awaitReady()
        repository.onRestoreCompleted(signedIn = false)
        awaitThemeCondition { repository.state.value.bootSettled }

        assertEquals("public-server", repository.state.value.resolvedThemeId)
        assertEquals("#eef2ff", MarinerThemeRuntime.current.tokenValue("background"))
        assertNull(cache.stored)
        assertEquals(1, gateway.bootCalls)

        gateway.bootHandler = { sampleThemePayload(sampleTheme(), engineEnabled = true) }
        session.sessionState.value = accountSession(displayName = "Alex")
        awaitThemeCondition { repository.state.value.resolvedThemeId == "mariner-light" }
        assertEquals(2, gateway.bootCalls)
        awaitThemeCondition { cache.stored?.theme?.id == "mariner-light" }
    }

    @Test
    fun `sign out clears cache resets default and applies public boot when available`() = runTest {
        val session = AccountFakeSessionGateway(accountSession())
        gateway.bootHandler = { sampleThemePayload(sampleTheme()) }
        val repository = repository(session)
        repository.start()
        repository.awaitReady()
        repository.onRestoreCompleted(signedIn = true)
        awaitThemeCondition { repository.state.value.bootSettled }
        awaitThemeCondition { cache.stored != null }

        gateway.bootHandler = { null }
        session.sessionState.value = null
        awaitThemeCondition { repository.state.value.bootSettled }
        awaitThemeCondition { cache.stored == null }
        assertEquals(MarinerThemeSnapshot.MarinerDark, MarinerThemeRuntime.current)
        assertEquals(
            androidx.compose.ui.graphics.Color(0xFF131314),
            MarinerPalette.Background
        )
        assertTrue(repository.state.value.engineEnabled)

        val customPublic = sampleTheme(
            id = "public-light",
            name = "Public Light",
            background = "#fafaf9"
        )
        gateway.bootHandler = { sampleThemePayload(customPublic) }
        session.sessionState.value = accountSession(userId = "user-2")
        awaitThemeCondition {
            repository.state.value.resolvedThemeId == "public-light"
        }
        assertEquals("public-light", MarinerThemeRuntime.current.id)
    }

    @Test
    fun `account switch resets then loads the new account boot and cache`() = runTest {
        val session = AccountFakeSessionGateway(accountSession(userId = "user-1"))
        var currentTheme = sampleTheme(id = "user-one", name = "User One")
        gateway.bootHandler = { sampleThemePayload(currentTheme) }
        val repository = repository(session)
        repository.start()
        repository.awaitReady()
        repository.onRestoreCompleted(signedIn = true)
        awaitThemeCondition { repository.state.value.resolvedThemeId == "user-one" }
        awaitThemeCondition { cache.stored?.userId == "user-1" }

        currentTheme = sampleTheme(
            id = "user-two",
            name = "User Two",
            background = "#fff7ed"
        )
        session.sessionState.value = accountSession(userId = "user-2")
        awaitThemeCondition { repository.state.value.resolvedThemeId == "user-two" }
        awaitThemeCondition { cache.stored?.userId == "user-2" }
        assertEquals("#fff7ed", MarinerThemeRuntime.current.tokenValue("background"))
    }

    @Test
    fun `background fences boot and foreground retries after a failed attempt`() = runTest {
        contract().backgroundDuringBoot()
    }

    @Test
    fun `background between selection save and boot refresh re-fetches on foreground`() = runTest {
        contract().backgroundDuringSelection()
    }

    @Test
    fun `dispatched validation expiry cannot clear an identical restored mobile session`() =
        runTest {
            MockWebServer().use { server ->
                // Offline restores publish distinct owners with identical session fields.
                repeat(2) { server.enqueue(MockResponse.Builder().code(503).build()) }
                server.start()
                val initial = accountSession(serverUrl = server.url("/").toString().trimEnd('/'))
                val disk = InMemorySessionPersistence(initial)
                val live =
                    SessionStoreGateway(SessionStore(disk, InMemoryServerAddressPreferences()))
                live.restore()
                val original = checkNotNull(live.currentSignOutFence())
                val dispatched = CompletableDeferred<SessionSignOutFence>()
                val resume = CompletableDeferred<Unit>()
                val accepted = CompletableDeferred<Boolean>()
                val session = object : SessionGateway by live {
                    override suspend fun validateSession() {
                        if (!dispatched.isCompleted) throw MarinerError.Unauthorized()
                    }

                    override suspend fun handleUnauthorized(fence: SessionSignOutFence): Boolean =
                        withContext(NonCancellable) {
                            dispatched.complete(fence)
                            resume.await()
                            live.handleUnauthorized(fence).also { accepted.complete(it) }
                        }
                }
                val theme = repository(session)
                theme.start()
                theme.awaitReady()
                theme.onRestoreCompleted(signedIn = true)
                try {
                    assertEquals(original, dispatched.await())
                    live.restore()
                    assertTrue(original != live.currentSignOutFence())
                } finally {
                    resume.complete(Unit)
                }
                assertFalse(accepted.await())
                awaitThemeCondition { theme.state.value.bootSettled }
                assertFalse(theme.state.value.authExpired)
                assertEquals(initial, live.session.value)
                assertEquals(initial, disk.read())
                assertNull(live.notice.value)
                assertEquals(1, gateway.bootCalls)
            }
        }

    @Test
    fun `expired session anonymous boot routes auth me expiry and never caches anonymous theme`() =
        runTest {
            val session = AccountFakeSessionGateway(accountSession())
            val anonymous = sampleTheme(
                id = "public-server",
                name = "Public Server",
                background = "#eef2ff"
            )
            session.validateSessionHandler = { throw MarinerError.Unauthorized() }
            gateway.bootHandler = { sampleThemePayload(anonymous) }
            val repository = repository(session)
            repository.start()
            repository.awaitReady()
            repository.onRestoreCompleted(signedIn = true)
            awaitThemeCondition { session.unauthorizedCalls == 1 }
            awaitThemeCondition { repository.state.value.bootSettled }

            assertNull(session.sessionState.value)
            assertNull(cache.stored)
            assertFalse(repository.hasCachedOwner)
            assertEquals(1, session.unauthorizedCalls)
            assertEquals("public-server", repository.state.value.resolvedThemeId)
        }
}
