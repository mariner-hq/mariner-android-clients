package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

/** Re-login can replace the credentials without changing any observable profile field. */
internal class DiscoveryBreadthSessionFixture(
    private val fake: FakeSessionGateway = FakeSessionGateway()
) : SessionGateway by fake {
    val sessionState = fake.sessionState
    val unauthorizedCalls: Int get() = fake.unauthorizedCalls
    private val generation = MutableStateFlow(1L)

    override val signOutFence = combine(sessionState, generation) { session, version ->
        session?.let { SessionSignOutFence.from(it, version) }
    }

    override fun currentSignOutFence() =
        sessionState.value?.let { SessionSignOutFence.from(it, generation.value) }

    override suspend fun handleUnauthorized(fence: SessionSignOutFence): Boolean {
        if (fence != currentSignOutFence()) return false
        fake.handleUnauthorized()
        return true
    }

    fun relogin() {
        generation.value += 1
    }
}
