package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.discovery.DiscoveryBreadthSessionFixture
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class PartySessionFixture(
    private val delegate: DiscoveryBreadthSessionFixture = DiscoveryBreadthSessionFixture()
) : SessionGateway by delegate {
    val sessionState = delegate.sessionState
    val unauthorizedCalls get() = delegate.unauthorizedCalls
    val expiries = mutableListOf<SessionSignOutFence>()
    var beforeMutation: suspend () -> Unit = {}

    fun relogin() = delegate.relogin()

    override suspend fun handleUnauthorized(fence: SessionSignOutFence): Boolean {
        expiries += fence
        beforeMutation()
        if (currentSignOutFence() != fence) return false
        delegate.handleUnauthorized()
        return true
    }
}

internal class LatePartyExpiry {
    private val release = CompletableDeferred<Unit>()

    suspend fun fail(): Nothing {
        withContext(NonCancellable) { release.await() }
        throw MarinerError.Unauthorized()
    }

    fun resume() = release.complete(Unit)
}
