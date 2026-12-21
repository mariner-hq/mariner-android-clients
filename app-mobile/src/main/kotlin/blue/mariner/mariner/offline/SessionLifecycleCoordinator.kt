package blue.mariner.mariner.offline

import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Wires offline session hooks around the app session lifecycle and fences
 * hook work against sign-out and account changes. Hook failures are reduced to
 * one boolean maintenance notice so no exception text or token can reach UI.
 */
class SessionLifecycleCoordinator(
    private val sessionGateway: SessionGateway,
    private val hooks: OfflineSessionHooks,
    private val localPlaybackAccess: LocalPlaybackAccess = LocalPlaybackAccess()
) {
    private val mutex = Mutex()
    private val mutableMaintenanceNotice = MutableStateFlow(false)
    val maintenanceNotice: StateFlow<Boolean> = mutableMaintenanceNotice.asStateFlow()

    private var restoring = true
    private var lastAccount: AccountIdentity? = null
    private var generation: Long = 0L

    fun clearMaintenanceNotice() {
        mutableMaintenanceNotice.value = false
    }

    /** Runs the one-time restore activation against the current session, or null. */
    suspend fun onRestoreCompleted() {
        mutex.withLock {
            restoring = false
            val error = ++generation
            val session = sessionGateway.session.value
            val identity = session?.let(AccountIdentity::from)
            val failed = invoke { hooks.onRestore(session) }
            lastAccount = identity
            if (failed && error == generation && currentIdentity() == identity) {
                mutableMaintenanceNotice.value = true
            }
        }
    }

    /** Reacts to a session flow transition after the one-time restore completed. */
    suspend fun onSessionChanged(session: Session?) {
        mutex.withLock {
            if (restoring) return
            val identity = session?.let(AccountIdentity::from)
            val previous = lastAccount
            if (identity == previous) return
            val operation = ++generation
            val failed = when {
                identity == null -> {
                    localPlaybackAccess.releaseLocalPlayback()
                    lastAccount = null
                    invoke { hooks.onRestore(null) }
                }
                previous == null -> {
                    lastAccount = identity
                    invoke { hooks.onSignedIn(session) }
                }
                else -> {
                    localPlaybackAccess.releaseLocalPlayback()
                    lastAccount = identity
                    invoke { hooks.onAccountSwitched(session) }
                }
            }
            if (failed && operation == generation && currentIdentity() == identity) {
                mutableMaintenanceNotice.value = true
            }
        }
    }

    /** Purges with the active token before sign-out, then runs signed-out cleanup. */
    suspend fun signOut() {
        localPlaybackAccess.releaseLocalPlayback()
        mutex.withLock {
            val captured = sessionGateway.session.value
            ++generation
            invoke { hooks.onSignOut(captured) }
            var signOutFailure: Throwable? = null
            try {
                sessionGateway.signOut()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                signOutFailure = error
            }
            lastAccount = null
            mutableMaintenanceNotice.value = false
            invoke { hooks.onRestore(null) }
            signOutFailure?.let { throw it }
        }
    }

    /** Retries durable offline maintenance when the app returns to foreground. */
    suspend fun onForeground() {
        mutex.withLock {
            if (restoring) return
            val session = sessionGateway.session.value
            val operation = ++generation
            val failed = invoke { hooks.retryPendingMaintenance(session) }
            if (failed && operation == generation && currentIdentity() == identityOf(session)) {
                mutableMaintenanceNotice.value = true
            }
        }
    }

    private suspend fun invoke(block: suspend () -> Unit): Boolean = try {
        block()
        false
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        true
    }

    private fun currentIdentity(): AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)

    private fun identityOf(session: Session?): AccountIdentity? =
        session?.let(AccountIdentity::from)
}
