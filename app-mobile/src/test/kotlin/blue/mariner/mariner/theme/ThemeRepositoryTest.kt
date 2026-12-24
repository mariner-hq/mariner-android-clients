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
import blue.mariner.mariner.core.session.CachedTheme
import blue.mariner.mariner.core.session.InMemoryThemeCachePreferences
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.error.MarinerErrorMessages
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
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
        session: AccountFakeSessionGateway = AccountFakeSessionGateway(accountSession())
    ): ThemeRepository = ThemeRepository(
        themeGateway = gateway,
        sessionGateway = session,
        errorMessages = MarinerErrorMessages(context),
        cachePreferences = cache,
        scope = scope
    )

    @Test
    fun `authenticated boot applies resolved palette tracks engine and caches snapshot`() =
        runTest {
            val repository = repository()
            val light = sampleTheme()
            gateway.bootHandler = { sampleThemePayload(light, engineEnabled = true) }

            repository.start()
            repository.awaitReady()
            repository.onRestoreCompleted(signedIn = true)
            awaitThemeCondition { repository.state.value.bootSettled }

            assertEquals("mariner-light", repository.state.value.resolvedThemeId)
            assertTrue(repository.state.value.engineEnabled)
            assertEquals("mariner-light", MarinerThemeRuntime.current.id)
            assertEquals("Mariner Light", MarinerThemeRuntime.current.name)
            assertEquals("#f8fafc", MarinerThemeRuntime.current.tokenValue("background"))
            awaitThemeCondition { cache.stored?.theme?.id == "mariner-light" }
            assertEquals("https://media.example.com", cache.stored?.serverUrl)
            assertEquals("user-1", cache.stored?.userId)
        }

    @Test
    fun `boot failure keeps cached snapshot settles open and does not block`() = runTest {
        val cachedTheme = sampleTheme(
            id = "cached-paper",
            name = "Cached Paper",
            background = "#faf7f2"
        )
        cache.store(
            CachedTheme(
                theme = cachedTheme,
                engineEnabled = true,
                serverUrl = "https://media.example.com",
                userId = "user-1"
            )
        )
        val bootGate = CompletableDeferred<Unit>()
        gateway.bootHandler = {
            bootGate.await()
            throw MarinerError.Network(IOException("offline"))
        }
        val repository = repository()

        repository.start()
        repository.awaitReady()
        assertEquals("cached-paper", MarinerThemeRuntime.current.id)
        assertFalse(repository.state.value.bootSettled)
        assertEquals(0, gateway.bootCalls)

        repository.onRestoreCompleted(signedIn = true)
        awaitThemeCondition { gateway.bootCalls == 1 }
        assertEquals("cached-paper", MarinerThemeRuntime.current.id)
        bootGate.complete(Unit)
        awaitThemeCondition { repository.state.value.bootSettled }

        assertEquals("cached-paper", MarinerThemeRuntime.current.id)
        assertEquals("#faf7f2", MarinerThemeRuntime.current.tokenValue("background"))
        assertFalse(repository.state.value.bootLoading)
        assertTrue(repository.state.value.engineEnabled)
        assertEquals("cached-paper", cache.stored?.theme?.id)
    }

    @Test
    fun `catalog waits for boot boundary and engine flag then reports loading error and retry`() =
        runTest {
            val bootGate = CompletableDeferred<Unit>()
            val themesGate = CompletableDeferred<Unit>()
            gateway.bootHandler = {
                bootGate.await()
                sampleThemePayload(engineEnabled = true)
            }
            gateway.themesHandler = {
                themesGate.await()
                listOf(
                    sampleThemeSummary("mariner-dark", "Mariner Dark", "Default dark"),
                    sampleThemeSummary("paper", "Paper", "Warm paper")
                )
            }
            val repository = repository()
            repository.start()
            repository.awaitReady()
            repository.onRestoreCompleted(signedIn = true)
            repository.loadCatalog()
            assertEquals(0, gateway.themesCalls)

            bootGate.complete(Unit)
            awaitThemeCondition { repository.state.value.bootSettled }
            repository.loadCatalog()
            awaitThemeCondition { repository.state.value.catalogLoading }
            assertEquals(1, gateway.themesCalls)

            themesGate.complete(Unit)
            awaitThemeCondition { repository.state.value.catalog.size == 2 }
            assertEquals("paper", repository.state.value.catalog[1].id)
            assertEquals("Warm paper", repository.state.value.catalog[1].description)
            assertFalse(repository.state.value.catalogLoading)

            gateway.themesHandler = {
                throw MarinerError.Network(IOException("offline"))
            }
            repository.retryCatalog()
            awaitThemeCondition { repository.state.value.catalogError != null }
            assertEquals(
                context.getString(blue.mariner.mariner.R.string.errors_offline),
                repository.state.value.catalogError
            )
            assertEquals(2, gateway.themesCalls)

            gateway.themesHandler = {
                listOf(sampleThemeSummary("paper", "Paper"))
            }
            repository.retryCatalog()
            awaitThemeCondition {
                !repository.state.value.catalogLoading &&
                    repository.state.value.catalogError == null
            }
            assertEquals(listOf("paper"), repository.state.value.catalog.map { it.id })
            assertEquals(3, gateway.themesCalls)
        }

    @Test
    fun `engine disabled hides catalog loading and keeps server default package`() = runTest {
        gateway.bootHandler = {
            sampleThemePayload(
                sampleTheme(id = "mariner-dark", scheme = "dark"),
                engineEnabled = false
            )
        }
        val repository = repository()
        repository.start()
        repository.awaitReady()
        repository.onRestoreCompleted(signedIn = true)
        awaitThemeCondition { repository.state.value.bootSettled }

        assertFalse(repository.state.value.engineEnabled)
        assertEquals("mariner-dark", repository.state.value.resolvedThemeId)
        repository.loadCatalog()
        repository.retryCatalog()
        assertEquals(0, gateway.themesCalls)
        assertTrue(repository.state.value.catalog.isEmpty())
        assertNull(repository.state.value.catalogError)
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
        val gate = CompletableDeferred<Unit>()
        gateway.bootHandler = {
            gate.await()
            throw MarinerError.Network(IOException("offline"))
        }
        val repository = repository()
        repository.start()
        repository.awaitReady()
        repository.onRestoreCompleted(signedIn = true)
        awaitThemeCondition { gateway.bootCalls == 1 }
        repository.onBackground()
        assertFalse(repository.state.value.bootLoading)
        gate.complete(Unit)
        awaitThemeCondition { !repository.state.value.bootLoading }
        assertFalse(repository.state.value.bootSettled)

        gateway.bootHandler = { sampleThemePayload() }
        repository.onForeground()
        awaitThemeCondition { repository.state.value.bootSettled }
        assertEquals("mariner-light", repository.state.value.resolvedThemeId)
    }

    @Test
    fun `background between selection save and boot refresh re-fetches on foreground`() = runTest {
        val paper = sampleTheme(
            id = "paper",
            name = "Paper",
            background = "#faf7f2",
            accent = "#b45309"
        )
        val bootStart = CompletableDeferred<Unit>()
        val bootGate = CompletableDeferred<Unit>()
        var bootCalls = 0
        gateway.bootHandler = {
            bootCalls += 1
            if (bootCalls == 1) {
                sampleThemePayload(sampleTheme(id = "mariner-dark", scheme = "dark"))
            } else {
                bootStart.complete(Unit)
                bootGate.await()
                sampleThemePayload(paper)
            }
        }
        gateway.themesHandler = { listOf(sampleThemeSummary("paper", "Paper")) }
        gateway.setThemeHandler = { themeId ->
            UserProfile(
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
        awaitThemeCondition { bootStart.isCompleted }
        repository.onBackground()
        assertFalse(repository.state.value.bootLoading)
        assertFalse(repository.state.value.selectingTheme)

        gateway.bootHandler = { sampleThemePayload(paper) }
        repository.onForeground()
        awaitThemeCondition { repository.state.value.resolvedThemeId == "paper" }
        assertEquals("paper", MarinerThemeRuntime.current.id)
        assertEquals("#faf7f2", MarinerThemeRuntime.current.tokenValue("background"))
        assertTrue(gateway.bootCalls >= 3)
        assertEquals("paper", cache.stored?.theme?.id)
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
