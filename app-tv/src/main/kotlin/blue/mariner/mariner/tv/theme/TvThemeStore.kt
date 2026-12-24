package blue.mariner.mariner.tv.theme

import blue.mariner.mariner.core.api.ThemeSummaryResponse
import kotlinx.coroutines.flow.StateFlow

/** Immutable presentation state of the TV server theme runtime. */
data class TvThemeState(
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

/** TV-facing theme runtime contract so account UI and tests can use fakes. */
interface TvThemeStore {
    val state: StateFlow<TvThemeState>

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
