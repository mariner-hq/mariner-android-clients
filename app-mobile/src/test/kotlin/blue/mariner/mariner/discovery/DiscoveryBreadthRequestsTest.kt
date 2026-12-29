package blue.mariner.mariner.discovery

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryBreadthRequestsTest {
    private val session = DiscoveryBreadthSessionFixture()

    @Test
    fun `live fence rejects queued work and resumed writes before the observer runs`() = runTest {
        var resets = 0
        val requests = DiscoveryBreadthRequests(backgroundScope, session) { resets++ }
        val gate = CompletableDeferred<Unit>()
        val writes = mutableListOf<String>()
        requests.launch { isCurrent ->
            gate.await()
            if (isCurrent()) writes += "dependent"
        }
        runCurrent()

        // Both continuations are queued ahead of the session collector.
        gate.complete(Unit)
        requests.launch { writes += "queued" }
        session.relogin()
        runCurrent()
        assertTrue(writes.isEmpty())
        assertEquals(1, resets)
        requests.launch { writes += "new" }
        runCurrent()
        assertEquals(listOf("new"), writes)
    }

    @Test
    fun `queued expiry rechecks its generation and a fresh expiry is handled once`() = runTest {
        val requests = DiscoveryBreadthRequests(backgroundScope, session) {}
        runCurrent()
        requests.unauthorized()
        session.relogin()
        runCurrent()
        assertEquals(0, session.unauthorizedCalls)
        assertNotNull(session.session.value)

        requests.unauthorized()
        requests.unauthorized()
        requests.cancelAll()
        runCurrent()
        assertEquals(1, session.unauthorizedCalls)
    }

    @Test
    fun `route cancellation keeps observing and same-user login cancels active work`() = runTest {
        var resets = 0
        val requests = DiscoveryBreadthRequests(backgroundScope, session) { resets++ }
        val first = requests.launch { awaitCancellation() }
        runCurrent()
        requests.cancelAll()
        runCurrent()
        assertTrue(first.isCancelled)
        assertEquals(0, resets)

        val next = requests.launch { awaitCancellation() }
        runCurrent()
        assertTrue(next.isActive)
        session.relogin()
        runCurrent()
        assertTrue(next.isCancelled)
        assertEquals(1, resets)
    }

    @Test
    fun `signed-out requests still reach the gateway but cannot cross sign-in`() = runTest {
        session.sessionState.value = null
        val requests = DiscoveryBreadthRequests(backgroundScope, session) {}
        var started = false
        val request = requests.launch { isCurrent ->
            started = isCurrent()
            awaitCancellation()
        }
        runCurrent()
        assertTrue(started)
        assertFalse(request.isCancelled)
        session.sessionState.value = testSession()
        runCurrent()
        assertTrue(request.isCancelled)
    }
}
