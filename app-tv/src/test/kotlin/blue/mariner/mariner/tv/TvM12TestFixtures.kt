package blue.mariner.mariner.tv

import android.graphics.Bitmap
import android.graphics.Color
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.api.ThemeBootPayload
import blue.mariner.mariner.core.api.ThemeCapabilities
import blue.mariner.mariner.core.api.ThemeSummaryResponse
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.tv.account.TvAccountGateway
import blue.mariner.mariner.tv.theme.TvThemeGateway
import blue.mariner.mariner.tv.theme.TvThemeState
import blue.mariner.mariner.tv.theme.TvThemeStore
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Test

internal fun sampleTvTheme(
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
    capabilities = ThemeCapabilities(showRatingText = showRatingText)
)

internal fun sampleTvThemePayload(
    theme: ResolvedTheme = sampleTvTheme(),
    engineEnabled: Boolean = true
): ThemeBootPayload = ThemeBootPayload(theme = theme, engineEnabled = engineEnabled)

internal fun sampleTvThemeSummary(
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

internal fun sampleTvProfile(
    id: String = "profile-1",
    displayName: String = "Alex",
    kind: String = "standard",
    avatarKey: String? = null,
    maxContentRating: String? = null,
    themeId: String? = null
): UserProfile = UserProfile(
    id = id,
    displayName = displayName,
    kind = kind,
    avatarKey = avatarKey,
    maxContentRating = maxContentRating,
    themeId = themeId
)

internal class FakeTvThemeGateway : TvThemeGateway {
    var bootHandler: suspend () -> ThemeBootPayload? = { sampleTvThemePayload() }
    var themesHandler: suspend () -> List<ThemeSummaryResponse> = { emptyList() }
    var setThemeHandler: suspend (String?) -> UserProfile = { themeId ->
        sampleTvProfile(themeId = themeId)
    }
    var bootCalls = 0
    var themesCalls = 0
    val setThemeCalls = CopyOnWriteArrayList<String?>()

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

internal class FakeTvThemeStore(initial: TvThemeState = TvThemeState()) : TvThemeStore {
    val stateFlow = MutableStateFlow(initial)
    override val state: StateFlow<TvThemeState> = stateFlow
    var startCalls = 0
    var foregroundCalls = 0
    var backgroundCalls = 0
    val restoreCalls = CopyOnWriteArrayList<Boolean>()
    var loadCatalogCalls = 0
    var retryCatalogCalls = 0
    val selectedThemes = CopyOnWriteArrayList<String?>()
    var resetCalls = 0

    override fun start() {
        startCalls += 1
    }

    override suspend fun awaitReady() = Unit

    override fun onForeground() {
        foregroundCalls += 1
    }

    override fun onBackground() {
        backgroundCalls += 1
    }

    override fun onRestoreCompleted(signedIn: Boolean) {
        restoreCalls += signedIn
    }

    override fun loadCatalog() {
        loadCatalogCalls += 1
    }

    override fun retryCatalog() {
        retryCatalogCalls += 1
    }

    override fun selectTheme(themeId: String?) {
        selectedThemes += themeId
    }

    override fun reset() {
        resetCalls += 1
    }

    fun publish(state: TvThemeState) {
        stateFlow.value = state
    }
}

internal class FakeTvAccountGateway : TvAccountGateway {
    val profileCalls = CopyOnWriteArrayList<Pair<String, String?>>()
    var themesHandler: suspend () -> List<ThemeSummaryResponse> = { emptyList() }
    var setThemeHandler: suspend (String?) -> UserProfile = { themeId ->
        sampleTvProfile(themeId = themeId)
    }
    var profileHandler: suspend (String, String?) -> UserProfile = { name, avatar ->
        sampleTvProfile(displayName = name, avatarKey = avatar)
    }
    var setThemeCalls = CopyOnWriteArrayList<String?>()
    var themesCalls = 0

    override suspend fun updateProfile(displayName: String, avatarKey: String?): UserProfile {
        profileCalls += displayName to avatarKey
        return profileHandler(displayName, avatarKey)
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

internal fun testTvPngBytes(width: Int = 16, height: Int = 16): ByteArray {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(Color.RED)
    val output = ByteArrayOutputStream()
    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
    return output.toByteArray()
}

class TvM12FixturesSmokeTest {
    @Test
    fun `fixture payload exposes requested theme and profile`() {
        assertEquals("paper", sampleTvTheme(id = "paper").id)
        assertEquals("paper", sampleTvProfile(themeId = "paper").themeId)
        assertEquals("https://media.example.com", testTvSession().serverUrl)
    }
}
