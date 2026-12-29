package blue.mariner.mariner.core.session.theme

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.api.ThemeBootPayload
import blue.mariner.mariner.core.api.ThemeSummaryResponse
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.session.InMemoryThemeCachePreferences
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionSignOutFence
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeCoordinatorTest :
    ThemeSession,
    ThemeGateway,
    ThemeMessages {
    private val first =
        Session("https://media.example.com", "token", userId = "1", username = "alex")
    override val session = MutableStateFlow<Session?>(first)
    override val signOutFence = MutableStateFlow(SessionSignOutFence.from(first, 1))
    override fun currentSignOutFence() = signOutFence.value

    private val cache = InMemoryThemeCachePreferences()
    private val calls = mutableListOf<String>()
    private val dispatched = mutableListOf<SessionSignOutFence>()
    private val release = CompletableDeferred<Unit>()
    private var unauthorized: String? = null
    private var replaceDuringValidation = false

    override suspend fun handleUnauthorized() = error("Missing original request fence")

    override suspend fun handleUnauthorized(fence: SessionSignOutFence): Boolean {
        dispatched += fence
        withContext(NonCancellable) { release.await() }
        return currentSignOutFence() == fence
    }

    private fun record(step: String) {
        calls += step
        if (step == unauthorized) throw MarinerError.Unauthorized()
    }

    override suspend fun validateSession() {
        record("validate")
        if (replaceDuringValidation) {
            replaceDuringValidation = false
            replace()
            throw MarinerError.Unauthorized()
        }
    }
    override suspend fun themeBoot(): ThemeBootPayload {
        record("boot")
        val theme = ResolvedTheme(id = "paper", name = "Paper", tokens = emptyMap())
        return ThemeBootPayload(theme, true)
    }

    override suspend fun themes(): List<ThemeSummaryResponse> {
        record("catalog")
        return emptyList()
    }

    override suspend fun setTheme(themeId: String?): UserProfile {
        record("select")
        return UserProfile("profile", "Alex", "standard")
    }

    override fun themeCatalogMessage(error: MarinerError) = error("Unexpected catalog error")
    override fun themeCatalogFallbackMessage() = error("Unexpected catalog failure")
    override fun themeSelectionMessage(error: MarinerError) = error("Unexpected selection error")
    override fun themeSelectionFallbackMessage() = error("Unexpected selection failure")

    private fun TestScope.startTheme(): ThemeCoordinator {
        val coordinator = ThemeCoordinator(
            this@ThemeCoordinatorTest,
            this@ThemeCoordinatorTest,
            this@ThemeCoordinatorTest,
            cache,
            {},
            {},
            backgroundScope
        )
        coordinator.start()
        testScheduler.runCurrent()
        coordinator.onRestoreCompleted(signedIn = true)
        return coordinator
    }

    private fun replace() {
        signOutFence.value = signOutFence.value.copy(generation = signOutFence.value.generation + 1)
    }

    @Test
    fun `replacement before queued boot skips validation for old owner`() = runTest {
        val theme = startTheme()
        replace()
        testScheduler.runCurrent()
        assertEquals(listOf("validate", "boot"), calls)
        assertTrue(theme.state.value.bootSettled)
        unauthorized = "catalog"
        theme.loadCatalog()
        release.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(listOf(currentSignOutFence()), dispatched)
    }

    @Test
    fun `validation 401 before generation collector runs cannot expire replacement`() = runTest {
        replaceDuringValidation = true
        release.complete(Unit)
        val theme = startTheme()
        testScheduler.runCurrent()
        assertTrue(dispatched.isEmpty())
        assertEquals(listOf("validate", "validate", "boot"), calls)
        assertFalse(theme.state.value.authExpired)
        assertTrue(theme.state.value.bootSettled)
    }

    @Test
    fun `queued catalog and selection never run with replacement credentials`() = runTest {
        val theme = startTheme()
        testScheduler.runCurrent()
        theme.loadCatalog()
        theme.selectTheme(null)
        replace()
        testScheduler.runCurrent()
        assertEquals(listOf("validate", "boot", "validate", "boot"), calls)
        assertFalse(theme.state.value.catalogLoading)
        assertFalse(theme.state.value.selectingTheme)
    }

    @Test
    fun `profile edit retains cache and replacement clears pending selection expiry`() = runTest {
        val theme = startTheme()
        testScheduler.runCurrent()
        session.value = first.copy(displayName = "Updated", themeId = "paper")
        testScheduler.runCurrent()
        assertEquals(listOf("validate", "boot"), calls)
        val original = currentSignOutFence()
        unauthorized = "select"
        theme.selectTheme(null)
        testScheduler.runCurrent()
        assertEquals(listOf(original), dispatched)
        assertTrue(theme.state.value.authExpired)
        unauthorized = null
        replace()
        release.complete(Unit)
        testScheduler.runCurrent()
        assertFalse(theme.state.value.authExpired)
        assertTrue(theme.state.value.bootSettled)
        assertEquals("paper", cache.stored?.theme?.id)
        assertEquals(listOf("validate", "boot", "select", "validate", "boot"), calls)
    }
}
