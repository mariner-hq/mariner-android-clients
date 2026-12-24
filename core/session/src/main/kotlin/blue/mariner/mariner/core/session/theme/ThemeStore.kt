package blue.mariner.mariner.core.session.theme

import blue.mariner.mariner.core.api.ThemeSummaryResponse
import kotlinx.coroutines.flow.StateFlow

/** Immutable presentation state of the app-wide server theme runtime. */
data class ThemeState(
    val engineEnabled: Boolean = true,
    val bootSettled: Boolean = false,
    val bootLoading: Boolean = false,
    val resolvedThemeId: String? = null,
    val resolvedThemeName: String? = null,
    val catalog: List<ThemeSummaryResponse> = emptyList(),
    val catalogLoaded: Boolean = false,
    val catalogLoading: Boolean = false,
    val catalogError: String? = null,
    val selectingTheme: Boolean = false,
    val selectingThemeId: String? = null,
    val selectionError: String? = null,
    val authExpired: Boolean = false
)

/** App-facing theme runtime contract so the Account feature can be tested with fakes. */
interface ThemeStore {
    val state: StateFlow<ThemeState>

    fun start()

    suspend fun awaitReady()

    fun onForeground()

    fun onBackground()

    fun onRestoreCompleted(signedIn: Boolean)

    fun loadCatalog()

    fun retryCatalog()

    fun selectTheme(themeId: String?)

    fun reset()
}
