package blue.mariner.mariner.tv.theme

import blue.mariner.mariner.core.api.ThemeBootPayload
import blue.mariner.mariner.core.api.ThemeSummaryResponse
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.tv.account.TvAccountGateway
import blue.mariner.mariner.tv.session.SessionGateway

typealias TvThemeGateway = blue.mariner.mariner.core.session.theme.ThemeGateway

/**
 * Production TV theme gateway. Boot uses the authenticated client while signed
 * in and falls back to a scoped anonymous client for the remembered server
 * address while signed out; catalog and selection reuse the fenced TV account
 * gateway so selected profiles persist through the session store.
 */
class SessionTvThemeGateway(
    private val sessionGateway: SessionGateway,
    private val accountGateway: TvAccountGateway
) : TvThemeGateway {
    override suspend fun themeBoot(): ThemeBootPayload? =
        sessionGateway.themeBootClient()?.themeBoot()

    override suspend fun themes(): List<ThemeSummaryResponse> = accountGateway.themes()

    override suspend fun setTheme(themeId: String?): UserProfile = accountGateway.setTheme(themeId)
}
