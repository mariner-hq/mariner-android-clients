package blue.mariner.mariner.core.playback

import blue.mariner.mariner.core.playback.PlaybackEngineEvent.Buffering
import blue.mariner.mariner.core.playback.PlaybackEngineEvent.Ended
import blue.mariner.mariner.core.playback.PlaybackEngineEvent.Failed
import blue.mariner.mariner.core.playback.PlaybackEngineEvent.Paused
import blue.mariner.mariner.core.playback.PlaybackEngineEvent.Playing
import blue.mariner.mariner.core.playback.PlaybackEngineEvent.Ready
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackEngineEventsTest {
    private val source = PlaybackEngineEvents()

    private fun TestScope.record(
        beforeNext: suspend (PlaybackEngineEvent) -> Unit = {}
    ): List<PlaybackEngineEvent> {
        val received = mutableListOf<PlaybackEngineEvent>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            source.events.collect {
                received += it
                beforeNext(it)
            }
        }
        return received
    }

    @Test
    fun `active subscriber receives ordered events without replay or conflation`() = runTest {
        source.send(Ended)
        val received = record()
        val expected = listOf(Buffering, Ready, Playing, Paused, Ready, Ended, Failed(), Failed())
        expected.forEach(source::send)
        runCurrent()
        assertEquals(expected, received)
    }

    @Test
    fun `stalled subscriber retains terminals and newest states without slowing peers`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val stalled = record { gate.await() }
        val active = record()
        source.send(Ready)
        runCurrent()
        val failure = Failed(statusCode = 503, code = "busy")
        val expected = mutableListOf<PlaybackEngineEvent>(Ready)
        repeat(10_000) { index ->
            val event = when (index) {
                100 -> Ended
                500 -> failure
                else -> if (index % 2 == 0) Buffering else Playing
            }
            expected += event
            source.send(event)
            if (index % 32 == 0) runCurrent()
        }
        runCurrent()
        assertEquals(expected, active)
        assertEquals(listOf(Ready), stalled)
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf(Ready, Ended, failure) + expected.takeLast(62), stalled)
    }

    @Test
    fun `terminal flood accounts for every failure by recovery action`() = runTest {
        val received = record()
        val first = Failed(statusCode = 503, code = "first")
        val unauthorized = Failed(unauthorized = true)
        val missing = Failed(statusCode = 404)
        listOf(first, Ended, unauthorized, missing).forEach(source::send)
        repeat(10_000) {
            source.send(Failed(statusCode = 500, code = it.toString()))
            source.send(Ended)
            source.send(Failed(statusCode = 401))
            source.send(Failed(statusCode = 404))
            source.send(Buffering)
        }
        runCurrent()
        assertEquals(64, received.size)
        assertTrue(received.all { it == Ended || it is Failed })
        assertEquals(Ended, received[1])
        val failures = received.filterIsInstance<Failed>()
        val retained = failures.take(3).map { it.copy(coalescedFailures = 0) }
        assertEquals(listOf(first, unauthorized, missing), retained)
        val totals = failures.groupBy {
            when {
                it.unauthorized || it.statusCode == 401 -> "auth"
                it.statusCode == 404 -> "missing"
                else -> "other"
            }
        }.mapValues { (_, events) -> events.sumOf { it.coalescedFailures + 1 } }
        assertEquals(mapOf("auth" to 10_001L, "missing" to 10_001L, "other" to 10_001L), totals)
    }

    @Test
    fun `new terminal kinds enter a queue saturated with ended events`() = runTest {
        val received = record()
        repeat(1_000) { source.send(Ended) }
        val failures = listOf(Failed(statusCode = 404), Failed(unauthorized = true))
        failures.forEach(source::send)
        repeat(1_000) { source.send(Playing) }
        runCurrent()
        assertEquals(List(62) { Ended } + failures, received)
    }

    @Test
    fun `inline release clears queued terminals for all subscribers before replacement`() =
        runTest {
            val first = record {
                if (it == Ready) {
                    source.clear()
                    source.send(Playing)
                }
            }
            val gate = CompletableDeferred<Unit>()
            val second = record { gate.await() }
            source.send(Paused)
            runCurrent()
            source.send(Ready)
            source.send(Ended)
            source.send(Failed(unauthorized = true))
            runCurrent()
            gate.complete(Unit)
            runCurrent()
            assertEquals(listOf(Paused, Ready, Playing), first)
            assertEquals(listOf(Paused, Playing), second)
        }
}
