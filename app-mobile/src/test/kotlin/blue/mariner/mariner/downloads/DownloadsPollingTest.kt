package blue.mariner.mariner.downloads

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DownloadsPollingTest {
    private fun DownloadsViewModel.items() =
        (uiState.value.content as DownloadsContentState.Loaded).items

    @Test
    fun `ready copies expire at successive deadlines without sync or cleanup`() = pollingTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(
            sampleDownloadEntity(expiresAt = 5_000L),
            sampleDownloadEntity(itemId = "second", expiresAt = 6_000L)
        )
        val model = downloadsViewModel(gateway, clock = { testScheduler.currentTime })
        runCurrent()
        advanceTimeBy(5_000L)
        assertTrue(model.items().all { it.canPlayLocal })
        runCurrent()
        assertEquals(DownloadStatus.Expired, model.items().first().status)
        assertFalse(model.items().first().canPlayLocal)
        assertTrue(model.items().last().canPlayLocal)
        advanceTimeBy(1_000L)
        runCurrent()
        assertTrue(model.items().all { it.status == DownloadStatus.Expired })
        assertEquals(1, gateway.syncRequests.size)
        assertEquals(1, gateway.restoreRequests.size)
    }

    @Test
    fun `hidden deadline is applied on return before refresh completes`() = pollingTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(sampleDownloadEntity(expiresAt = 500L))
        val model = downloadsViewModel(gateway, clock = { testScheduler.currentTime })
        runCurrent()
        model.onBackground()
        advanceTimeBy(600L)
        runCurrent()
        assertTrue(model.items().single().canPlayLocal)
        val release = CompletableDeferred<Unit>()
        gateway.syncHandler = {
            release.await()
            syncSuccess()
        }
        model.onForeground()
        assertEquals(DownloadStatus.Expired, model.items().single().status)
        release.complete(Unit)
        runCurrent()
    }

    @Test
    fun `replacement cancels old deadline and deletion takes precedence`() = pollingTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(sampleDownloadEntity(expiresAt = 500L))
        var reads = 0
        val model = downloadsViewModel(gateway, clock = {
            reads++
            testScheduler.currentTime
        })
        runCurrent()
        gateway.rows.value = listOf(
            sampleDownloadEntity(downloadId = "new", expiresAt = 800L),
            sampleDownloadEntity(itemId = "deleting", expiresAt = 500L, deletionRequestedAt = 1L)
        )
        runCurrent()
        val before = reads
        advanceTimeBy(501L)
        runCurrent()
        assertEquals(before, reads)
        assertTrue(model.items().first().canPlayLocal)
        advanceTimeBy(299L)
        runCurrent()
        assertEquals(DownloadStatus.Expired, model.items().first().status)
        assertEquals(DownloadStatus.Deleting, model.items().last().status)
        assertFalse(model.items().last().canDelete)
    }

    @Test
    fun `sign out cancels the visible account deadline`() = pollingTest {
        val gateway = FakeOfflineDownloadsGateway()
        val session = FakeSessionGateway()
        gateway.rows.value = listOf(sampleDownloadEntity(expiresAt = 500L))
        val model = downloadsViewModel(gateway, session, clock = { testScheduler.currentTime })
        runCurrent()
        session.sessionState.value = null
        runCurrent()
        advanceTimeBy(501L)
        runCurrent()
        assertEquals(DownloadsUiState(), model.uiState.value)
        assertEquals(1, gateway.syncRequests.size)
    }

    @Test
    fun `play callback arriving after the timer still reconciles the expired row`() = pollingTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(sampleDownloadEntity(expiresAt = 500L))
        val model = downloadsViewModel(gateway, clock = { testScheduler.currentTime })
        runCurrent()
        advanceTimeBy(501L)
        runCurrent()
        assertFalse(model.items().single().canPlayLocal)
        model.playLocal("item-1")
        runCurrent()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val expired = context.getString(R.string.downloads_errorExpired)
        assertEquals(expired, model.uiState.value.actionError)
        assertNull(model.uiState.value.playRequest)
        assertEquals(2, gateway.restoreRequests.size)
    }

    @Test
    fun `stale play explains expiry and cleans up after a null lookup`() = pollingTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(sampleDownloadEntity(expiresAt = 500L))
        val model = downloadsViewModel(gateway, clock = { testScheduler.currentTime })
        runCurrent()
        advanceTimeBy(500L)
        assertTrue(model.items().single().canPlayLocal)
        val restore = gateway.restoreHandler
        gateway.restoreHandler = {
            gateway.rows.value = emptyList()
            restore(it)
        }
        model.playLocal("item-1")
        runCurrent()
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertNull(model.uiState.value.playRequest)
        assertEquals(2, gateway.restoreRequests.size)
        assertEquals(DownloadsContentState.Empty, model.uiState.value.content)
        val expired = context.getString(R.string.downloads_errorExpired)
        assertEquals(expired, model.uiState.value.actionError)
    }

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
