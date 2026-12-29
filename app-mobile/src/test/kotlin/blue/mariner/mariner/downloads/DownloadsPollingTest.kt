package blue.mariner.mariner.downloads

import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DownloadsPollingTest {
    private fun createViewModel(gateway: FakeOfflineDownloadsGateway, session: FakeSessionGateway) =
        downloadsViewModel(gateway, session, CoroutineDownloadsRefreshTicker(2_000L))

    @Test
    fun `restart during sync drains missed hints once and only while visible`() = pollingTest {
        val gateway = FakeOfflineDownloadsGateway()
        val bus = ViewerInvalidationBus()
        val release = CompletableDeferred<Unit>()
        gateway.syncHandler = {
            release.await()
            syncSuccess()
        }
        val model = downloadsViewModel(gateway, invalidations = bus)
        runCurrent()
        model.onBackground()
        repeat(3) { bus.signal(setOf(ViewerInvalidationTarget.Downloads)) }
        runCurrent()
        model.onForeground()
        model.onForeground()
        runCurrent()
        assertEquals(1, gateway.syncRequests.size)
        release.complete(Unit)
        runCurrent()
        assertEquals(2, gateway.syncRequests.size)
        model.onBackground()
        bus.signal(setOf(ViewerInvalidationTarget.Downloads))
        model.onForeground()
        runCurrent()
        assertEquals(3, gateway.syncRequests.size)
        val next = CompletableDeferred<Unit>()
        gateway.syncHandler = {
            next.await()
            syncSuccess()
        }
        model.refresh()
        runCurrent()
        model.onBackground()
        model.onForeground()
        model.onBackground()
        next.complete(Unit)
        runCurrent()
        assertEquals(4, gateway.syncRequests.size)
        model.onForeground()
        runCurrent()
        assertEquals(5, gateway.syncRequests.size)
        model.onBackground()
    }

    @Test
    fun `active preparation polls on virtual interval and stops on background`() = pollingTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(activePreparing())
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        runCurrent()
        assertEquals(1, gateway.syncRequests.size)

        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(2, gateway.syncRequests.size)
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(3, gateway.syncRequests.size)

        viewModel.onBackground()
        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(3, gateway.syncRequests.size)

        viewModel.onForeground()
        runCurrent()
        val refreshed = gateway.syncRequests.size
        assertTrue(refreshed >= 4)
        advanceTimeBy(4_000L)
        runCurrent()
        assertEquals(refreshed + 2, gateway.syncRequests.size)
        viewModel.onBackground()
    }

    @Test
    fun `polling stops once rows leave active preparation and local saves do not poll`() =
        pollingTest {
            val gateway = FakeOfflineDownloadsGateway()
            gateway.rows.value = listOf(
                sampleDownloadEntity(
                    localState = DownloadLocalState.QUEUED,
                    serverStatus = DownloadServerStatus.READY
                )
            )
            val viewModel = createViewModel(gateway, FakeSessionGateway())
            runCurrent()
            assertEquals(1, gateway.syncRequests.size)
            advanceTimeBy(6_000L)
            runCurrent()
            assertEquals(1, gateway.syncRequests.size)

            gateway.rows.value = listOf(activePreparing())
            runCurrent()
            advanceTimeBy(2_000L)
            runCurrent()
            assertEquals(2, gateway.syncRequests.size)

            gateway.rows.value = listOf(sampleDownloadEntity())
            runCurrent()
            advanceTimeBy(6_000L)
            runCurrent()
            assertEquals(2, gateway.syncRequests.size)
            viewModel.onBackground()
        }

    @Test
    fun `account switch fences polling and never syncs previous account again`() = pollingTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(activePreparing())
        val session = FakeSessionGateway()
        val viewModel = createViewModel(gateway, session)
        runCurrent()
        assertEquals(listOf("user-1"), gateway.syncRequests.map { it.userId })

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        runCurrent()
        advanceTimeBy(2_000L)
        runCurrent()
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(1, gateway.syncRequests.count { it.userId == "user-1" })
        assertTrue(gateway.syncRequests.count { it.userId == "user-2" } >= 2)

        val beforeSignOut = gateway.syncRequests.size
        session.sessionState.value = null
        runCurrent()
        advanceTimeBy(6_000L)
        runCurrent()
        assertEquals(beforeSignOut, gateway.syncRequests.size)
        viewModel.onBackground()
    }

    @Test
    fun `polling skips ticks while a sync is still in flight`() = pollingTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(activePreparing())
        val release = CompletableDeferred<Unit>()
        gateway.syncHandler = {
            if (gateway.syncRequests.size >= 2) release.await()
            syncSuccess()
        }
        val viewModel = createViewModel(gateway, FakeSessionGateway())
        runCurrent()
        assertEquals(1, gateway.syncRequests.size)

        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(2, gateway.syncRequests.size)
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(2, gateway.syncRequests.size)

        release.complete(Unit)
        runCurrent()
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(3, gateway.syncRequests.size)
        viewModel.onBackground()
    }

    private fun activePreparing() = sampleDownloadEntity(
        localState = DownloadLocalState.QUEUED,
        serverStatus = DownloadServerStatus.PREPARING
    )

    private fun pollingTest(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
