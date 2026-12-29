package blue.mariner.mariner.core.session.theme

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ThemeBootPayload
import blue.mariner.mariner.core.api.ThemeSummaryResponse
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionSignOutFence
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Theme boundary over the optional-auth boot script and authenticated profile theme APIs. */
interface ThemeGateway {
    /** Returns the resolved boot payload, or null when no server is known. */
    suspend fun themeBoot(): ThemeBootPayload?

    suspend fun themes(): List<ThemeSummaryResponse>

    suspend fun setTheme(themeId: String?): UserProfile
}

interface ThemeSession {
    val session: StateFlow<Session?>

    /** Account-only fallback for simple gateways. Store adapters expose live generations. */
    val signOutFence: Flow<SessionSignOutFence?>
        get() = session.map { currentSignOutFence() }.distinctUntilChanged()

    fun currentSignOutFence(): SessionSignOutFence? =
        session.value?.let { SessionSignOutFence.from(it, generation = 0L) }

    suspend fun validateSession()
    suspend fun handleUnauthorized()

    /** Store adapters compare the original request fence under the mutation lock. */
    suspend fun handleUnauthorized(fence: SessionSignOutFence): Boolean {
        if (currentSignOutFence() != fence) return false
        handleUnauthorized()
        return true
    }
}

interface ThemeMessages {
    fun themeCatalogMessage(error: MarinerError): String
    fun themeCatalogFallbackMessage(): String
    fun themeSelectionMessage(error: MarinerError): String
    fun themeSelectionFallbackMessage(): String
}
