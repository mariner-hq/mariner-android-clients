package blue.mariner.mariner.account

import blue.mariner.mariner.core.api.ChangePasswordResponse
import blue.mariner.mariner.core.api.DeviceResponse
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PreferenceAppliedResponse
import blue.mariner.mariner.core.api.PreferencesResponse
import blue.mariner.mariner.core.api.SessionResponse
import blue.mariner.mariner.core.api.ThemeSummaryResponse
import blue.mariner.mariner.core.api.User
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.api.UserStatsResponse
import blue.mariner.mariner.core.session.SessionProfileFence
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement

/**
 * Production account gateway over the live authenticated API client. Every
 * call captures the active account and rejects a late result after sign-out
 * or an account switch. Profile updates are applied to the persisted session
 * only after the server confirms and only when the captured profile still
 * belongs to the active account.
 *
 * `changePassword` resolves a 401 by probing `GET /api/v1/auth/me`: a valid
 * session yields `MarinerError.Server(401)` (wrong current password) and an
 * invalid session yields `MarinerError.Unauthorized`, so the screen can keep
 * a wrong password as a form error without signing the viewer out.
 */
class SessionAccountGateway(private val sessionGateway: SessionGateway) : AccountGateway {
    override suspend fun decideDevice(viewer: SessionSignOutFence, code: String, approve: Boolean) =
        confirmed(viewer) { it.decideDevice(code, viewer.userId, approve) }

    override suspend fun logoutEverywhere(viewer: SessionSignOutFence) =
        confirmed(viewer) { it.logoutEverywhere(viewer.userId) }

    private suspend fun confirmed(
        viewer: SessionSignOutFence,
        send: suspend (MarinerApiClient) -> Unit
    ) {
        val client = sessionGateway.authenticatedClient()
        if (client == null || viewer != sessionGateway.currentSignOutFence()) {
            throw MarinerError.Unauthorized()
        }
        send(client)
        if (viewer != sessionGateway.currentSignOutFence()) throw MarinerError.Unauthorized()
    }

    override suspend fun updateProfile(displayName: String, avatarKey: String?): UserProfile {
        val context = requestContext()
        val profile = call(context) { it.client.updateProfile(displayName, avatarKey) }
        ensureCurrentAccount(context)
        if (!sessionGateway.applyProfile(profile, context.fence)) {
            throw MarinerError.Unauthorized()
        }
        return profile
    }

    override suspend fun themes(): List<ThemeSummaryResponse> = fenced { it.themes() }

    override suspend fun setTheme(themeId: String?): UserProfile {
        val context = requestContext()
        val profile = call(context) { it.client.setTheme(themeId) }
        ensureCurrentAccount(context)
        if (!sessionGateway.applyProfile(profile, context.fence)) {
            throw MarinerError.Unauthorized()
        }
        return profile
    }

    override suspend fun changePassword(
        currentPassword: String,
        newPassword: String
    ): ChangePasswordResponse = fenced { client ->
        client.changePassword(currentPassword, newPassword)
    }

    override suspend fun preferences(): PreferencesResponse = fenced { it.preferences() }

    override suspend fun setPreference(key: String, value: JsonElement): PreferenceAppliedResponse =
        fenced { it.setPreference(key, value) }

    override suspend fun resetPreference(key: String): PreferenceAppliedResponse =
        fenced { it.resetPreference(key) }

    override suspend fun ownDevices(): List<DeviceResponse> = fenced { it.ownDevices() }

    override suspend fun renameOwnDevice(id: String, name: String?) = fenced {
        it.renameOwnDevice(id, name)
    }

    override suspend fun mergeOwnDevice(id: String, targetId: String) = fenced {
        it.mergeOwnDevice(id, targetId)
    }

    override suspend fun revokeOwnDevice(id: String) = fenced { it.revokeOwnDevice(id) }

    override suspend fun ownSessions(): List<SessionResponse> = fenced { it.ownSessions() }

    override suspend fun revokeOwnSession(id: String) = fenced { it.revokeOwnSession(id) }

    override suspend fun ownStats(): UserStatsResponse = fenced { it.ownStats() }

    override suspend fun me(): User {
        val context = requestContext()
        val user = call(context) { it.client.me() }
        ensureCurrentAccount(context)
        if (!sessionGateway.applyProfile(user.profile, context.fence)) {
            throw MarinerError.Unauthorized()
        }
        return user
    }

    private suspend fun <T> fenced(block: suspend (MarinerApiClient) -> T): T {
        val context = requestContext()
        val result = call(context) { request -> block(request.client) }
        ensureCurrentAccount(context)
        return result
    }

    private suspend fun <T> call(context: RequestContext, block: suspend (RequestContext) -> T): T =
        try {
            block(context)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            throw error
        } catch (error: SerializationException) {
            throw MarinerError.Decoding(error)
        } catch (error: IllegalArgumentException) {
            throw MarinerError.Decoding(error)
        }

    private fun requestContext(): RequestContext {
        val session = sessionGateway.session.value ?: throw MarinerError.Unauthorized()
        val client = sessionGateway.authenticatedClient() ?: throw MarinerError.Unauthorized()
        return RequestContext(
            account = AccountIdentity.from(session),
            fence = SessionProfileFence.from(session),
            client = client
        )
    }

    private fun ensureCurrentAccount(context: RequestContext) {
        val current = sessionGateway.session.value?.let(AccountIdentity::from)
        if (current != context.account) throw MarinerError.Unauthorized()
    }

    private data class RequestContext(
        val account: AccountIdentity,
        val fence: SessionProfileFence,
        val client: MarinerApiClient
    )
}
