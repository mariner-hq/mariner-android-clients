package blue.mariner.mariner.core.session.theme

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ThemeBootPayload
import blue.mariner.mariner.core.api.ThemeSummaryResponse
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.session.Session
import kotlinx.coroutines.flow.StateFlow

/** Theme boundary over the optional-auth boot script and authenticated profile theme APIs. */
interface ThemeGateway {
    /** Returns the resolved boot payload, or null when no server is known. */
    suspend fun themeBoot(): ThemeBootPayload?

    suspend fun themes(): List<ThemeSummaryResponse>

    suspend fun setTheme(themeId: String?): UserProfile
}

interface ThemeSession {
    val session: StateFlow<Session?>
    suspend fun validateSession()
    suspend fun handleUnauthorized()
}

interface ThemeMessages {
    fun themeCatalogMessage(error: MarinerError): String
    fun themeCatalogFallbackMessage(): String
    fun themeSelectionMessage(error: MarinerError): String
    fun themeSelectionFallbackMessage(): String
}
