package blue.mariner.mariner.core.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackSyncRequest
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.api.PlaybackUpdateRequest
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlinePlaybackProgressTest {
    private val state = PlaybackStateResponse("item", 40.0, 100.0, false, 1)
    private val initial = PlaybackSyncResponse(1, "viewer", 4, state, "current", true, "launch")
    private val finish = state.copy(positionSeconds = 100.0, completed = true)
    private val requests = mutableListOf<PlaybackSyncRequest>()
    private val discovery = mutableListOf<Boolean>()
    private var legacyWrites = 0
    private var owned = true
    private var discover: suspend (Boolean) -> PlaybackSyncResponse? = { initial }
    private var update: suspend () -> PlaybackSyncResponse = { error("unexpected write") }
    private val gateway = object : PlaybackProgressGateway {
        override suspend fun playbackSync(itemId: String, launch: Boolean): PlaybackSyncResponse? {
            discovery += launch
            return discover(launch)
        }

        override suspend fun updatePlaybackSync(
            itemId: String,
            request: PlaybackSyncRequest
        ): PlaybackSyncResponse {
            requests += request
            return update()
        }

        override suspend fun playbackState(itemId: String) = state

        override suspend fun updatePlaybackState(itemId: String, request: PlaybackUpdateRequest) =
            state.also { legacyWrites++ }
    }
    private var accepted = 0
    private val progress = OnlinePlaybackProgress(
        gateway,
        "item",
        "viewer",
        onAccepted = { accepted++ },
        isCurrent = { owned }
    )

    private suspend fun save(position: Double, play: Long = 1) {
        val decision = PlaybackProgressPolicy().decide(
            position,
            100.0,
            PlaybackProgressTrigger.Final
        )
        progress.save(decision as PlaybackProgressDecision.Save, play)
    }

    @Test
    fun `only accepted receipts signal Home and completion follows the response`() = runTest {
        progress.prepare()
        val sample = PlaybackProgressDecision.Save(80.0, 100.0, PlaybackProgressTrigger.Final, true)
        update = { initial.copy(outcome = "below_floor") }
        assertEquals(null, progress.save(sample, 1))
        assertEquals(0, accepted)
        update = { initial.copy(outcome = "applied", revision = 5) }
        assertEquals(false, progress.save(sample, 1)?.completed)
        assertEquals(1, accepted)
        update = { initial.copy(outcome = "duplicate", revision = 5) }
        assertEquals(null, progress.save(sample, 1))
        assertEquals(1, accepted)
    }

    @Test
    fun `conflict never rebases a stale writer on another viewers finish or replay`() = runTest {
        assertEquals(state, progress.prepare())
        update = { initial.copy(outcome = "conflict", revision = 6, state = finish) }
        save(50.0)
        progress.prepare()
        save(70.0)
        save(20.0, play = 2)
        assertEquals(listOf(true), discovery)
        assertEquals(4L, requests.single().baseRevision)
        assertTrue(progress.readOnlyTransport)
        assertEquals(0, legacyWrites)
    }

    @Test
    fun `lost finish resolves identical receipt before explicit replay and next checkpoint`() =
        runTest {
            progress.prepare()
            update = { throw MarinerError.Network(IOException()) }
            assertTrue(runCatching { save(100.0) }.exceptionOrNull() is MarinerError.Network)
            update = {
                when (requests.size) {
                    2 -> initial.copy(outcome = "duplicate", revision = 5, state = finish)
                    3 -> initial.copy(outcome = "applied", revision = 6, launchId = null)
                    else -> initial.copy(outcome = "applied", revision = 7, launchId = null)
                }
            }
            save(10.0, play = 2)
            save(20.0, play = 2)
            assertSame(requests[0], requests[1])
            assertEquals(listOf(4L, 4L, 5L, 6L), requests.map { it.baseRevision })
            assertEquals(
                listOf("progress", "progress", "replay", "progress"),
                requests.map { it.intent }
            )
            assertEquals(3, requests.map { UUID.fromString(it.mutationId) }.distinct().size)
            assertTrue(requests.all { it.launchId == "launch" && it.expectedViewer == "viewer" })
        }

    @Test
    fun `completion blocks trailing samples until replay even across remints`() = runTest {
        progress.prepare()
        update = { initial.copy(outcome = "applied", revision = 5, state = finish) }
        save(96.0)
        progress.prepare()
        save(100.0)
        save(10.0)
        assertEquals(1, requests.size)
        update = { initial.copy(outcome = "below_floor", revision = 5, state = finish) }
        save(10.0, play = 2)
        save(25.0, play = 2)
        assertEquals(listOf("progress", "replay", "replay"), requests.map { it.intent })
        assertNotEquals(requests[1].mutationId, requests[2].mutationId)
    }

    @Test
    fun `fresh play of completed item uses replay and viewer conflict stops all writes`() =
        runTest {
            discover = { initial.copy(state = finish) }
            progress.prepare()
            update = { throw MarinerError.Server(409) }
            assertTrue(runCatching { save(20.0) }.exceptionOrNull() is MarinerError.Unauthorized)
            save(30.0)
            assertEquals("replay", requests.single().intent)
        }

    @Test
    fun `changed viewer cannot supply a resume or mutation base`() = runTest {
        discover = { initial.copy(viewerId = "other") }
        val error = runCatching { progress.prepare() }.exceptionOrNull()
        assertTrue(error is MarinerError.Unauthorized)
        save(20.0)
        assertTrue(requests.isEmpty())
        assertEquals(0, legacyWrites)
    }

    @Test
    fun `account invalidation during receipt recovery prevents the queued replay`() = runTest {
        progress.prepare()
        update = { throw MarinerError.Network(IOException()) }
        assertTrue(runCatching { save(100.0) }.isFailure)
        update = {
            owned = false
            initial.copy(outcome = "duplicate", revision = 5, state = finish)
        }
        val error = runCatching { save(20.0, play = 2) }.exceptionOrNull()
        assertTrue(error is CancellationException)
        assertEquals(2, requests.size)
        assertSame(requests.first(), requests.last())
    }

    @Test
    fun `cancelled launch retries read only without registering another start`() = runTest {
        val entered = CompletableDeferred<Unit>()
        discover = {
            entered.complete(Unit)
            kotlinx.coroutines.awaitCancellation()
        }
        val job = launch { progress.prepare() }
        entered.await()
        job.cancelAndJoin()
        discover = { initial.copy(launchId = null) }
        assertEquals(state, progress.prepare())
        save(20.0)
        assertEquals(listOf(true, false), discovery)
        assertTrue(requests.isEmpty())
        assertTrue(progress.readOnlyTransport)
    }

    @Test
    fun `unsupported version keeps transport read only and never downgrades`() = runTest {
        discover = { initial.copy(version = 2) }
        progress.prepare()
        save(20.0)
        assertTrue(progress.readOnlyTransport)
        assertTrue(requests.isEmpty())
        assertEquals(0, legacyWrites)
    }

    @Test
    fun `pre launch sync server uses revision and viewer without launch ID`() = runTest {
        discover = { launch ->
            if (launch) throw MarinerError.Server(405)
            initial.copy(launchId = null)
        }
        progress.prepare()
        update = { initial.copy(outcome = "applied", revision = 5) }
        save(30.0)
        assertEquals(listOf(true, false), discovery)
        assertEquals(null, requests.single().launchId)
        assertEquals("viewer", requests.single().expectedViewer)
    }

    @Test
    fun `legacy playback retains original resume transport and update`() = runTest {
        discover = { null }
        assertEquals(state, progress.prepare())
        save(30.0)
        assertFalse(progress.readOnlyTransport)
        assertTrue(requests.isEmpty())
        assertEquals(1, legacyWrites)
    }
}
