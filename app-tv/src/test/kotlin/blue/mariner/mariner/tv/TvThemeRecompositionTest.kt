package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.session.InMemoryThemeCachePreferences
import blue.mariner.mariner.core.testing.FakeThemeGateway
import blue.mariner.mariner.core.testing.sampleTheme
import blue.mariner.mariner.core.testing.sampleThemePayload
import blue.mariner.mariner.core.testing.sampleThemeSummary
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.theme.TvThemeRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvThemeRecompositionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After
    fun tearDown() {
        scope.cancel()
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `boot applies light dark and custom tokens to palette and material theme`() {
        var background = Color.Unspecified
        var schemeBackground = Color.Unspecified
        var schemePrimary = Color.Unspecified
        composeRule.setContent {
            MarinerTheme {
                background = MarinerPalette.Background
                schemeBackground = MaterialTheme.colorScheme.background
                schemePrimary = MaterialTheme.colorScheme.primary
                Text("theme probe")
            }
        }
        composeRule.waitForIdle()
        assertEquals(Color(0xFF131314), background)

        val gateway = FakeThemeGateway()
        val session = FakeTvSessionGateway(initialSession = testTvSession(userId = "user-1"))
        val repository = TvThemeRepository(
            themeGateway = gateway,
            sessionGateway = session,
            errorMessages = TvErrorMessages(context),
            cachePreferences = InMemoryThemeCachePreferences(),
            scope = scope
        )
        gateway.bootHandler = {
            sampleThemePayload(
                sampleTheme(
                    id = "custom-dark",
                    scheme = "dark",
                    background = "#112233",
                    accent = "#00aabb"
                )
            )
        }
        repository.start()
        runBlocking { repository.awaitReady() }
        repository.onRestoreCompleted(signedIn = true)
        composeRule.waitUntil(5_000) { repository.state.value.bootSettled }
        composeRule.waitForIdle()
        assertEquals(Color(0xFF112233), background)
        assertEquals(Color(0xFF112233), schemeBackground)
        assertEquals(Color(0xFF00AABB), schemePrimary)

        gateway.bootHandler = {
            sampleThemePayload(
                sampleTheme(
                    id = "mariner-light",
                    scheme = "light",
                    background = "#f8fafc",
                    accent = "#115e59"
                )
            )
        }
        gateway.themesHandler = { listOf(sampleThemeSummary("paper")) }
        session.sessionState.value = testTvSession(userId = "user-2")
        composeRule.waitUntil(5_000) { repository.state.value.resolvedThemeId == "mariner-light" }
        composeRule.waitForIdle()
        assertEquals(Color(0xFFF8FAFC), background)
        assertEquals(Color(0xFFF8FAFC), schemeBackground)
        assertEquals(Color(0xFF115E59), schemePrimary)

        gateway.bootHandler = {
            sampleThemePayload(
                sampleTheme(
                    id = "paper",
                    scheme = "light",
                    background = "#faf7f2",
                    accent = "#b45309"
                )
            )
        }
        session.sessionState.value = testTvSession(userId = "user-3")
        composeRule.waitUntil(5_000) {
            MarinerThemeRuntime.current.tokenValue("background") == "#faf7f2"
        }
        composeRule.waitForIdle()
        assertEquals(Color(0xFFFAF7F2), background)
        assertEquals(Color(0xFFFAF7F2), schemeBackground)
        assertEquals(Color(0xFFB45309), schemePrimary)
    }
}
