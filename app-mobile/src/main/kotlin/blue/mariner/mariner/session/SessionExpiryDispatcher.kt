package blue.mariner.mariner.session

import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.SessionStorageException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Route at most one expiry per binding on Main, outside the requests canceled by sign-out. */
internal class SessionExpiryDispatcher(
    private val sessions: SessionGateway,
    private val parent: CoroutineScope
) {
    private var expiring = false

    fun reset() {
        expiring = false
    }

    fun expire(fence: SessionSignOutFence, isCurrent: () -> Boolean) {
        if (expiring || !isCurrent()) return
        expiring = true
        parent.launch {
            if (!isCurrent()) return@launch
            sessions.expireIfCurrent(fence)
        }
    }
}

/** The owner can change again while the store waits for its mutation lock. */
internal suspend fun SessionGateway.expireIfCurrent(fence: SessionSignOutFence) {
    if (currentSignOutFence() != fence) return
    try {
        handleUnauthorized(fence)
    } catch (_: SessionStorageException) {
        // The store has already surfaced the expiry notice.
    }
}
