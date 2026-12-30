package blue.mariner.mariner.offline

import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionSignOutResult
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.session.expireIfCurrent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Wires offline session hooks around the app session lifecycle and fences
 * hook work against sign-out and account changes. Sign-out clears local
 * credentials first, then purges the captured account locally without any
 * remote download cleanup. Hook failures and pending local cleanup reduce to
 * one boolean maintenance notice so no exception text or token reaches UI.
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

    /** A cold worker has no Activity collecting session changes to trigger the local purge. */
    internal suspend fun expireForWork(fence: SessionSignOutFence) {
        mutex.withLock {
            if (sessionGateway.currentSignOutFence() != fence) return
            val outgoing = sessionGateway.session.value ?: return
            sessionGateway.expireIfCurrent(fence)
            if (sessionGateway.session.value != null) return
            // Cancelling the account tag also stops the worker that requested expiry.
            withContext(NonCancellable) {
                localPlaybackAccess.releaseLocalPlayback()
                lastAccount = null
                val purge = invoke { hooks.onSignOut(outgoing) }
                mutableMaintenanceNotice.value = purge.failed ||
                    purge.value?.hasPendingMaintenance() == true
            }
        }
    }

    /** Runs the one-time restore activation against the current session, or null. */
    suspend fun onRestoreCompleted() {
        mutex.withLock {
            restoring = false
            val error = ++generation
            val session = sessionGateway.session.value
            val identity = session?.let(AccountIdentity::from)
            val invocation = invoke { hooks.onRestore(session) }
            lastAccount = identity
            if (error == generation && currentIdentity() == identity) {
                mutableMaintenanceNotice.value = invocation.failed ||
                    invocation.value?.hasPendingMaintenance() == true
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
            val invocation = when {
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
            if (operation == generation && currentIdentity() == identity) {
                mutableMaintenanceNotice.value = invocation.failed ||
                    invocation.value?.hasPendingMaintenance() == true
            }
        }
    }

    /**
     * Preserves the unfenced coordinator API for existing callers by capturing
     * the current session fence before delegating to [signOut].
     */
    suspend fun signOut() {
        val fence = sessionGateway.currentSignOutFence() ?: return
        signOut(fence)
    }

    /**
     * Atomically accepts the fenced sign-out, then releases local playback and
     * purges the captured outgoing account only after positive acceptance. The
     * store validation and local clear run under their own lock without hooks;
     * coordinator hooks stay under the coordinator mutex, and best-effort remote
     * completion runs after that mutex is released so a hanging logout cannot
     * block a later session. Pre-acceptance cancellation leaves the session
     * retryable, while accepted local purge and restore-null hooks run to
     * completion even if the caller is cancelled. Stale or duplicate fences
     * return false without releasing playback, purging or restoring null.
     */
    suspend fun signOut(fence: SessionSignOutFence): Boolean {
        val accepted = mutex.withLock {
            currentCoroutineContext().ensureActive()
            if (sessionGateway.session.value == null ||
                sessionGateway.currentSignOutFence() != fence
            ) {
                return@withLock null
            }
            val operation = sessionGateway.acceptSignOut(fence)
            if (operation !is SessionSignOutResult.Accepted) {
                return@withLock null
            }
            withContext(NonCancellable) {
                ++generation
                localPlaybackAccess.releaseLocalPlayback()
                lastAccount = null
                val purge = invoke { hooks.onSignOut(operation.outgoing) }
                val cleanup = invoke { hooks.onRestore(null) }
                mutableMaintenanceNotice.value = purge.failed ||
                    purge.value?.hasPendingMaintenance() == true ||
                    cleanup.failed ||
                    cleanup.value?.hasPendingMaintenance() == true
            }
            currentCoroutineContext().ensureActive()
            operation
        } ?: return false
        accepted.completeRemote()
        accepted.throwIfLocalClearFailed()
        return true
    }

    /** Retries durable offline maintenance when the app returns to foreground. */
    suspend fun onForeground() {
        mutex.withLock {
            if (restoring) return
            val session = sessionGateway.session.value
            val operation = ++generation
            val invocation = invoke { hooks.retryPendingMaintenance(session) }
            if (operation == generation && currentIdentity() == identityOf(session)) {
                mutableMaintenanceNotice.value = invocation.failed ||
                    invocation.value?.let {
                        it.pendingPurges > 0 || it.pendingItems > 0
                    } == true
            }
        }
    }

    private suspend fun <T> invoke(block: suspend () -> T): Invocation<T> = try {
        Invocation(failed = false, value = block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        Invocation(failed = true, value = null)
    }

    private fun currentIdentity(): AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)

    private fun identityOf(session: Session?): AccountIdentity? =
        session?.let(AccountIdentity::from)

    private data class Invocation<T>(val failed: Boolean, val value: T?)

    private fun OfflineSessionActivationOutcome.hasPendingMaintenance(): Boolean =
        restore?.pendingPurge == true ||
            restore?.pendingDeletionItemIds?.isNotEmpty() == true ||
            retry.pendingPurges > 0 ||
            retry.pendingItems > 0

    private fun OfflineSessionSignOutOutcome.hasPendingMaintenance(): Boolean =
        purge?.let { !it.complete || it.localCleanupPending || it.remoteCleanupPending } == true
}
