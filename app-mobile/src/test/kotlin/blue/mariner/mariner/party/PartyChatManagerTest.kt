package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.party.PartyChatKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyChatManagerTest {
    @Test
    fun `paces queued text and reactions with the shared clock`() = runTest {
        val gateway = FakePartyGateway()
        val sleeper = FakePartySleeper()
        val clock = FakePartyClock()
        val states = mutableListOf<PartyChatUiState>()
        val manager = createManager(gateway, sleeper, clock, states)
        manager.onDraftChanged("Hello")
        assertTrue(manager.sendText())
        assertTrue(manager.sendReaction("\uD83D\uDD25"))
        runCurrent()
        assertEquals(2, gateway.chatRequests.size)
        assertEquals(PartyChatKind.Text, gateway.chatRequests[0].second)
        assertEquals("Hello", gateway.chatRequests[0].third)
        assertEquals(PartyChatKind.Reaction, gateway.chatRequests[1].second)
        assertEquals(listOf(1050L), sleeper.sleeps)
        assertEquals(0, states.last().pendingCount)
        assertEquals("", states.last().draft)
        manager.dispose()
    }

    @Test
    fun `throttled retries reuse the same queued message up to five retries`() = runTest {
        val gateway = FakePartyGateway()
        var attempts = 0
        gateway.chatHandler = { _, _, _ ->
            attempts += 1
            throw MarinerError.Server(429, code = "too_many_requests")
        }
        val sleeper = FakePartySleeper()
        val clock = FakePartyClock()
        val states = mutableListOf<PartyChatUiState>()
        val manager = createManager(gateway, sleeper, clock, states)
        manager.onDraftChanged("Slow down")
        assertTrue(manager.sendText())
        runCurrent()
        assertEquals(6, attempts)
        assertEquals(6, gateway.chatRequests.size)
        assertEquals(5, sleeper.sleeps.count { it == 350L })
        assertTrue(states.last().sendFailed)
        assertEquals("Slow down", states.last().draft)
        assertEquals(0, states.last().pendingCount)
        manager.dispose()
    }

    @Test
    fun `throttled retry succeeds without dropping the message`() = runTest {
        val gateway = FakePartyGateway()
        var attempts = 0
        gateway.chatHandler = { _, _, _ ->
            attempts += 1
            if (attempts == 1) throw MarinerError.Server(429)
        }
        val sleeper = FakePartySleeper()
        val clock = FakePartyClock()
        val states = mutableListOf<PartyChatUiState>()
        val manager = createManager(gateway, sleeper, clock, states)
        manager.onDraftChanged("Retry me")
        manager.sendText()
        runCurrent()
        assertEquals(2, gateway.chatRequests.size)
        assertEquals(listOf(350L), sleeper.sleeps)
        assertFalse(states.last().sendFailed)
        assertEquals(0, states.last().pendingCount)
        manager.dispose()
    }

    @Test
    fun `non-throttled failure drops head and restores a blank draft`() = runTest {
        val gateway = FakePartyGateway()
        gateway.chatHandler = { _, _, _ -> throw MarinerError.Server(500) }
        val sleeper = FakePartySleeper()
        val clock = FakePartyClock()
        val states = mutableListOf<PartyChatUiState>()
        val manager = createManager(gateway, sleeper, clock, states)
        manager.onDraftChanged("Hello")
        assertTrue(manager.sendText())
        runCurrent()
        assertEquals(1, gateway.chatRequests.size)
        assertTrue(states.last().sendFailed)
        assertEquals("Hello", states.last().draft)
        assertEquals(0, states.last().pendingCount)
        assertEquals(0, sleeper.sleeps.size)
        manager.dispose()
    }

    @Test
    fun `unauthorized chat failure routes expiry and restores the draft`() = runTest {
        val gateway = FakePartyGateway()
        gateway.chatHandler = { _, _, _ -> throw MarinerError.Unauthorized() }
        var unauthorized = 0
        val sleeper = FakePartySleeper()
        val clock = FakePartyClock()
        val states = mutableListOf<PartyChatUiState>()
        val manager = createManager(
            gateway,
            sleeper,
            clock,
            states,
            onUnauthorized = { unauthorized += 1 }
        )
        manager.onDraftChanged("Hello")
        manager.sendText()
        runCurrent()
        assertEquals(1, unauthorized)
        assertTrue(states.last().sendFailed)
        assertEquals("Hello", states.last().draft)
        manager.dispose()
    }

    @Test
    fun `clamps draft grapheme-safely and rejects blank sends`() = runTest {
        val gateway = FakePartyGateway()
        val sleeper = FakePartySleeper()
        val clock = FakePartyClock()
        val states = mutableListOf<PartyChatUiState>()
        val manager = createManager(gateway, sleeper, clock, states)

        manager.onDraftChanged("   ")
        assertFalse(manager.sendText())
        assertEquals(0, gateway.chatRequests.size)

        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        manager.onDraftChanged("a".repeat(498) + family)
        val clamped = states.last().draft
        assertEquals("a".repeat(498), clamped)
        assertEquals(498, clamped.codePointCount(0, clamped.length))
        manager.dispose()
    }

    @Test
    fun `dedupes history orders messages and tracks unread toasts and reactions`() = runTest {
        val gateway = FakePartyGateway()
        val sleeper = FakePartySleeper()
        val clock = FakePartyClock()
        val states = mutableListOf<PartyChatUiState>()
        val manager = createManager(gateway, sleeper, clock, states)

        manager.absorbHistory(listOf(samplePartyChatMessage(id = 2, body = "old")))
        assertEquals(0, states.last().unreadCount)
        assertTrue(states.last().toasts.isEmpty())

        manager.receive(samplePartyChatMessage(id = 2, body = "old"))
        assertTrue(states.last().toasts.isEmpty())

        manager.receive(samplePartyChatMessage(id = 3, name = "Bob", body = "new"))
        assertEquals(1, states.last().unreadCount)
        assertEquals(1, states.last().toasts.size)

        manager.receive(
            samplePartyChatMessage(
                id = 4,
                kind = PartyChatKind.Reaction,
                name = "Bob",
                body = "\uD83D\uDD25"
            )
        )
        assertEquals(1, states.last().unreadCount)
        assertEquals(1, states.last().visibleReactions.size)
        assertEquals(1, states.last().toasts.size)

        manager.receive(samplePartyChatMessage(id = 1, body = "late lower id"))
        assertEquals(listOf(1L, 2L, 3L, 4L), states.last().messages.map { it.id })

        repeat(6) { index ->
            manager.receive(samplePartyChatMessage(id = 5L + index, body = "msg $index"))
        }
        assertEquals(4, states.last().toasts.size)

        manager.absorbBackfill(
            listOf(
                samplePartyChatMessage(id = 20, body = "server backfill"),
                samplePartyChatMessage(id = 11, body = "duplicate")
            )
        )
        assertTrue(states.last().toasts.size <= 4)

        manager.setOpen(true)
        assertEquals(0, states.last().unreadCount)
        assertTrue(states.last().toasts.isEmpty())
        manager.receive(samplePartyChatMessage(id = 21, body = "while open"))
        assertEquals(0, states.last().unreadCount)
        manager.setOpen(false)
        manager.receive(samplePartyChatMessage(id = 22, body = "while closed"))
        assertEquals(1, states.last().unreadCount)
        assertEquals(1, states.last().toasts.size)

        clock.nowMillis = 10_000L
        manager.prune(clock.nowMillis / 1000.0)
        assertTrue(states.last().toasts.isEmpty())
        assertEquals(1, states.last().unreadCount)
        manager.dispose()
    }

    @Test
    fun `opening chat clears toasts and dispose cancels pending sends`() = runTest {
        val gateway = FakePartyGateway()
        val gate = CompletableDeferred<Unit>()
        gateway.chatHandler = { _, _, _ -> gate.await() }
        val sleeper = FakePartySleeper()
        val clock = FakePartyClock()
        val states = mutableListOf<PartyChatUiState>()
        val manager = createManager(gateway, sleeper, clock, states)
        manager.onDraftChanged("Pending")
        assertTrue(manager.sendText())
        runCurrent()
        assertEquals(1, states.last().pendingCount)
        assertEquals(1, gateway.chatRequests.size)

        manager.dispose()
        gate.complete(Unit)
        runCurrent()
        assertEquals(1, gateway.chatRequests.size)
    }

    @Test
    fun `cancel sending restores a pending text into a blank draft`() = runTest {
        val gateway = FakePartyGateway()
        val gate = CompletableDeferred<Unit>()
        gateway.chatHandler = { _, _, _ -> gate.await() }
        val sleeper = FakePartySleeper()
        val clock = FakePartyClock()
        val states = mutableListOf<PartyChatUiState>()
        val manager = createManager(gateway, sleeper, clock, states)
        manager.onDraftChanged("Pending text")
        assertTrue(manager.sendText())
        runCurrent()
        assertEquals("", states.last().draft)
        assertEquals(1, states.last().pendingCount)

        manager.cancelSending()
        assertEquals("Pending text", states.last().draft)
        assertEquals(0, states.last().pendingCount)
        assertFalse(states.last().sendFailed)
        gate.complete(Unit)
        manager.dispose()
    }

    private fun kotlinx.coroutines.test.TestScope.createManager(
        gateway: FakePartyGateway,
        sleeper: PartySleeper,
        clock: PartyClock,
        states: MutableList<PartyChatUiState>,
        onUnauthorized: () -> Unit = {}
    ): PartyChatManager = PartyChatManager(
        partyId = "party-1",
        gateway = gateway,
        sleeper = sleeper,
        clock = { clock.nowMillis() },
        scope = backgroundScope,
        onUnauthorized = onUnauthorized,
        onChanged = { states += it }
    )
}
