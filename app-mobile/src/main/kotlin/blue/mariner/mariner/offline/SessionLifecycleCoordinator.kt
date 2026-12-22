package blue.mariner.mariner.offline

import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    private val activeSignOuts = mutableSetOf<SessionSignOutFence>()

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
        val fence = sessionGateway.signOutFence.value ?: return
        signOut(fence)
    }

    /**
     * Starts the local-first credential clear, then purges the captured account
     * locally while best-effort server logout may still be in flight. The
     * [SessionSignOutFence] is checked under the coordinator mutex before local
     * playback is released or anything is purged, and the session gateway
     * re-checks it atomically before clearing credentials. A stale or duplicate
     * fence performs no clearing, playback release or purge. The coordinator
     * mutex is released before awaiting remote logout so another session can
     * sign in and out while an earlier logout hangs.
     */
    suspend fun signOut(fence: SessionSignOutFence): Boolean = coroutineScope {
        var accepted = false
        var signOutJob: Deferred<Boolean>? = null
        var signOutFailure: Throwable? = null
        var immediateOutcome: Boolean? = null
        mutex.withLock {
            val captured = sessionGateway.session.value
            if (captured == null ||
                sessionGateway.signOutFence.value != fence ||
                fence in activeSignOuts
            ) {
                return@withLock
            }
            activeSignOuts += fence
            accepted = true
            val job = async(start = CoroutineStart.UNDISPATCHED) {
                try {
                    val performed = sessionGateway.signOut(fence)
                    immediateOutcome = performed
                    performed
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    signOutFailure = error
                    true
                }
            }
            signOutJob = job
            if (job.isCompleted && immediateOutcome == false) {
                activeSignOuts -= fence
                accepted = false
                return@withLock
            }
            ++generation
            localPlaybackAccess.releaseLocalPlayback()
            lastAccount = null
            val purge = invoke { hooks.onSignOut(captured) }
            val cleanup = invoke { hooks.onRestore(null) }
            mutableMaintenanceNotice.value = purge.failed ||
                purge.value?.hasPendingMaintenance() == true ||
                cleanup.failed ||
                cleanup.value?.hasPendingMaintenance() == true
        }
        if (!accepted) return@coroutineScope false
        try {
            signOutJob?.await()
        } finally {
            mutex.withLock { activeSignOuts -= fence }
        }
        signOutFailure?.let { throw it }
        true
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
