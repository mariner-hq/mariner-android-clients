package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ThemeSummaryResponse
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.session.InMemoryThemeCachePreferences
import blue.mariner.mariner.core.session.SessionProfileFence
import blue.mariner.mariner.core.testing.FakeThemeGateway
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.core.testing.sampleTheme
import blue.mariner.mariner.core.testing.sampleThemePayload
import blue.mariner.mariner.core.testing.sampleThemeSummary
import blue.mariner.mariner.tv.account.TvAccountMapper
import blue.mariner.mariner.tv.account.TvAccountRoute
import blue.mariner.mariner.tv.account.TvAccountViewModel
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.theme.TvThemeRepository
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h1400dp")
class TvAccountThemeCatalogTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After
    fun tearDown() {
        scope.cancel()
        MarinerThemeRuntime.reset()
    }

    private fun profile() = TvSignedInProfile(
        displayName = "Alex",
        username = "alex",
        serverUrl = "https://media.example.com",
        isAdmin = false,
        personaKind = "standard",
        maxContentRating = null
    )

    private fun createRepository(
        session: FakeTvSessionGateway,
        gateway: FakeThemeGateway
    ): TvThemeRepository = TvThemeRepository(
        themeGateway = gateway,
        sessionGateway = session,
        errorMessages = TvErrorMessages(context),
        cachePreferences = InMemoryThemeCachePreferences(),
        scope = scope
    )

    private fun createViewModel(
        session: FakeTvSessionGateway,
        repository: TvThemeRepository
    ): TvAccountViewModel = TvAccountViewModel(
        accountGateway = FakeTvAccountGateway(),
        sessionGateway = session,
        themeStore = repository,
        mapper = TvAccountMapper(),
        errorMessages = TvErrorMessages(context),
        context = context
    )

    private fun startRepository(repository: TvThemeRepository, signedIn: Boolean = true) {
        repository.start()
        runBlocking { repository.awaitReady() }
        repository.onRestoreCompleted(signedIn = signedIn)
        composeRule.waitUntil(5_000) { repository.state.value.bootSettled }
    }

    private fun setRouteContent(viewModel: TvAccountViewModel) {
        composeRule.setContent {
            MarinerTheme {
                TvAccountRoute(
                    profile = profile(),
                    onSignOut = {},
                    onBack = {},
                    viewModel = viewModel
                )
            }
        }
    }

    @Test
    fun `empty catalog through account route loads once and stops without loop`() {
        val session = FakeTvSessionGateway(initialSession = testTvSession())
        val gateway = FakeThemeGateway()
        gateway.bootHandler = { sampleThemePayload(engineEnabled = true) }
        gateway.themesHandler = {
            check(gateway.themesCalls <= MAX_EMPTY_CATALOG_RESPONSES) {
                "bounded empty catalog guard exceeded"
            }
            emptyList()
        }
        val repository = createRepository(session, gateway)
        startRepository(repository)
        val viewModel = createViewModel(session, repository)
        setRouteContent(viewModel)

        composeRule.waitUntil(5_000) {
            gateway.themesCalls >= 1 && !repository.state.value.catalogLoading
        }
        composeRule.waitForIdle()

        assertEquals(1, gateway.themesCalls)
        assertNull(repository.state.value.catalogError)
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_serverDefaultTheme))
            .performScrollTo()
            .assertIsDisplayed()

        viewModel.openAvatarPicker()
        composeRule.waitForIdle()
        viewModel.dismissAvatarPicker()
        composeRule.waitForIdle()
        viewModel.onHidden()
        viewModel.onVisible()
        composeRule.waitForIdle()
        assertEquals(1, gateway.themesCalls)
    }

    @Test
    fun `explicit retry after empty catalog reloads once and selection preserves catalog`() {
        val session = FakeTvSessionGateway(initialSession = testTvSession())
        val gateway = FakeThemeGateway()
        gateway.bootHandler = {
            val themeId = session.sessionState.value?.themeId
            if (themeId == null) {
                sampleThemePayload(engineEnabled = true)
            } else {
                sampleThemePayload(
                    sampleTheme(id = themeId, name = "Selected"),
                    engineEnabled = true
                )
            }
        }
        gateway.themesHandler = {
            if (gateway.themesCalls == 1) {
                emptyList()
            } else {
                listOf(sampleThemeSummary("paper", "Paper", "Warm paper"))
            }
        }
        gateway.setThemeHandler = { themeId ->
            val active = session.sessionState.value
            if (active != null) {
                session.applyProfile(
                    sampleTvProfile(themeId = themeId),
                    SessionProfileFence.from(active)
                )
            }
            sampleTvProfile(themeId = themeId)
        }
        val repository = createRepository(session, gateway)
        startRepository(repository)
        val viewModel = createViewModel(session, repository)
        setRouteContent(viewModel)

        composeRule.waitUntil(5_000) {
            gateway.themesCalls >= 1 && !repository.state.value.catalogLoading
        }
        composeRule.waitForIdle()
        assertEquals(1, gateway.themesCalls)
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_serverDefaultTheme))
            .performScrollTo()
            .assertIsDisplayed()

        viewModel.retryThemeCatalog()
        composeRule.waitUntil(5_000) {
            gateway.themesCalls == 2 &&
                repository.state.value.catalog.map { it.id } == listOf("paper") &&
                !repository.state.value.catalogLoading
        }
        composeRule.waitForIdle()
        assertEquals(2, gateway.themesCalls)
        composeRule.onNodeWithText("Paper").performScrollTo().assertIsDisplayed()

        viewModel.selectTheme("paper")
        composeRule.waitUntil(5_000) {
            gateway.setThemeCalls == listOf<String?>("paper") &&
                !repository.state.value.selectingTheme &&
                repository.state.value.resolvedThemeId == "paper"
        }
        composeRule.waitForIdle()
        assertEquals("paper", repository.state.value.resolvedThemeId)
        assertEquals(listOf("paper"), repository.state.value.catalog.map { it.id })
        assertEquals(2, gateway.themesCalls)
        composeRule.onNodeWithText("Paper").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `failed catalog loads once and explicit retry button reloads it`() {
        val session = FakeTvSessionGateway(initialSession = testTvSession())
        val gateway = FakeThemeGateway()
        gateway.bootHandler = { sampleThemePayload(engineEnabled = true) }
        gateway.themesHandler = {
            if (gateway.themesCalls == 1) {
                throw MarinerError.Network(IOException("offline"))
            }
            listOf(sampleThemeSummary("paper", "Paper"))
        }
        val repository = createRepository(session, gateway)
        startRepository(repository)
        val viewModel = createViewModel(session, repository)
        setRouteContent(viewModel)

        composeRule.waitUntil(5_000) {
            gateway.themesCalls >= 1 && repository.state.value.catalogError != null
        }
        composeRule.waitForIdle()
        assertEquals(1, gateway.themesCalls)
        assertEquals(
            context.getString(R.string.tvErrors_offline),
            repository.state.value.catalogError
        )
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_retry))
            .performScrollTo()
            .assertIsDisplayed()

        viewModel.onHidden()
        viewModel.onVisible()
        composeRule.waitForIdle()
        assertEquals(1, gateway.themesCalls)

        composeRule.onNodeWithText(context.getString(R.string.tvCommon_retry)).performClick()
        composeRule.waitUntil(5_000) {
            gateway.themesCalls == 2 &&
                repository.state.value.catalog.map { it.id } == listOf("paper") &&
                repository.state.value.catalogError == null
        }
        composeRule.waitForIdle()
        assertEquals(2, gateway.themesCalls)
        composeRule.onNodeWithText("Paper").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `account switch resets scope and fences stale catalog response`() {
        val session = FakeTvSessionGateway(initialSession = testTvSession(userId = "user-1"))
        val gateway = FakeThemeGateway()
        val firstStarted = CompletableDeferred<Unit>()
        val firstGate = CompletableDeferred<List<ThemeSummaryResponse>>()
        gateway.bootHandler = {
            val user = session.sessionState.value?.userId ?: "signed-out"
            sampleThemePayload(sampleTheme(id = "boot-$user"), engineEnabled = true)
        }
        gateway.themesHandler = {
            if (gateway.themesCalls == 1) {
                firstStarted.complete(Unit)
                firstGate.await()
            } else {
                listOf(sampleThemeSummary("paper", "Paper"))
            }
        }
        val repository = createRepository(session, gateway)
        startRepository(repository)
        val viewModel = createViewModel(session, repository)
        setRouteContent(viewModel)

        composeRule.waitUntil(5_000) { firstStarted.isCompleted }
        assertEquals(1, gateway.themesCalls)

        session.sessionState.value = testTvSession(
            userId = "user-2",
            username = "sam",
            displayName = "Sam"
        )
        composeRule.waitUntil(5_000) {
            repository.state.value.resolvedThemeId == "boot-user-2" &&
                gateway.themesCalls == 2 &&
                repository.state.value.catalog.map { it.id } == listOf("paper") &&
                !repository.state.value.catalogLoading
        }
        firstGate.complete(listOf(sampleThemeSummary("stale", "Stale")))
        composeRule.waitForIdle()
        assertEquals(2, gateway.themesCalls)
        assertEquals(listOf("paper"), repository.state.value.catalog.map { it.id })
        assertNull(repository.state.value.catalogError)
    }

    @Test
    fun `each account scope loads an empty catalog once and resets on switch`() {
        val session = FakeTvSessionGateway(initialSession = testTvSession(userId = "user-1"))
        val gateway = FakeThemeGateway()
        gateway.bootHandler = {
            val user = session.sessionState.value?.userId ?: "signed-out"
            sampleThemePayload(sampleTheme(id = "boot-$user"), engineEnabled = true)
        }
        gateway.themesHandler = {
            check(gateway.themesCalls <= MAX_EMPTY_CATALOG_RESPONSES) {
                "bounded empty catalog guard exceeded"
            }
            emptyList()
        }
        val repository = createRepository(session, gateway)
        startRepository(repository)
        val viewModel = createViewModel(session, repository)
        setRouteContent(viewModel)

        composeRule.waitUntil(5_000) {
            gateway.themesCalls >= 1 && !repository.state.value.catalogLoading
        }
        composeRule.waitForIdle()
        assertEquals(1, gateway.themesCalls)
        assertNull(repository.state.value.catalogError)

        session.sessionState.value = testTvSession(
            userId = "user-2",
            username = "sam",
            displayName = "Sam"
        )
        composeRule.waitUntil(5_000) {
            repository.state.value.resolvedThemeId == "boot-user-2" &&
                gateway.themesCalls >= 2 &&
                !repository.state.value.catalogLoading
        }
        composeRule.waitForIdle()
        assertEquals(2, gateway.themesCalls)
        assertNull(repository.state.value.catalogError)

        session.sessionState.value = testTvSession(userId = "user-1")
        composeRule.waitUntil(5_000) {
            repository.state.value.resolvedThemeId == "boot-user-1" &&
                gateway.themesCalls >= 3 &&
                !repository.state.value.catalogLoading
        }
        composeRule.waitForIdle()
        assertEquals(3, gateway.themesCalls)
        assertNull(repository.state.value.catalogError)
    }

    private companion object {
        const val MAX_EMPTY_CATALOG_RESPONSES = 20
    }
}
