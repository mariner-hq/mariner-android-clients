package blue.mariner.mariner.tv.session

import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.session.DeviceSignInStatus
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionProfileFence
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.core.session.SessionStore
import blue.mariner.mariner.core.session.theme.ThemeSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** Profile changes and owner replacements can each leave the other flow unchanged. */
internal suspend fun SessionGateway.observeProfileAndOwner(
    update: (Session?, SessionSignOutFence?) -> Unit
) {
    session.combine(signOutFence) { profile, owner ->
        profile to owner
    }.collect { (profile, owner) ->
        if (owner == currentSignOutFence() && profile == session.value) update(profile, owner)
    }
}

internal suspend fun SessionGateway.expireSession(fence: SessionSignOutFence) {
    try {
        handleUnauthorized(fence)
    } catch (_: SessionStorageException) {
        // The session gateway has already exposed the expiry notice.
    }
}

/** Identifies the signed-in account so TV screens and gateways can fence stale work. */
data class TvAccountIdentity(val serverUrl: String, val userId: String, val username: String) {
    companion object {
        fun from(session: Session): TvAccountIdentity = TvAccountIdentity(
            serverUrl = session.serverUrl,
            userId = session.userId,
            username = session.username
        )
    }
}

/** The private attempt stays captured by the poll operation, outside UI state. */
class TvDeviceChallenge(
    val userCode: String,
    val verificationUrl: String,
    val expiresInSeconds: Long,
    val intervalSeconds: Long,
    val poll: suspend () -> DeviceSignInStatus
)

/** App-facing view of the core session store, so TV screens can be tested with fakes. */
interface SessionGateway : ThemeSession {
    override val session: StateFlow<Session?>

    // Let simple TV gateways recheck client identity on each session update.
    override val signOutFence: Flow<SessionSignOutFence?>
        get() = session.map { currentSignOutFence() }

    val notice: StateFlow<SessionNotice?>

    fun authenticatedClient(): MarinerApiClient?

    /**
     * Client for optional-auth boot requests: authenticated while signed in,
     * or a scoped anonymous client for the remembered server when signed out.
     */
    suspend fun themeBootClient(): MarinerApiClient? = authenticatedClient()

    suspend fun restore()

    /**
     * Validates the active session through `GET /api/v1/auth/me` before an
     * optional-auth boot that must not apply anonymous data to an account.
     * Test fakes default to a no-op; the production store performs the call.
     */
    override suspend fun validateSession() {}

    suspend fun signIn(serverAddress: String, username: String, password: String)

    suspend fun startDeviceSignIn(serverAddress: String): TvDeviceChallenge

    suspend fun signOut()

    override suspend fun handleUnauthorized()

    suspend fun applyProfile(profile: UserProfile, fence: SessionProfileFence): Boolean = false

    suspend fun applyProfile(profile: UserProfile, expectedProfileId: String): Boolean =
        applyProfile(profile, SessionProfileFence("", "", expectedProfileId))

    fun clearNotice() {}
}

/** Production TV session gateway delegating every call to the core session store. */
class SessionStoreGateway(private val store: SessionStore) : SessionGateway {
    override val session: StateFlow<Session?> = store.session
    override val signOutFence: Flow<SessionSignOutFence?> = store.signOutFence

    override fun currentSignOutFence(): SessionSignOutFence? = store.currentSignOutFence()

    override val notice: StateFlow<SessionNotice?> = store.notice

    override fun authenticatedClient(): MarinerApiClient? = store.authenticatedClient()

    override suspend fun themeBootClient(): MarinerApiClient? = store.themeBootClient()

    override suspend fun restore() {
        store.restore()
    }

    override suspend fun validateSession() {
        store.validateSession()
    }

    override suspend fun signIn(serverAddress: String, username: String, password: String) {
        store.signIn(serverAddress, username, password)
    }

    override suspend fun startDeviceSignIn(serverAddress: String): TvDeviceChallenge {
        val attempt = store.startDeviceSignIn(serverAddress)
        return TvDeviceChallenge(
            attempt.userCode,
            attempt.verificationUrl,
            attempt.expiresInSeconds,
            attempt.intervalSeconds
        ) { store.pollDeviceSignIn(attempt) }
    }

    override suspend fun signOut() {
        store.signOut()
    }

    override suspend fun handleUnauthorized() {
        store.handleUnauthorized()
    }

    override suspend fun handleUnauthorized(fence: SessionSignOutFence): Boolean =
        store.handleUnauthorized(fence)

    override suspend fun applyProfile(profile: UserProfile, expectedProfileId: String): Boolean =
        store.applyProfile(profile, expectedProfileId)

    override suspend fun applyProfile(profile: UserProfile, fence: SessionProfileFence): Boolean =
        store.applyProfile(profile, fence)

    override fun clearNotice() {
        store.clearNotice()
    }
}
