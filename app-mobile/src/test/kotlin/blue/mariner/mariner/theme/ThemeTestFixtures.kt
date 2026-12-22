package blue.mariner.mariner.theme

import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.api.ThemeBootPayload
import blue.mariner.mariner.core.api.ThemeSummaryResponse
import blue.mariner.mariner.core.api.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

internal fun sampleTheme(
    id: String = "mariner-light",
    name: String = "Mariner Light",
    scheme: String = "light",
    background: String = "#f8fafc",
    accent: String = "#115e59",
    showRatingText: Boolean = true
): ResolvedTheme = ResolvedTheme(
    id = id,
    name = name,
    tokens = mapOf(
        "color-scheme" to scheme,
        "background" to background,
        "on-surface" to if (scheme == "light") "#0f172a" else "#e5e2e3",
        "primary" to accent,
        "accent-sea-glass" to accent
    ),
    capabilities = blue.mariner.mariner.core.api.ThemeCapabilities(
        showRatingText = showRatingText
    )
)

internal fun sampleThemePayload(
    theme: ResolvedTheme = sampleTheme(),
    engineEnabled: Boolean = true
): ThemeBootPayload = ThemeBootPayload(theme = theme, engineEnabled = engineEnabled)

internal fun sampleThemeSummary(
    id: String,
    name: String = id.replaceFirstChar(Char::uppercaseChar),
    description: String? = null
): ThemeSummaryResponse = ThemeSummaryResponse(
    id = id,
    name = name,
    description = description,
    source = "upload",
    active = false
)

internal class FakeThemeGateway : ThemeGateway {
    var bootHandler: suspend () -> ThemeBootPayload? = { sampleThemePayload() }
    var themesHandler: suspend () -> List<ThemeSummaryResponse> = { emptyList() }
    var setThemeHandler: suspend (String?) -> UserProfile = { themeId ->
        UserProfile(
            id = "profile-1",
            displayName = "Alex",
            kind = "standard",
            themeId = themeId
        )
    }
    var bootCalls = 0
    var themesCalls = 0
    val setThemeCalls = mutableListOf<String?>()

    override suspend fun themeBoot(): ThemeBootPayload? {
        bootCalls += 1
        return bootHandler()
    }

    override suspend fun themes(): List<ThemeSummaryResponse> {
        themesCalls += 1
        return themesHandler()
    }

    override suspend fun setTheme(themeId: String?): UserProfile {
        setThemeCalls += themeId
        return setThemeHandler(themeId)
    }
}

internal suspend fun awaitThemeCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
    withContext(Dispatchers.Default) {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                delay(10L)
            }
        }
    }
}

class ThemeTestFixturesSmokeTest {
    @Test
    fun `fixture payload exposes requested theme`() {
        assertEquals("paper", sampleTheme(id = "paper").id)
    }
}
