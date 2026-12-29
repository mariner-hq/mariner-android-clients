package blue.mariner.mariner.core.session

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Outcome of atomically accepting a fenced sign-out.
 *
 * An [Accepted] result means local session state was already cleared under the
 * store mutation lock. The caller owns local cleanup and must run
 * [Accepted.completeRemote] and [Accepted.throwIfLocalClearFailed] only after
 * that cleanup, outside any store or lifecycle lock.
 */
sealed interface SessionSignOutResult {
    /** The fence no longer matched the active session generation; nothing changed. */
    data object Stale : SessionSignOutResult

    /**
     * Local session state was cleared and the outgoing account was captured.
     */
    class Accepted internal constructor(
        /** The outgoing session captured before local clear, for local purge. */
        val outgoing: Session?,
        private val completionFailure: Throwable?,
        private val remoteLogout: suspend () -> Unit
    ) : SessionSignOutResult {
        /**
         * Runs the narrowly scoped best-effort server logout for the outgoing
         * session. Remote failures are ignored; cancellation still propagates.
         */
        suspend fun completeRemote() {
            currentCoroutineContext().ensureActive()
            try {
                remoteLogout()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Best-effort server logout: local credentials are already cleared.
            }
        }

        /** Surfaces a failed local persistence clear after local state was cleared. */
        fun throwIfLocalClearFailed() {
            completionFailure?.let { throw it }
        }
    }

    companion object {
        fun accepted(
            outgoing: Session?,
            completionFailure: Throwable? = null,
            remoteLogout: suspend () -> Unit = {}
        ): Accepted = Accepted(outgoing, completionFailure, remoteLogout)
    }
}
