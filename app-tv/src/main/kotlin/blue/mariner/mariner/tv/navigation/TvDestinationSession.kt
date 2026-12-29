package blue.mariner.mariner.tv.navigation

import blue.mariner.mariner.tv.session.SessionGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The store publishes generation changes even when session data is identical.
 * Keep the client check for gateways that only expose account-level fences.
 */
internal class TvDestinationSession(
    scope: CoroutineScope,
    private val gateway: SessionGateway,
    private val onChange: () -> Unit
) {
    var fence = gateway.currentSignOutFence()
        private set
    private var client = gateway.authenticatedClient()

    init {
        scope.launch { gateway.signOutFence.collect { checkCurrent() } }
    }

    /** Also check at request boundaries, before the session collector may have run. */
    fun checkCurrent(): Boolean {
        val next = gateway.currentSignOutFence()
        val nextClient = gateway.authenticatedClient()
        if (fence == next && client === nextClient) return true
        fence = next
        client = nextClient
        onChange()
        return false
    }
}
