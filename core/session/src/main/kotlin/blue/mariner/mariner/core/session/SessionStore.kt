package blue.mariner.mariner.core.session

import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.DevicePollResult
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.ServerAddress
import blue.mariner.mariner.core.api.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Owns the active session and supplies credentials to the API boundary. */
class SessionStore(
    private val persistence: SessionPersistence,
    private val serverAddressPreferences: ServerAddressPreferences,
    private val apiClientFactory: MarinerApiClientFactory = MarinerApiClientFactory.Default
) : AuthCredentialsProvider {
    private val mutation = Mutex()

    /**
     * Single owner snapshot for the session flow, authenticated client reads
     * and credential lookup. Metadata, client and identity publish together so
     * same-owner refreshes stay visible while account changes stay fenced.
     */
    private val ownerState = MutableStateFlow<ActiveSession?>(null)
    private val noticeState = MutableStateFlow<SessionNotice?>(null)
    private var generation: Long = 0L

    /** The active session, or null while signed out. */
    val session: StateFlow<Session?> = SessionStateFlow(ownerState)

    /** Nonsecret fence flow of the active session generation, or null while signed out. */
    val signOutFence: Flow<SessionSignOutFence?> = ownerState
        .map { it?.signOutFence() }
        .distinctUntilChanged()

    /** Current nonsecret fence of the active session generation, or null while signed out. */
    fun currentSignOutFence(): SessionSignOutFence? = ownerState.value?.signOutFence()

    /** A typed notice for expiry or storage failures, or null when absent. */
    val notice: StateFlow<SessionNotice?> = noticeState.asStateFlow()

    override fun current(): AuthCredentials? {
        val owner = ownerState.value ?: return null
        return AuthCredentials(owner.session.sessionToken, owner.session.deviceToken)
    }

    /** The authenticated API client for the active session, if any. */
    fun authenticatedClient(): MarinerApiClient? = ownerState.value?.client

    /**
     * Client for optional-auth theme boot requests: the live authenticated
     * client while signed in, otherwise a scoped anonymous client for the
     * remembered server address. Returns null when no server is known.
     */
    suspend fun themeBootClient(): MarinerApiClient? {
        val owner = ownerState.value
        if (owner != null) return owner.client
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
    suspend fun restore() = restoreMatching(null)

    /** A cold worker must never replace a UI login or undo a local sign-out. */
    suspend fun restoreForWork(matches: (Session) -> Boolean) = restoreMatching(matches)

    private suspend fun restoreMatching(matches: ((Session) -> Boolean)?) {
        val owner = mutation.withLock {
            if (matches != null && generation != 0L) return
            if (matches == null) generation += 1
            val persisted = try {
                persistence.read()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                clearActive()
                noticeState.value = SessionNotice.SessionRestoreFailed
                return@withLock null
            }
            if (persisted == null) {
                clearActive()
                return@withLock null
            }
            if (matches != null && !matches(persisted)) return
            if (matches != null) generation += 1
            val operation = generation
            val client = try {
                createClient(persisted, operation)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                clearActive()
                noticeState.value = SessionNotice.SessionRestoreFailed
                return@withLock null
            }
            val restored = ActiveSession(
                session = persisted,
                client = client,
                identity = operation
            )
            publish(restored)
            restored
        } ?: return

        try {
            val refreshed = owner.session.updatedWith(owner.client.me())
            mutation.withLock {
                // A profile edit can replace the snapshot without changing login identity.
                // Only metadata is snapshot-scoped; a 401 still expires this generation.
                if (generation != owner.identity || ownerState.value !== owner) return@withLock
                publish(owner.copy(session = refreshed))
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
                if (generation != owner.identity) return@withLock
                clearActive()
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
        persistSignIn(operation, Session.fromLogin(normalized, login))
    }

    suspend fun startDeviceSignIn(serverAddress: String): DeviceSignIn {
        val normalized = ServerAddress.normalize(serverAddress)
            ?: throw MarinerError.InvalidServerAddress(serverAddress)
        val operation = mutation.withLock {
            if (ownerState.value != null) throw CancellationException("Already signed in")
            ++generation
        }
        val client = apiClientFactory.create(normalized, AuthCredentialsProvider { null })
        val challenge = client.startDeviceSignIn()
        return mutation.withLock {
            if (generation != operation) throw CancellationException("Sign-in superseded")
            DeviceSignIn(this, operation, normalized, challenge)
        }
    }

    /** Caller schedules polls using the advertised minimum interval and any retry delay. */
    suspend fun pollDeviceSignIn(attempt: DeviceSignIn): DeviceSignInStatus =
        attempt.polling.withLock {
            if (!isCurrent(attempt)) return DeviceSignInStatus.Stale
            if (attempt.expired()) return DeviceSignInStatus.DeniedOrExpired
            val result = attempt.challenge.poll()
            currentCoroutineContext().ensureActive()
            if (!isCurrent(attempt)) return DeviceSignInStatus.Stale
            when (result) {
                DevicePollResult.Pending -> DeviceSignInStatus.Pending
                DevicePollResult.DeniedOrExpired -> {
                    mutation.withLock {
                        if (generation == attempt.generation) generation += 1
                    }
                    DeviceSignInStatus.DeniedOrExpired
                }
                is DevicePollResult.Throttled ->
                    DeviceSignInStatus.Throttled(result.retryAfterSeconds)
                is DevicePollResult.Redeemed -> {
                    val session = Session.fromLogin(attempt.serverUrl, result.login)
                    if (persistSignIn(attempt.generation, session)) {
                        DeviceSignInStatus.SignedIn
                    } else {
                        DeviceSignInStatus.Stale
                    }
                }
            }
        }

    private suspend fun isCurrent(attempt: DeviceSignIn): Boolean = mutation.withLock {
        attempt.store === this && generation == attempt.generation && ownerState.value == null
    }

    private suspend fun persistSignIn(operation: Long, newSession: Session): Boolean {
        val authenticated = createClient(newSession, operation)

        return mutation.withLock {
            if (generation != operation) return@withLock false
            currentCoroutineContext().ensureActive()
            try {
                persistence.write(newSession)
                // Once the encrypted write returns, finish the local switch before
                // propagating cancellation so memory and the next restore agree.
                withContext(NonCancellable) {
                    serverAddressPreferences.remember(newSession.serverUrl)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                clearActive()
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
            noticeState.value = null
            publish(
                ActiveSession(
                    session = newSession,
                    client = authenticated,
                    identity = operation
                )
            )
            currentCoroutineContext().ensureActive()
            true
        }
    }

    /** Clears local state first, then attempts best-effort server logout. */
    suspend fun signOut() {
        val accepted = acceptSignOutChecked(expectedFence = null) ?: return
        accepted.completeRemote()
        accepted.throwIfLocalClearFailed()
    }

    /**
     * Atomically validates [fence] and clears local state under the mutation
     * lock. Returns [SessionSignOutResult.Stale] without changing anything when
     * the fence no longer matches, including after a same-user re-login. An
     * accepted result carries the captured outgoing session for local purge and
     * a narrowly scoped best-effort remote completion that callers run outside
     * store and lifecycle locks.
     */
    suspend fun acceptSignOut(fence: SessionSignOutFence): SessionSignOutResult =
        acceptSignOutChecked(expectedFence = fence) ?: SessionSignOutResult.Stale

    private suspend fun acceptSignOutChecked(
        expectedFence: SessionSignOutFence?
    ): SessionSignOutResult.Accepted? = mutation.withLock {
        currentCoroutineContext().ensureActive()
        val owner = ownerState.value
        if (expectedFence != null && owner?.signOutFence() != expectedFence) {
            return@withLock null
        }
        withContext(NonCancellable) {
            generation += 1
            val session = owner?.session
            noticeState.value = null
            clearActive()
            val clearError = try {
                persistence.clear()
                null
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                noticeState.value = SessionNotice.SignOutClearFailed
                error
            }
            SessionSignOutResult.accepted(
                outgoing = session,
                completionFailure = clearError?.let(::SessionStorageException),
                remoteLogout = {
                    if (session != null) {
                        val logoutClient = apiClientFactory.create(
                            session.serverUrl,
                            snapshotCredentialsFor(session)
                        )
                        logoutClient.logout()
                    }
                }
            )
        }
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
            val owner = ownerState.value ?: return@withLock false
            if (owner.session.profileId != expectedProfileId) return@withLock false
            applyProfileLocked(owner, profile)
        }

    /**
     * Applies a captured profile update only when the active session still
     * matches [fence]'s server, account and profile identity under the store
     * mutex, so a late response from another server or account is rejected.
     */
    suspend fun applyProfile(profile: UserProfile, fence: SessionProfileFence): Boolean =
        mutation.withLock {
            val owner = ownerState.value ?: return@withLock false
            val activeSession = owner.session
            if (activeSession.serverUrl != fence.serverUrl) return@withLock false
            if (activeSession.userId != fence.userId) return@withLock false
            if (activeSession.profileId != fence.profileId) return@withLock false
            applyProfileLocked(owner, profile)
        }

    /**
     * Validates the active bearer with the authenticated `GET /api/v1/auth/me`
     * endpoint. Callers use this before optional-auth theme boot because the
     * server treats an expired or revoked bearer as anonymous and still
     * answers the boot script with 200; only an authenticated call can expose
     * expiry. Throws [MarinerError.Unauthorized] for an expired session.
     */
    suspend fun validateSession() {
        val owner = ownerState.value ?: throw MarinerError.Unauthorized()
        owner.client.me()
    }

    /** Clears an acknowledged session notice without changing the session. */
    fun clearNotice() {
        noticeState.value = null
    }

    private suspend fun applyProfileLocked(owner: ActiveSession, profile: UserProfile): Boolean {
        val activeSession = owner.session
        if (activeSession.profileId.isNotEmpty() && activeSession.profileId != profile.id) {
            return false
        }
        val updated = activeSession.updatedWith(profile)
        publish(owner.copy(session = updated))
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

    /** Legacy callers can only identify the generation active at dispatch. */
    suspend fun handleUnauthorized() {
        expireIfCurrent(currentSignOutFence())
    }

    /** Reject a late 401 using the generation captured before the request. */
    suspend fun handleUnauthorized(fence: SessionSignOutFence): Boolean = expireIfCurrent(fence)

    private suspend fun expireIfCurrent(expected: SessionSignOutFence?): Boolean =
        mutation.withLock {
            currentCoroutineContext().ensureActive()
            if (currentSignOutFence() != expected) return@withLock false
            // A newer sign-in may already be fetching while this owner is still published.
            // Expire only this owner, without invalidating the pending sign-in's operation.
            if (generation == expected?.generation) generation += 1
            withContext(NonCancellable) {
                clearActive()
                noticeState.value = SessionNotice.SessionExpired
                clearPersistenceLocked()
            }
            true
        }

    private fun createClient(session: Session, identity: Long): MarinerApiClient =
        apiClientFactory.create(session.serverUrl, credentialsFor(identity))

    private fun credentialsFor(identity: Long): AuthCredentialsProvider = AuthCredentialsProvider {
        val owner = ownerState.value
        if (owner == null || owner.identity != identity) {
            null
        } else {
            AuthCredentials(owner.session.sessionToken, owner.session.deviceToken)
        }
    }

    private fun snapshotCredentialsFor(session: Session): AuthCredentialsProvider =
        AuthCredentialsProvider { AuthCredentials(session.sessionToken, session.deviceToken) }

    private fun publish(owner: ActiveSession) {
        ownerState.value = owner
    }

    private fun clearActive() {
        ownerState.value = null
    }

    private suspend fun clearPersistenceLocked() {
        try {
            persistence.clear()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            throw SessionStorageException(error)
        }
    }

    private data class ActiveSession(
        val session: Session,
        val client: MarinerApiClient,
        val identity: Long
    ) {
        fun signOutFence(): SessionSignOutFence = SessionSignOutFence.from(session, identity)
    }

    @OptIn(ExperimentalForInheritanceCoroutinesApi::class)
    private class SessionStateFlow(private val owners: StateFlow<ActiveSession?>) :
        StateFlow<Session?> {
        override val value: Session?
            get() = owners.value?.session

        override val replayCache: List<Session?>
            get() = listOf(value)

        override suspend fun collect(collector: FlowCollector<Session?>): Nothing {
            owners
                .map { it?.session }
                .distinctUntilChanged()
                .collect(collector)
            error("StateFlow collection completed")
        }
    }
}
