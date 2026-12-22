package blue.mariner.mariner.session

import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.UserProfile
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.core.session.SessionProfileFence
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionStore
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** App-facing view of the core session store, so screens can be tested with fakes. */
interface SessionGateway {
    val session: StateFlow<Session?>

    /**
     * Nonsecret fence of the active session generation. Test fakes default to
     * one identity fence derived from [session]; production uses the store's
     * generation-aware flow.
     */
    val signOutFence: StateFlow<SessionSignOutFence?>
        get() = SessionGatewayFenceFlow(session)

    val notice: StateFlow<SessionNotice?>

    fun authenticatedClient(): MarinerApiClient?

    /**
     * Optional-auth client for theme boot: authenticated when signed in,
     * otherwise anonymous for the remembered server address.
     */
    suspend fun themeBootClient(): MarinerApiClient? = authenticatedClient()

    suspend fun restore()

    /**
     * Validates the active session through `GET /api/v1/auth/me` before an
     * optional-auth boot that must not apply anonymous data to an account.
     * Test fakes default to a no-op; the production store performs the call.
     */
    suspend fun validateSession() {}

    suspend fun signIn(serverAddress: String, username: String, password: String)

    suspend fun signOut()

    /**
     * Signs out only when [fence] still matches the active session generation.
     * Returns false without clearing local state or logging out when stale.
     */
    suspend fun signOut(fence: SessionSignOutFence): Boolean {
        if (signOutFence.value != fence) return false
        signOut()
        return true
    }

    suspend fun handleUnauthorized()

    /**
     * Applies a server-confirmed profile update to the active session when
     * [expectedProfileId] still matches. Returns false for stale or switched
     * accounts without changing persisted state.
     */
    suspend fun applyProfile(profile: UserProfile, expectedProfileId: String): Boolean

    /**
     * Same as [applyProfile] with server/account/profile fencing, so a late
     * response after an account or server switch is rejected atomically.
     */
    suspend fun applyProfile(profile: UserProfile, fence: SessionProfileFence): Boolean =
        applyProfile(profile, fence.profileId)

    /** Clears an acknowledged session notice. */
    fun clearNotice() {}
}

/** Production gateway delegating every call to the core session store. */
class SessionStoreGateway(private val store: SessionStore) : SessionGateway {
    override val session: StateFlow<Session?> = store.session

    override val signOutFence: StateFlow<SessionSignOutFence?> = store.signOutFence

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

    override suspend fun signOut() {
        store.signOut()
    }

    override suspend fun signOut(fence: SessionSignOutFence): Boolean = store.signOut(fence)

    override suspend fun handleUnauthorized() {
        store.handleUnauthorized()
    }

    override suspend fun applyProfile(profile: UserProfile, expectedProfileId: String): Boolean =
        store.applyProfile(profile, expectedProfileId)

    override suspend fun applyProfile(profile: UserProfile, fence: SessionProfileFence): Boolean =
        store.applyProfile(profile, fence)

    override fun clearNotice() {
        store.clearNotice()
    }
}

@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private class SessionGatewayFenceFlow(private val sessions: StateFlow<Session?>) :
    StateFlow<SessionSignOutFence?> {
    override val value: SessionSignOutFence?
        get() = sessions.value?.let { SessionSignOutFence.from(it, DEFAULT_GENERATION) }

    override val replayCache: List<SessionSignOutFence?>
        get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<SessionSignOutFence?>): Nothing {
        sessions
            .map { it?.let { session -> SessionSignOutFence.from(session, DEFAULT_GENERATION) } }
            .distinctUntilChanged()
            .collect(collector)
        error("StateFlow collection completed")
    }

    private companion object {
        const val DEFAULT_GENERATION = 0L
    }
}
