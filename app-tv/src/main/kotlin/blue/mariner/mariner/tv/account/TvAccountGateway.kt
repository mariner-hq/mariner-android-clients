package blue.mariner.mariner.tv.account

import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ThemeSummaryResponse
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.session.SessionProfileFence
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.TvAccountIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException

/** App-facing TV account appearance operations over the authenticated API boundary. */
interface TvAccountGateway {
    suspend fun updateProfile(displayName: String, avatarKey: String?): UserProfile

    suspend fun themes(): List<ThemeSummaryResponse>

    suspend fun setTheme(themeId: String?): UserProfile
}

/**
 * Production TV account gateway over the live authenticated client. Every call
 * captures the active account and rejects a late result after sign-out or an
 * account switch. Profile and theme changes are persisted through
 * [SessionGateway.applyProfile] only after the server confirms and only when the
 * captured profile still belongs to the active account.
 */
class SessionTvAccountGateway(private val sessionGateway: SessionGateway) : TvAccountGateway {
    override suspend fun updateProfile(displayName: String, avatarKey: String?): UserProfile {
        val context = requestContext()
        val profile = call { context.client.updateProfile(displayName, avatarKey) }
        ensureCurrentAccount(context)
        if (!sessionGateway.applyProfile(profile, context.fence)) {
            throw MarinerError.Unauthorized()
        }
        return profile
    }

    override suspend fun themes(): List<ThemeSummaryResponse> = fenced { it.themes() }

    override suspend fun setTheme(themeId: String?): UserProfile {
        val context = requestContext()
        val profile = call { context.client.setTheme(themeId) }
        ensureCurrentAccount(context)
        if (!sessionGateway.applyProfile(profile, context.fence)) {
            throw MarinerError.Unauthorized()
        }
        return profile
    }

    private suspend fun <T> fenced(block: suspend (MarinerApiClient) -> T): T {
        val context = requestContext()
        val result = call { block(context.client) }
        ensureCurrentAccount(context)
        return result
    }

    private suspend fun <T> call(block: suspend () -> T): T = try {
        block()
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
            account = TvAccountIdentity.from(session),
            fence = SessionProfileFence.from(session),
            client = client
        )
    }

    private fun ensureCurrentAccount(context: RequestContext) {
        val current = sessionGateway.session.value?.let(TvAccountIdentity::from)
        if (current != context.account) throw MarinerError.Unauthorized()
    }

    private data class RequestContext(
        val account: TvAccountIdentity,
        val fence: SessionProfileFence,
        val client: MarinerApiClient
    )
}
