package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackProgressTrigger
import blue.mariner.mariner.core.session.SessionSignOutFence
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackProgressSyncLocalTest {
    @Test
    fun `local server sync backs off after failure and retries when delay elapses`() = runTest {
        val gateway = FakePlaybackGateway()
        var now = 0L
        gateway.updateHandler = { _, _ ->
            throw MarinerError.Network(IOException("offline"))
        }
        val timing = testPlaybackTiming.copy(progressServerRetryDelaysMs = listOf(1_000L, 2_000L))
        val sync = PlaybackProgressSync(
            gateway = gateway,
            isCurrentAccount = { true },
            onUnauthorized = {},
            timing = timing,
            clock = { now }
        )
        val account = SessionSignOutFence("https://media.example.com", "user-1", 1L)

        sync.save(
            scope = this,
            itemId = "item-1",
            positionMs = 20_000L,
            durationMs = 100_000L,
            trigger = PlaybackProgressTrigger.Seek,
            isOperationCurrent = { true },
            account = account,
            local = true
        )?.join()
        awaitCondition { gateway.updateRequests.size == 1 }
        assertEquals(1, gateway.saveLocalResumeRequests.size)

        now = 500L
        sync.save(
            scope = this,
            itemId = "item-1",
            positionMs = 25_000L,
            durationMs = 100_000L,
            trigger = PlaybackProgressTrigger.Seek,
            isOperationCurrent = { true },
            account = account,
            local = true
        )?.join()
        awaitCondition { gateway.saveLocalResumeRequests.size == 2 }
        assertEquals(1, gateway.updateRequests.size)

        now = 1_000L
        sync.save(
            scope = this,
            itemId = "item-1",
            positionMs = 30_000L,
            durationMs = 100_000L,
            trigger = PlaybackProgressTrigger.Seek,
            isOperationCurrent = { true },
            account = account,
            local = true
        )?.join()
        awaitCondition { gateway.updateRequests.size == 2 }
        awaitCondition { gateway.saveLocalResumeRequests.size == 3 }

        now = 2_500L
        sync.save(
            scope = this,
            itemId = "item-1",
            positionMs = 35_000L,
            durationMs = 100_000L,
            trigger = PlaybackProgressTrigger.Seek,
            isOperationCurrent = { true },
            account = account,
            local = true
        )?.join()
        awaitCondition { gateway.saveLocalResumeRequests.size == 4 }
        assertEquals(2, gateway.updateRequests.size)

        now = 3_000L
        sync.save(
            scope = this,
            itemId = "item-1",
            positionMs = 40_000L,
            durationMs = 100_000L,
            trigger = PlaybackProgressTrigger.Seek,
            isOperationCurrent = { true },
            account = account,
            local = true
        )?.join()
        awaitCondition { gateway.updateRequests.size == 3 }
        assertEquals(5, gateway.saveLocalResumeRequests.size)
        assertTrue(gateway.saveLocalResumeRequests.all { it.expectedAccount?.userId == "user-1" })
    }

    @Test
    fun `local progress saves locally and syncs to server when online`() = runTest {
        val gateway = FakePlaybackGateway()
        val sync = PlaybackProgressSync(
            gateway = gateway,
            isCurrentAccount = { true },
            onUnauthorized = {},
            timing = testPlaybackTiming,
            clock = { 0L }
        )
        val account = SessionSignOutFence("https://media.example.com", "user-1", 1L)

        sync.save(
            scope = this,
            itemId = "item-1",
            positionMs = 30_000L,
            durationMs = 100_000L,
            trigger = PlaybackProgressTrigger.Seek,
            isOperationCurrent = { true },
            account = account,
            local = true
        )?.join()

        awaitCondition { gateway.saveLocalResumeRequests.size == 1 }
        awaitCondition { gateway.updateRequests.size == 1 }
        assertEquals(30.0, gateway.saveLocalResumeRequests.single().positionSeconds, 0.0)
        assertEquals(30.0, gateway.updateRequests.single().second.positionSeconds, 0.0)
    }

    private suspend fun awaitCondition(predicate: () -> Boolean) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            kotlinx.coroutines.withTimeout(5_000L) {
                while (!predicate()) kotlinx.coroutines.delay(5L)
            }
        }
    }
}
