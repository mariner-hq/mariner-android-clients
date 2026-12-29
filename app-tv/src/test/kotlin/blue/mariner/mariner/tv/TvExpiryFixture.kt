package blue.mariner.mariner.tv

import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.tv.session.SessionGateway
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull

/** Hold expiry after dispatch, then replace only the generation, keeping session data equal. */
internal class TvExpiryFixture(val gateway: FakeTvSessionGateway = FakeTvSessionGateway()) :
    SessionGateway by gateway {
    private val initial = checkNotNull(gateway.currentSignOutFence())
    override val signOutFence = MutableStateFlow(initial)
    private val dispatched = CompletableDeferred<SessionSignOutFence>()
    private val release = CompletableDeferred<Unit>()
    private val accepted = CompletableDeferred<Boolean>()

    override fun currentSignOutFence() = signOutFence.value

    override suspend fun handleUnauthorized(fence: SessionSignOutFence): Boolean =
        withContext(NonCancellable) {
            dispatched.complete(fence)
            release.await()
            val current = fence == currentSignOutFence()
            if (current) gateway.handleUnauthorized()
            accepted.complete(current)
            current
        }

    suspend fun assertReplacementSurvives() {
        awaitTvCondition { dispatched.isCompleted || gateway.unauthorizedCalls > 0 }
        assertEquals(0, gateway.unauthorizedCalls)
        assertEquals(initial, dispatched.await())
        val before = checkNotNull(session.value)
        signOutFence.value = initial.copy(generation = initial.generation + 1)
        release.complete(Unit)
        assertFalse(accepted.await())
        assertEquals(before, session.value)
        assertNull(notice.value)
    }
}
