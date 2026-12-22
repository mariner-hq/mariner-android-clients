package blue.mariner.mariner.core.session

import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ServerAddress
import blue.mariner.mariner.core.api.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Owns the active session and supplies credentials to the API boundary. */
class SessionStore(
    private val persistence: SessionPersistence,
    private val serverAddressPreferences: ServerAddressPreferences,
    private val apiClientFactory: MarinerApiClientFactory = MarinerApiClientFactory.Default
) : AuthCredentialsProvider {
    private val mutation = Mutex()
    private val state = MutableStateFlow<Session?>(null)
    private val noticeState = MutableStateFlow<SessionNotice?>(null)
    private var generation: Long = 0L

    @Volatile
    private var activeClient: MarinerApiClient? = null

    @Volatile
    private var activeIdentity: Long? = null

    /** The active session, or null while signed out. */
    val session: StateFlow<Session?> = state.asStateFlow()

    /** A typed notice for expiry or storage failures, or null when absent. */
    val notice: StateFlow<SessionNotice?> = noticeState.asStateFlow()

    override fun current(): AuthCredentials? {
        val active = state.value ?: return null
        return AuthCredentials(active.sessionToken, active.deviceToken)
    }

    /** The authenticated API client for the active session, if any. */
    fun authenticatedClient(): MarinerApiClient? = activeClient

    /**
     * Client for optional-auth theme boot requests: the live authenticated
     * client while signed in, otherwise a scoped anonymous client for the
     * remembered server address. Returns null when no server is known.
     */
    suspend fun themeBootClient(): MarinerApiClient? {
        val active = state.value
        if (active != null) return activeClient
        val remembered = serverAddressPreferences.restore() ?: return null
        return try {
            apiClientFactory.create(remembered, AuthCredentialsProvider { null })
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Loads the persisted session optimistically and validates it once with
     * `GET /api/v1/auth/me`. Only a 401 clears the session; transport and server
     * failures keep the cached session usable offline. Read or client-creation
     * failures leave the store signed out with a restore notice.
     */
    suspend fun restore() {
        val start = mutation.withLock {
            generation += 1
            val operation = generation
            val persisted = try {
                persistence.read()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                state.value = null
                activeClient = null
                activeIdentity = null
                noticeState.value = SessionNotice.SessionRestoreFailed
                return@withLock null
            }
            if (persisted == null) {
                state.value = null
                activeClient = null
                activeIdentity = null
                return@withLock null
            }
            val client = try {
                createClient(persisted, operation)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                state.value = null
                activeClient = null
                activeIdentity = null
                noticeState.value = SessionNotice.SessionRestoreFailed
                return@withLock null
            }
            state.value = persisted
            activeClient = client
            activeIdentity = operation
            RestoreStart(operation, persisted, client)
        } ?: return

        try {
            val refreshed = start.session.updatedWith(start.client.me())
            mutation.withLock {
                if (generation != start.operation) return@withLock
                state.value = refreshed
                activeClient = start.client
                activeIdentity = start.operation
                try {
                    persistence.write(refreshed)
                    noticeState.value = null
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    noticeState.value = SessionNotice.SessionRestoreFailed
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: MarinerError.Unauthorized) {
            mutation.withLock {
                if (generation != start.operation) return@withLock
                state.value = null
                activeClient = null
                activeIdentity = null
                noticeState.value = SessionNotice.SessionExpired
                clearPersistenceLocked()
            }
        } catch (_: MarinerError) {
            // Keep the cached session available while offline or on server errors.
        }
    }

    /**
     * Signs in with username and password, persists the session and exposes an
     * authenticated API client for Home. A failed persistence write clears any
     * previous account instead of leaving a partial session.
     */
    suspend fun signIn(serverAddress: String, username: String, password: String) {
        val normalized = ServerAddress.normalize(serverAddress)
            ?: throw MarinerError.InvalidServerAddress(serverAddress)
        if (username.isBlank() || password.isEmpty()) {
            throw IllegalArgumentException("Username and password are required")
        }

        val operation = mutation.withLock {
            generation += 1
            generation
        }
        val anonymousClient = apiClientFactory.create(
            normalized,
            AuthCredentialsProvider { null }
        )
        val login = anonymousClient.login(username, password)
        val newSession = Session.fromLogin(normalized, login)
        val authenticated = createClient(newSession, operation)

        mutation.withLock {
            if (generation != operation) return@withLock
            try {
                persistence.write(newSession)
                serverAddressPreferences.remember(normalized)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                state.value = null
                activeClient = null
                activeIdentity = null
                noticeState.value = SessionNotice.SessionNotSaved
                val clearError = try {
                    persistence.clear()
                    null
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (clear: Exception) {
                    clear
                }
                val failure = SessionStorageException(error)
                if (clearError != null) failure.addSuppressed(clearError)
                throw failure
            }
            state.value = newSession
            activeClient = authenticated
            activeIdentity = operation
            noticeState.value = null
        }
    }

    /** Clears local state first, then attempts server logout with the outgoing session. */
    suspend fun signOut() {
        var outgoing: Session? = null
        var clearError: Exception? = null
        mutation.withLock {
            generation += 1
            outgoing = state.value
            state.value = null
            activeClient = null
            activeIdentity = null
            noticeState.value = null
            try {
                persistence.clear()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                clearError = error
                noticeState.value = SessionNotice.SignOutClearFailed
            }
        }

        val session = outgoing
        if (session != null) {
            try {
                val logoutClient = apiClientFactory.create(
                    session.serverUrl,
                    snapshotCredentialsFor(session)
                )
                logoutClient.logout()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Best-effort server logout: local credentials are already cleared.
            }
        }
        clearError?.let { throw SessionStorageException(it) }
    }

    /**
     * Applies a fresh profile returned by update-profile or auth/me to the
     * active session and persists it. The caller supplies the profile id it
     * captured before the request so a late response after sign-out or an
     * account switch is rejected. A persistence failure keeps the refreshed
     * in-memory session usable and exposes the secure-storage notice.
     */
    suspend fun applyProfile(profile: UserProfile, expectedProfileId: String): Boolean =
        mutation.withLock {
            val active = state.value ?: return@withLock false
            if (active.profileId != expectedProfileId) return@withLock false
            applyProfileLocked(active, profile)
        }

    /**
     * Applies a captured profile update only when the active session still
     * matches [fence]'s server, account and profile identity under the store
     * mutex, so a late response from another server or account is rejected.
     */
    suspend fun applyProfile(profile: UserProfile, fence: SessionProfileFence): Boolean =
        mutation.withLock {
            val active = state.value ?: return@withLock false
            if (active.serverUrl != fence.serverUrl) return@withLock false
            if (active.userId != fence.userId) return@withLock false
            if (active.profileId != fence.profileId) return@withLock false
            applyProfileLocked(active, profile)
        }

    /**
     * Validates the active bearer with the authenticated `GET /api/v1/auth/me`
     * endpoint. Callers use this before optional-auth theme boot because the
     * server treats an expired or revoked bearer as anonymous and still
     * answers the boot script with 200; only an authenticated call can expose
     * expiry. Throws [MarinerError.Unauthorized] for an expired session.
     */
    suspend fun validateSession() {
        val client = activeClient ?: throw MarinerError.Unauthorized()
        if (state.value == null) throw MarinerError.Unauthorized()
        client.me()
    }

    /** Clears an acknowledged session notice without changing the session. */
    fun clearNotice() {
        noticeState.value = null
    }

    private suspend fun applyProfileLocked(active: Session, profile: UserProfile): Boolean {
        if (active.profileId.isNotEmpty() && active.profileId != profile.id) {
            return false
        }
        val updated = active.updatedWith(profile)
        state.value = updated
        try {
            persistence.write(updated)
            noticeState.value = null
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            noticeState.value = SessionNotice.SessionNotSaved
        }
        return true
    }

    /** Clears persisted and active state after a session-scoped 401 response. */
    suspend fun handleUnauthorized() {
        mutation.withLock {
            generation += 1
            state.value = null
            activeClient = null
            activeIdentity = null
            noticeState.value = SessionNotice.SessionExpired
            clearPersistenceLocked()
        }
    }

    private fun createClient(session: Session, identity: Long): MarinerApiClient =
        apiClientFactory.create(session.serverUrl, credentialsFor(identity))

    private fun credentialsFor(identity: Long): AuthCredentialsProvider = AuthCredentialsProvider {
        val active = state.value
        if (active == null || activeIdentity != identity) {
            null
        } else {
            AuthCredentials(active.sessionToken, active.deviceToken)
        }
    }

    private fun snapshotCredentialsFor(session: Session): AuthCredentialsProvider =
        AuthCredentialsProvider { AuthCredentials(session.sessionToken, session.deviceToken) }

    private suspend fun clearPersistenceLocked() {
        try {
            persistence.clear()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            throw SessionStorageException(error)
        }
    }

    private data class RestoreStart(
        val operation: Long,
        val session: Session,
        val client: MarinerApiClient
    )
}
