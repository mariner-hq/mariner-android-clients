package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.core.session.CachedTheme
import blue.mariner.mariner.core.session.InMemoryServerAddressPreferences
import blue.mariner.mariner.core.session.InMemorySessionPersistence
import blue.mariner.mariner.core.session.InMemoryThemeCachePreferences
import blue.mariner.mariner.core.session.SessionProfileFence
import blue.mariner.mariner.core.session.SessionStore
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.account.SessionTvAccountGateway
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.SessionStoreGateway
import blue.mariner.mariner.tv.theme.SessionTvThemeGateway
import blue.mariner.mariner.tv.theme.TvThemeRepository
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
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
class TvThemeRepositoryTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val gateway = FakeTvThemeGateway()
    private val cache = InMemoryThemeCachePreferences()

    @After
    fun tearDown() {
        scope.cancel()
        MarinerThemeRuntime.reset()
    }

    private fun repository(
        session: FakeTvSessionGateway = FakeTvSessionGateway(
            initialSession = testTvSession()
        )
    ): TvThemeRepository = TvThemeRepository(
        themeGateway = gateway,
        sessionGateway = session,
        errorMessages = TvErrorMessages(context),
        cachePreferences = cache,
        scope = scope
    )

    @Test
    fun `authenticated boot applies resolved palette tracks engine and caches snapshot`() =
        runTest {
            val session = FakeTvSessionGateway(initialSession = testTvSession())
            val repository = repository(session)
            val light = sampleTvTheme()
            gateway.bootHandler = { sampleTvThemePayload(light, engineEnabled = true) }

            repository.start()
            repository.awaitReady()
            repository.onRestoreCompleted(signedIn = true)
            awaitTvCondition { repository.state.value.bootSettled }

            assertEquals("mariner-light", repository.state.value.resolvedThemeId)
            assertTrue(repository.state.value.engineEnabled)
            assertEquals("mariner-light", MarinerThemeRuntime.current.id)
            assertEquals("Mariner Light", MarinerThemeRuntime.current.name)
            assertEquals("#f8fafc", MarinerThemeRuntime.current.tokenValue("background"))
            awaitTvCondition { cache.stored?.theme?.id == "mariner-light" }
            assertEquals("https://media.example.com", cache.stored?.serverUrl)
            assertEquals("user-1", cache.stored?.userId)
            assertEquals(1, gateway.bootCalls)
        }

    @Test
    fun `cached snapshot restores before network and boot failure settles open`() = runTest {
        val cachedTheme = sampleTvTheme(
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
        assertEquals("#faf7f2", MarinerThemeRuntime.current.tokenValue("background"))
        assertFalse(repository.state.value.bootSettled)
        assertEquals(0, gateway.bootCalls)

        repository.onRestoreCompleted(signedIn = true)
        awaitTvCondition { gateway.bootCalls == 1 }
        bootGate.complete(Unit)
        awaitTvCondition { repository.state.value.bootSettled }

        assertEquals("cached-paper", MarinerThemeRuntime.current.id)
        assertFalse(repository.state.value.bootLoading)
        assertTrue(repository.state.value.engineEnabled)
        assertEquals("cached-paper", cache.stored?.theme?.id)
    }

    @Test
    fun `catalog waits for boot and engine then reports loading error and retry`() = runTest {
        val bootGate = CompletableDeferred<Unit>()
        val themesGate = CompletableDeferred<Unit>()
        gateway.bootHandler = {
            bootGate.await()
            sampleTvThemePayload(engineEnabled = true)
        }
        gateway.themesHandler = {
            themesGate.await()
            listOf(
                sampleTvThemeSummary("mariner-dark", "Mariner Dark", "Default dark"),
                sampleTvThemeSummary("paper", "Paper", "Warm paper")
            )
        }
        val repository = repository()
        repository.start()
        repository.awaitReady()
        repository.onRestoreCompleted(signedIn = true)
        repository.loadCatalog()
        assertEquals(0, gateway.themesCalls)

        bootGate.complete(Unit)
        awaitTvCondition { repository.state.value.bootSettled }
        repository.loadCatalog()
        awaitTvCondition { repository.state.value.catalogLoading }
        assertEquals(1, gateway.themesCalls)

        themesGate.complete(Unit)
        awaitTvCondition { repository.state.value.catalog.size == 2 }
        assertEquals("paper", repository.state.value.catalog[1].id)
        assertEquals("Warm paper", repository.state.value.catalog[1].description)
        assertFalse(repository.state.value.catalogLoading)

        gateway.themesHandler = {
            throw MarinerError.Network(IOException("offline"))
        }
        repository.retryCatalog()
        awaitTvCondition { repository.state.value.catalogError != null }
        assertEquals(
            context.getString(R.string.tvErrors_offline),
            repository.state.value.catalogError
        )
        assertEquals(2, gateway.themesCalls)

        gateway.themesHandler = { listOf(sampleTvThemeSummary("paper", "Paper")) }
        repository.retryCatalog()
        awaitTvCondition {
            !repository.state.value.catalogLoading &&
                repository.state.value.catalogError == null
        }
        assertEquals(listOf("paper"), repository.state.value.catalog.map { it.id })
        assertEquals(3, gateway.themesCalls)
    }

    @Test
    fun `engine disabled hides catalog loading and keeps server default package`() = runTest {
        gateway.bootHandler = {
            sampleTvThemePayload(
                sampleTvTheme(id = "mariner-dark", scheme = "dark", background = "#131314"),
                engineEnabled = false
            )
        }
        val repository = repository()
        repository.start()
        repository.awaitReady()
        repository.onRestoreCompleted(signedIn = true)
        awaitTvCondition { repository.state.value.bootSettled }

        assertFalse(repository.state.value.engineEnabled)
        assertEquals("mariner-dark", repository.state.value.resolvedThemeId)
        repository.loadCatalog()
        repository.retryCatalog()
        assertEquals(0, gateway.themesCalls)
        assertTrue(repository.state.value.catalog.isEmpty())
        assertNull(repository.state.value.catalogError)
    }

    @Test
    fun `select reset theme updates profile session and colors immediately`() = runTest {
        val session = FakeTvSessionGateway(
            initialSession = testTvSession(themeId = "mariner-dark")
        )
        val paper = sampleTvTheme(
            id = "paper",
            name = "Paper",
            background = "#faf7f2",
            accent = "#b45309"
        )
        var bootTheme = sampleTvTheme(id = "mariner-dark", scheme = "dark", background = "#131314")
        gateway.bootHandler = { sampleTvThemePayload(bootTheme) }
        gateway.themesHandler = { listOf(sampleTvThemeSummary("paper", "Paper")) }
        gateway.setThemeHandler = { themeId ->
            val profile = sampleTvProfile(themeId = themeId)
            val active = session.sessionState.value
            if (active != null) {
                session.applyProfile(profile, SessionProfileFence.from(active))
            }
            bootTheme = if (themeId == "paper") paper else bootTheme
            profile
        }
        val repository = repository(session)
        repository.start()
        repository.awaitReady()
        repository.onRestoreCompleted(signedIn = true)
        awaitTvCondition { repository.state.value.bootSettled }
        repository.loadCatalog()
        awaitTvCondition { repository.state.value.catalog.size == 1 }

        repository.selectTheme("paper")
        awaitTvCondition {
            gateway.setThemeCalls.size == 1 &&
                !repository.state.value.selectingTheme &&
                repository.state.value.resolvedThemeId == "paper"
        }

        assertEquals(listOf<String?>("paper"), gateway.setThemeCalls)
        assertEquals("paper", MarinerThemeRuntime.current.id)
        assertEquals("#faf7f2", MarinerThemeRuntime.current.tokenValue("background"))
        assertEquals("paper", session.sessionState.value?.themeId)
        assertTrue(session.applyProfileCalls.isNotEmpty())
        assertEquals(2, gateway.bootCalls)
        assertEquals("paper", cache.stored?.theme?.id)

        repository.selectTheme(null)
        awaitTvCondition {
            gateway.setThemeCalls.size == 2 &&
                !repository.state.value.selectingTheme &&
                session.sessionState.value?.themeId == null
        }
        assertEquals(listOf<String?>("paper", null), gateway.setThemeCalls)
    }

    @Test
    fun `selection 401 routes session expiry once and stale account switches ignore results`() =
        runTest {
            val session = FakeTvSessionGateway(initialSession = testTvSession())
            gateway.setThemeHandler = { throw MarinerError.Unauthorized() }
            gateway.themesHandler = { listOf(sampleTvThemeSummary("paper")) }
            val repository = repository(session)
            repository.start()
            repository.awaitReady()
            repository.onRestoreCompleted(signedIn = true)
            awaitTvCondition { repository.state.value.bootSettled }
            repository.loadCatalog()
            awaitTvCondition { repository.state.value.catalog.size == 1 }

            repository.selectTheme("paper")
            awaitTvCondition { session.unauthorizedCalls == 1 }
            assertNull(session.sessionState.value)

            val switched = FakeTvSessionGateway(
                initialSession = testTvSession(userId = "user-2")
            )
            val staleGate = CompletableDeferred<Unit>()
            val selectionGateway = FakeTvThemeGateway()
            selectionGateway.bootHandler = { sampleTvThemePayload(engineEnabled = true) }
            selectionGateway.themesHandler = { listOf(sampleTvThemeSummary("paper")) }
            selectionGateway.setThemeHandler = {
                staleGate.await()
                throw MarinerError.Unauthorized()
            }
            val staleRepository = TvThemeRepository(
                themeGateway = selectionGateway,
                sessionGateway = switched,
                errorMessages = TvErrorMessages(context),
                cachePreferences = InMemoryThemeCachePreferences(),
                scope = scope
            )
            staleRepository.start()
            staleRepository.awaitReady()
            staleRepository.onRestoreCompleted(signedIn = true)
            awaitTvCondition { staleRepository.state.value.bootSettled }
            staleRepository.loadCatalog()
            awaitTvCondition { staleRepository.state.value.catalog.size == 1 }
            staleRepository.selectTheme("paper")
            awaitTvCondition { selectionGateway.setThemeCalls.size == 1 }
            switched.sessionState.value = testTvSession(userId = "user-3")
            staleGate.complete(Unit)
            awaitTvCondition { staleRepository.state.value.bootSettled }
            assertEquals(0, switched.unauthorizedCalls)
        }

    @Test
    fun `authenticated boot and catalog 401 route session expiry once`() = runTest {
        val bootSession = FakeTvSessionGateway(initialSession = testTvSession())
        gateway.bootHandler = { throw MarinerError.Unauthorized() }
        val bootRepository = repository(bootSession)
        bootRepository.start()
        bootRepository.awaitReady()
        bootRepository.onRestoreCompleted(signedIn = true)
        awaitTvCondition { bootSession.unauthorizedCalls == 1 }
        assertNull(bootSession.sessionState.value)

        val catalogSession = FakeTvSessionGateway(
            initialSession = testTvSession(userId = "user-2")
        )
        val catalogGateway = FakeTvThemeGateway()
        catalogGateway.bootHandler = { sampleTvThemePayload() }
        catalogGateway.themesHandler = { throw MarinerError.Unauthorized() }
        val catalogRepository = TvThemeRepository(
            themeGateway = catalogGateway,
            sessionGateway = catalogSession,
            errorMessages = TvErrorMessages(context),
            cachePreferences = InMemoryThemeCachePreferences(),
            scope = scope
        )
        catalogRepository.start()
        catalogRepository.awaitReady()
        catalogRepository.onRestoreCompleted(signedIn = true)
        awaitTvCondition { catalogRepository.state.value.bootSettled }
        catalogRepository.loadCatalog()
        awaitTvCondition { catalogSession.unauthorizedCalls == 1 }
        assertNull(catalogSession.sessionState.value)
    }

    @Test
    fun `signed out remembered server fetches public boot anonymously without caching`() = runTest {
        MockWebServer().use { server ->
            val script = "var t={\"schema\":1,\"id\":\"public-server\"," +
                "\"name\":\"Public Server\",\"tokens\":{\"background\":\"#eef2ff\"," +
                "\"color-scheme\":\"light\"}};var r=document.documentElement;" +
                "window.__MARINER_THEME_ENGINE__=true;window.__MARINER_THEME__=t;"
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/javascript")
                    .body(script)
                    .build()
            )
            server.start()
            val preferences = InMemoryServerAddressPreferences(
                server.url("/").toString()
            )
            val store = SessionStore(InMemorySessionPersistence(), preferences)
            val sessionGateway: SessionGateway = SessionStoreGateway(store)
            val accountGateway = SessionTvAccountGateway(sessionGateway)
            val themeGateway = SessionTvThemeGateway(sessionGateway, accountGateway)
            val networkScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            try {
                val publicRepository = TvThemeRepository(
                    themeGateway = themeGateway,
                    sessionGateway = sessionGateway,
                    errorMessages = TvErrorMessages(context),
                    cachePreferences = cache,
                    scope = networkScope
                )
                publicRepository.start()
                publicRepository.awaitReady()
                publicRepository.onRestoreCompleted(signedIn = false)
                awaitTvCondition { publicRepository.state.value.bootSettled }

                assertEquals("public-server", publicRepository.state.value.resolvedThemeId)
                assertEquals("#eef2ff", MarinerThemeRuntime.current.tokenValue("background"))
                assertNull(cache.stored)
                val request = server.takeRequest()
                assertEquals("/api/v1/theme/boot.js", request.target)
                assertNull(request.headers["Authorization"])
                assertNull(request.headers["X-Mariner-Device"])
            } finally {
                networkScope.cancel()
            }
        }
    }

    @Test
    fun `sign out clears cache resets default and applies public boot when available`() = runTest {
        val session = FakeTvSessionGateway(initialSession = testTvSession())
        gateway.bootHandler = { sampleTvThemePayload(sampleTvTheme()) }
        val repository = repository(session)
        repository.start()
        repository.awaitReady()
        repository.onRestoreCompleted(signedIn = true)
        awaitTvCondition { repository.state.value.bootSettled }
        awaitTvCondition { cache.stored != null }

        gateway.bootHandler = { null }
        session.sessionState.value = null
        awaitTvCondition { repository.state.value.bootSettled }
        awaitTvCondition { cache.stored == null }
        assertEquals(MarinerThemeSnapshot.MarinerDark, MarinerThemeRuntime.current)
        assertEquals(
            androidx.compose.ui.graphics.Color(0xFF131314),
            MarinerPalette.Background
        )
        assertTrue(repository.state.value.engineEnabled)

        val customPublic = sampleTvTheme(
            id = "public-light",
            name = "Public Light",
            background = "#fafaf9"
        )
        gateway.bootHandler = { sampleTvThemePayload(customPublic) }
        session.sessionState.value = testTvSession(userId = "user-2")
        awaitTvCondition {
            repository.state.value.resolvedThemeId == "public-light"
        }
        assertEquals("public-light", MarinerThemeRuntime.current.id)
    }

    @Test
    fun `account switch resets then loads new account boot and cache`() = runTest {
        val session = FakeTvSessionGateway(initialSession = testTvSession(userId = "user-1"))
        var current = sampleTvTheme(id = "user-one", name = "User One")
        gateway.bootHandler = { sampleTvThemePayload(current) }
        val repository = repository(session)
        repository.start()
        repository.awaitReady()
        repository.onRestoreCompleted(signedIn = true)
        awaitTvCondition { repository.state.value.resolvedThemeId == "user-one" }
        awaitTvCondition { cache.stored?.userId == "user-1" }

        current = sampleTvTheme(
            id = "user-two",
            name = "User Two",
            background = "#fff7ed"
        )
        session.sessionState.value = testTvSession(userId = "user-2")
        awaitTvCondition { repository.state.value.resolvedThemeId == "user-two" }
        awaitTvCondition { cache.stored?.userId == "user-2" }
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
        awaitTvCondition { gateway.bootCalls == 1 }
        repository.onBackground()
        assertFalse(repository.state.value.bootLoading)
        gate.complete(Unit)
        awaitTvCondition { !repository.state.value.bootLoading }
        assertFalse(repository.state.value.bootSettled)

        gateway.bootHandler = { sampleTvThemePayload() }
        repository.onForeground()
        awaitTvCondition { repository.state.value.bootSettled }
        assertEquals("mariner-light", repository.state.value.resolvedThemeId)
    }

    @Test
    fun `background between selection save and boot refresh re-fetches on foreground`() = runTest {
        val session = FakeTvSessionGateway(initialSession = testTvSession())
        val paper = sampleTvTheme(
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
                sampleTvThemePayload(sampleTvTheme(id = "mariner-dark", scheme = "dark"))
            } else {
                bootStart.complete(Unit)
                bootGate.await()
                sampleTvThemePayload(paper)
            }
        }
        gateway.themesHandler = { listOf(sampleTvThemeSummary("paper", "Paper")) }
        gateway.setThemeHandler = { themeId ->
            sampleTvProfile(themeId = themeId)
        }
        val repository = repository(session)
        repository.start()
        repository.awaitReady()
        repository.onRestoreCompleted(signedIn = true)
        awaitTvCondition { repository.state.value.bootSettled }
        repository.loadCatalog()
        awaitTvCondition { repository.state.value.catalog.size == 1 }

        repository.selectTheme("paper")
        awaitTvCondition { bootStart.isCompleted }
        repository.onBackground()
        assertFalse(repository.state.value.bootLoading)
        assertFalse(repository.state.value.selectingTheme)

        gateway.bootHandler = { sampleTvThemePayload(paper) }
        repository.onForeground()
        awaitTvCondition { repository.state.value.resolvedThemeId == "paper" }
        assertEquals("paper", MarinerThemeRuntime.current.id)
        assertEquals("#faf7f2", MarinerThemeRuntime.current.tokenValue("background"))
        assertTrue(gateway.bootCalls >= 3)
        assertEquals("paper", cache.stored?.theme?.id)
    }

    @Test
    fun `expired session anonymous boot routes auth me expiry and never caches anonymous theme`() =
        runTest {
            val session = FakeTvSessionGateway(initialSession = testTvSession())
            val anonymous = sampleTvTheme(
                id = "public-server",
                name = "Public Server",
                background = "#eef2ff"
            )
            session.validateSessionHandler = { throw MarinerError.Unauthorized() }
            gateway.bootHandler = { sampleTvThemePayload(anonymous) }
            val repository = repository(session)
            repository.start()
            repository.awaitReady()
            repository.onRestoreCompleted(signedIn = true)
            awaitTvCondition { session.unauthorizedCalls == 1 }
            awaitTvCondition { repository.state.value.bootSettled }

            assertNull(session.sessionState.value)
            assertNull(cache.stored)
            assertFalse(repository.hasCachedOwner)
            assertEquals(1, session.unauthorizedCalls)
            assertEquals("public-server", repository.state.value.resolvedThemeId)
        }
}
