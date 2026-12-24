package blue.mariner.mariner.downloads

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.offline.OfflineRestoreResult
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.OfflineDownloadActionOutcome
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadsHardeningViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `local transfer failure on ready server record retries locally without server retry`() =
        runTest {
            val gateway = FakeOfflineDownloadsGateway()
            gateway.rows.value = listOf(
                sampleDownloadEntity(
                    itemId = "item-1",
                    downloadId = "download-1",
                    localState = DownloadLocalState.FAILED,
                    serverStatus = DownloadServerStatus.READY,
                    error = "network"
                )
            )
            val viewModel = createViewModel(gateway)
            val loaded = viewModel.uiState.awaitState { it.content is DownloadsContentState.Loaded }
            val item = (loaded.content as DownloadsContentState.Loaded).items.single()
            assertEquals(DownloadRetryAction.LocalTransfer, item.retryAction)
            assertNull(item.cancelAction)
            assertTrue(item.canRetry)

            viewModel.retryItem("item-1")
            viewModel.uiState.awaitState { it.busyItemIds.isEmpty() }

            assertEquals(1, gateway.retryLocalCalls.size)
            assertEquals("download-1", gateway.retryLocalCalls.single().third)
            assertTrue(gateway.retryCalls.isEmpty())
        }

    @Test
    fun `local downloading ready server record cancels local save without server cancel`() =
        runTest {
            val gateway = FakeOfflineDownloadsGateway()
            gateway.rows.value = listOf(
                sampleDownloadEntity(
                    itemId = "item-1",
                    downloadId = "download-1",
                    localState = DownloadLocalState.DOWNLOADING,
                    serverStatus = DownloadServerStatus.READY
                )
            )
            val viewModel = createViewModel(gateway)
            val loaded = viewModel.uiState.awaitState { it.content is DownloadsContentState.Loaded }
            val item = (loaded.content as DownloadsContentState.Loaded).items.single()
            assertEquals(DownloadCancelAction.LocalTransfer, item.cancelAction)
            assertNull(item.retryAction)

            viewModel.cancel("item-1")
            viewModel.uiState.awaitState { it.busyItemIds.isEmpty() }

            assertEquals(1, gateway.cancelLocalCalls.size)
            assertEquals("download-1", gateway.cancelLocalCalls.single().third)
            assertTrue(gateway.cancelCalls.isEmpty())
        }

    @Test
    fun `server preparation cancel and server failed retry keep server actions`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(
            sampleDownloadEntity(
                itemId = "preparing",
                downloadId = "download-preparing",
                localState = DownloadLocalState.QUEUED,
                serverStatus = DownloadServerStatus.PREPARING
            ),
            sampleDownloadEntity(
                itemId = "failed",
                downloadId = "download-failed",
                localState = DownloadLocalState.FAILED,
                serverStatus = DownloadServerStatus.FAILED,
                error = "prepare_failed"
            ),
            sampleDownloadEntity(
                itemId = "cancelled",
                downloadId = "download-cancelled",
                localState = DownloadLocalState.QUEUED,
                serverStatus = DownloadServerStatus.CANCELLED
            )
        )
        val viewModel = createViewModel(gateway)
        val loaded = viewModel.uiState.awaitState { it.content is DownloadsContentState.Loaded }
        val items = (loaded.content as DownloadsContentState.Loaded).items
        assertEquals(
            DownloadCancelAction.ServerPreparation,
            items.first { it.itemId == "preparing" }.cancelAction
        )
        assertEquals(
            DownloadRetryAction.ServerPreparation,
            items.first { it.itemId == "failed" }.retryAction
        )
        assertEquals(
            DownloadRetryAction.ServerPreparation,
            items.first { it.itemId == "cancelled" }.retryAction
        )

        viewModel.cancel("preparing")
        viewModel.uiState.awaitState { it.busyItemIds.isEmpty() }
        viewModel.retryItem("failed")
        viewModel.uiState.awaitState { it.busyItemIds.isEmpty() }
        viewModel.retryItem("cancelled")
        viewModel.uiState.awaitState { it.busyItemIds.isEmpty() }

        assertEquals(1, gateway.cancelCalls.size)
        assertEquals("download-preparing", gateway.cancelCalls.single().third)
        assertEquals(
            listOf("download-failed", "download-cancelled"),
            gateway.retryCalls.map { it.third }
        )
        assertTrue(gateway.cancelLocalCalls.isEmpty())
        assertTrue(gateway.retryLocalCalls.isEmpty())
    }

    @Test
    fun `local retry and cancel exclude concurrent duplicate taps`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val rows = MutableStateFlow(
            listOf(
                sampleDownloadEntity(
                    itemId = "retry-local",
                    downloadId = "download-1",
                    localState = DownloadLocalState.FAILED,
                    serverStatus = DownloadServerStatus.READY,
                    error = "network"
                ),
                sampleDownloadEntity(
                    itemId = "cancel-local",
                    downloadId = "download-2",
                    localState = DownloadLocalState.DOWNLOADING,
                    serverStatus = DownloadServerStatus.READY
                )
            )
        )
        gateway.observeProvider = { rows }
        val retryStarted = CompletableDeferred<Unit>()
        val retryGate = CompletableDeferred<Unit>()
        gateway.retryLocalHandler = { _, itemId, _ ->
            retryStarted.complete(Unit)
            retryGate.await()
            OfflineDownloadActionOutcome.Success(sampleDownloadEntity(itemId = itemId))
        }
        val cancelStarted = CompletableDeferred<Unit>()
        val cancelGate = CompletableDeferred<Unit>()
        gateway.cancelLocalHandler = { _, itemId, _ ->
            cancelStarted.complete(Unit)
            cancelGate.await()
            OfflineDownloadActionOutcome.Success(sampleDownloadEntity(itemId = itemId))
        }
        val viewModel = createViewModel(gateway)
        viewModel.uiState.awaitState {
            (it.content as? DownloadsContentState.Loaded)?.items?.size == 2
        }

        viewModel.retryItem("retry-local")
        retryStarted.await()
        viewModel.retryItem("retry-local")
        assertEquals(1, gateway.retryLocalCalls.size)
        retryGate.complete(Unit)
        viewModel.uiState.awaitState { "retry-local" !in it.busyItemIds }

        viewModel.cancel("cancel-local")
        cancelStarted.await()
        viewModel.cancel("cancel-local")
        assertEquals(1, gateway.cancelLocalCalls.size)
        cancelGate.complete(Unit)
        viewModel.uiState.awaitState { "cancel-local" !in it.busyItemIds }
    }

    @Test
    fun `pending purge skips server sync and mutations and retries local cleanup`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        var pending = true
        gateway.restoreHandler = { session ->
            OfflineRestoreResult(
                ready = emptyList(),
                removedItemIds = emptyList(),
                pendingDeletionItemIds = if (pending) listOf("item-1") else emptyList(),
                pendingPurge = pending
            )
        }
        gateway.pendingPurgeHandler = { pending }
        gateway.rows.value = listOf(sampleDownloadEntity(itemId = "item-1"))
        val viewModel = createViewModel(gateway)

        val state = viewModel.uiState.awaitState {
            it.content == DownloadsContentState.PendingDeletion
        }
        assertTrue(gateway.syncRequests.isEmpty())
        assertNull(state.actionError)

        viewModel.cancel("item-1")
        viewModel.retryItem("item-1")
        viewModel.requestDelete("item-1")
        assertTrue(gateway.cancelCalls.isEmpty())
        assertTrue(gateway.cancelLocalCalls.isEmpty())
        assertTrue(gateway.retryCalls.isEmpty())
        assertTrue(gateway.retryLocalCalls.isEmpty())
        assertNull(viewModel.uiState.value.pendingDelete)

        pending = false
        viewModel.retry()
        viewModel.uiState.awaitState {
            it.content is DownloadsContentState.Loaded && !it.isRefreshing
        }
        assertEquals(1, gateway.syncRequests.size)
        assertEquals(1, gateway.retryPendingRequests.size)
    }

    @Test
    fun `pending marker discovered after sync shows pending deletion and hides rows`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        var pendingChecks = 0
        gateway.pendingPurgeHandler = {
            pendingChecks += 1
            pendingChecks >= 2
        }
        gateway.rows.value = listOf(sampleDownloadEntity(itemId = "item-1"))
        val viewModel = createViewModel(gateway)

        viewModel.uiState.awaitState { it.content == DownloadsContentState.PendingDeletion }

        assertEquals(1, gateway.syncRequests.size)
        assertTrue(gateway.restoreRequests.isNotEmpty())
    }

    @Test
    fun `pending purge state is not overwritten by concurrent catalogue row publish`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val restoreStarted = CompletableDeferred<Unit>()
        val restoreGate = CompletableDeferred<Unit>()
        val observedRows = MutableSharedFlow<List<OfflineDownloadEntity>>()
        gateway.observeProvider = { observedRows }
        gateway.restoreHandler = {
            restoreStarted.complete(Unit)
            restoreGate.await()
            OfflineRestoreResult(
                ready = emptyList(),
                removedItemIds = emptyList(),
                pendingDeletionItemIds = listOf("item-1"),
                pendingPurge = true
            )
        }
        gateway.pendingPurgeHandler = { true }
        val rowReadStarted = CountDownLatch(1)
        val releaseRowRead = CountDownLatch(1)
        val firstRead = AtomicBoolean(true)
        val gatedRows = object : AbstractList<OfflineDownloadEntity>() {
            override val size: Int = 1

            override fun get(index: Int): OfflineDownloadEntity {
                if (firstRead.compareAndSet(true, false)) {
                    rowReadStarted.countDown()
                    check(releaseRowRead.await(5, TimeUnit.SECONDS)) {
                        "Timed out waiting to release catalogue row read"
                    }
                }
                return sampleDownloadEntity(
                    itemId = "item-1",
                    localState = DownloadLocalState.DELETING,
                    deletionRequestedAt = 1L
                )
            }
        }
        val publisher = Executors.newSingleThreadExecutor()
        val viewModel = createViewModel(gateway)
        val viewModelJob = viewModel.viewModelScope.coroutineContext[Job]
        try {
            restoreStarted.await()
            val publish = publisher.submit {
                runBlocking {
                    observedRows.emit(gatedRows)
                }
            }
            assertTrue(rowReadStarted.await(5, TimeUnit.SECONDS))
            restoreGate.complete(Unit)
            viewModel.uiState.awaitState {
                it.content == DownloadsContentState.PendingDeletion
            }
            releaseRowRead.countDown()
            publish.get(5, TimeUnit.SECONDS)
            assertEquals(
                DownloadsContentState.PendingDeletion,
                viewModel.uiState.value.content
            )
            assertTrue(gateway.syncRequests.isEmpty())
        } finally {
            releaseRowRead.countDown()
            restoreGate.complete(Unit)
            publisher.shutdownNow()
            publisher.awaitTermination(5, TimeUnit.SECONDS)
            runBlocking { viewModelJob?.cancelAndJoin() }
        }
    }

    @Test
    fun `expired local playback rejection reconciles the local catalogue`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val file = java.nio.file.Files.createTempFile("expired-copy", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2))
            gateway.rows.value = listOf(sampleDownloadEntity(itemId = "item-1"))
            gateway.localCopyHandler = { _, itemId ->
                sampleLocalCopy(file = file, itemId = itemId, expiresAt = 1L)
            }
            val viewModel = createViewModel(gateway)
            viewModel.uiState.awaitState { it.content is DownloadsContentState.Loaded }

            viewModel.playLocal("item-1")
            val failed = viewModel.uiState.awaitState { it.actionError != null }

            assertEquals(
                context.getString(R.string.downloads_errorExpired),
                failed.actionError
            )
            assertEquals(2, gateway.restoreRequests.size)
        } finally {
            file.delete()
        }
    }

    @Test
    fun `content mapper exposes honest local and server action labels and metadata`() = runTest {
        val mapper = DownloadsContentMapper(context)
        val localFailed = mapper.map(
            sampleDownloadEntity(
                localState = DownloadLocalState.FAILED,
                serverStatus = DownloadServerStatus.READY,
                error = "cancelled",
                hdr = true,
                deliveredMode = "sdr_tone_mapped",
                subtitleTrackId = "track-1"
            )
        )
        assertEquals(DownloadRetryAction.LocalTransfer, localFailed.retryAction)
        assertTrue(localFailed.metadata.contains(context.getString(R.string.downloads_metaHdr)))
        assertTrue(
            localFailed.metadata.contains(
                context.getString(
                    R.string.downloads_metaDeliveredMode,
                    context.getString(R.string.downloads_deliveredSdrToneMapped)
                )
            )
        )
        assertTrue(
            localFailed.metadata.contains(
                context.getString(R.string.downloads_metaSubtitle, "track-1")
            )
        )

        assertTrue(localFailed.rowDetails.contains(context.getString(R.string.downloads_hdrTag)))
        assertTrue(
            localFailed.rowDetails.contains(
                context.getString(R.string.downloads_metaSubtitle, "track-1")
            )
        )
        assertTrue(localFailed.rowDetails.contains("Pixel 9"))

        val ready = mapper.map(sampleDownloadEntity(expiresAt = null))
        assertTrue(ready.metadata.contains(context.getString(R.string.downloads_metaNeverExpires)))
        assertEquals(
            listOf("720p", "MP4", "H264", "AAC"),
            ready.rowDetails.take(4)
        )
        assertTrue(
            ready.rowDetails.contains(context.getString(R.string.downloads_metaNeverExpires))
        )
        assertTrue(
            localFailed.rowDetails.contains(
                context.getString(R.string.downloads_deliveredSdrToneMapped)
            )
        )
        assertTrue(localFailed.summary.any { it == "720p" })
        assertTrue(localFailed.summary.none { it.contains("Pixel 9") })
        assertTrue(
            localFailed.summary.none {
                it == context.getString(R.string.downloads_metaNeverExpires)
            }
        )
        assertEquals(
            context.getString(R.string.downloads_waitingPlayback),
            mapper.map(
                sampleDownloadEntity(
                    localState = DownloadLocalState.QUEUED,
                    serverStatus = DownloadServerStatus.WAITING,
                    waitingReason = "playback_active"
                )
            ).waitingLabel
        )
        val expiring = mapper.map(sampleDownloadEntity(expiresAt = 4_102_444_800_000L))
        assertTrue(expiring.metadata.any { it.startsWith("Expires:") })
        assertTrue(expiring.summary.any { it.startsWith("Expires ") })
        assertTrue(expiring.rowDetails.any { it.startsWith("Expires ") })
        assertEquals(
            context.getString(
                R.string.downloads_metaProgress,
                60
            ),
            mapper.map(
                sampleDownloadEntity(
                    localState = DownloadLocalState.DOWNLOADING,
                    progressPercent = 60.0
                )
            ).rowDetails.first { it.startsWith("Progress") }
        )

        val serverFailed = mapper.map(
            sampleDownloadEntity(
                localState = DownloadLocalState.FAILED,
                serverStatus = DownloadServerStatus.FAILED,
                error = "prepare_failed"
            )
        )
        assertEquals(DownloadRetryAction.ServerPreparation, serverFailed.retryAction)
    }

    private fun createViewModel(gateway: FakeOfflineDownloadsGateway): DownloadsViewModel =
        DownloadsViewModel(
            sessionGateway = FakeSessionGateway(),
            downloadsGateway = gateway,
            contentMapper = DownloadsContentMapper(context),
            errorMessages = MarinerErrorMessages(context),
            refreshTicker = DownloadsRefreshTicker { emptyFlow() },
            invalidations = blue.mariner.mariner.realtime.ViewerInvalidationBus(),
            context = context
        )
}
