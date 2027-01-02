package blue.mariner.mariner.account

import blue.mariner.mariner.core.api.ChangePasswordResponse
import blue.mariner.mariner.core.api.DeviceResponse
import blue.mariner.mariner.core.api.PreferenceAppliedResponse
import blue.mariner.mariner.core.api.PreferencesResponse
import blue.mariner.mariner.core.api.SessionResponse
import blue.mariner.mariner.core.api.ThemeSummaryResponse
import blue.mariner.mariner.core.api.User
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.api.UserStatsResponse
import blue.mariner.mariner.core.session.SessionSignOutFence
import kotlinx.serialization.json.JsonElement

/** App-facing account operations over the authenticated API boundary. */
interface AccountGateway {
    suspend fun decideDevice(viewer: SessionSignOutFence, code: String, approve: Boolean)

    suspend fun logoutEverywhere(viewer: SessionSignOutFence)

    suspend fun updateProfile(displayName: String, avatarKey: String?): UserProfile

    /** Fetches the authenticated server theme catalog. */
    suspend fun themes(): List<ThemeSummaryResponse>

    /** Saves or clears the profile theme override and applies the updated profile. */
    suspend fun setTheme(themeId: String?): UserProfile

    suspend fun changePassword(currentPassword: String, newPassword: String): ChangePasswordResponse

    suspend fun preferences(): PreferencesResponse

    suspend fun setPreference(key: String, value: JsonElement): PreferenceAppliedResponse

    suspend fun resetPreference(key: String): PreferenceAppliedResponse

    suspend fun ownDevices(): List<DeviceResponse>

    suspend fun renameOwnDevice(id: String, name: String?)

    suspend fun mergeOwnDevice(id: String, targetId: String)

    suspend fun revokeOwnDevice(id: String)

    suspend fun ownSessions(): List<SessionResponse>

    suspend fun revokeOwnSession(id: String)

    suspend fun ownStats(): UserStatsResponse

    /** Fresh `GET /api/v1/auth/me`; applies the fresh profile to the active session. */
    suspend fun me(): User
}
