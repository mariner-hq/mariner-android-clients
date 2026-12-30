package blue.mariner.mariner.downloads

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.DiscoveryBreadthSessionFixture
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.offline.OfflineDeleteDownloadOutcome
import blue.mariner.mariner.offline.OfflineDownloadActionOutcome
import blue.mariner.mariner.offline.OfflineDownloadFailure
import blue.mariner.mariner.offline.OfflineDownloadLocalErrorCodes
import blue.mariner.mariner.offline.OfflineFakeSessionGateway
import blue.mariner.mariner.offline.OfflineSyncOutcome
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `repeat login hides old catalogue until local purge check finishes`() = runTest {
        val session = DiscoveryBreadthSessionFixture()
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(sampleDownloadEntity(title = "Old"))
        val model = downloadsViewModel(gateway, session)
        model.uiState.awaitState { it.content is DownloadsContentState.Loaded }
        model.requestDelete("item-1")
        val restoring = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val restore = gateway.restoreHandler
        gateway.restoreHandler = {
            restoring.complete(Unit)
            release.await()
            restore(it)
        }
        gateway.pendingPurgeHandler = { true }
        session.relogin()
        restoring.await()
        assertNull(model.uiState.value.pendingDelete)
        assertEquals(DownloadsContentState.Loading, model.uiState.value.content)
        release.complete(Unit)
        model.uiState.awaitState { it.content == DownloadsContentState.PendingDeletion }
        assertEquals(1, gateway.syncRequests.size)
    }

    @Test
    fun `shows loading then loaded rows after local reconcile and server sync`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val syncGate = CompletableDeferred<Unit>()
        val syncStarted = CompletableDeferred<Unit>()
        gateway.rows.value = listOf(sampleDownloadEntity(title = "Arrival"))
        gateway.syncHandler = {
            syncStarted.complete(Unit)
            syncGate.await()
            syncSuccess()
        }
        val session = FakeSessionGateway()
        val viewModel = downloadsViewModel(gateway, session)

        syncStarted.await()
        assertTrue(viewModel.uiState.value.isRefreshing)
        assertEquals(1, gateway.restoreRequests.size)
        assertEquals(1, gateway.syncRequests.size)
        assertEquals(listOf(session.session.value), gateway.observeSessions.toList())

        syncGate.complete(Unit)
        val loaded = viewModel.uiState.awaitState {
            it.content is DownloadsContentState.Loaded && !it.isRefreshing
        }
        val items = (loaded.content as DownloadsContentState.Loaded).items
        assertEquals(1, items.size)
        assertEquals("Arrival", items.single().title)
        assertEquals(DownloadStatus.Ready, items.single().status)
        assertEquals(context.getString(R.string.downloads_statusReady), items.single().statusLabel)
        assertFalse(loaded.isRefreshing)
        assertNull(loaded.refreshError)
    }

    @Test
    fun `initial sync failure shows localized error without raw server prose and retry loads`() =
        runTest {
            val gateway = FakeOfflineDownloadsGateway()
            var calls = 0
            gateway.syncHandler = {
                calls += 1
                if (calls == 1) {
                    OfflineSyncOutcome.Failure(
                        OfflineDownloadFailure.Api(MarinerError.Server(500, "raw server prose"))
                    )
                } else {
                    syncSuccess()
                }
            }
            val viewModel = downloadsViewModel(gateway)

            val failed = viewModel.uiState.awaitState {
                it.content is DownloadsContentState.Error
            }
            val message = (failed.content as DownloadsContentState.Error).message
            assertEquals(context.getString(R.string.downloads_errorFailed), message)
            assertFalse(message.contains("raw server prose"))
            assertFalse(failed.isRefreshing)

            viewModel.retry()
            val empty = viewModel.uiState.awaitState {
                it.content == DownloadsContentState.Empty && !it.isRefreshing
            }
            assertTrue(empty.content is DownloadsContentState.Empty)
            assertEquals(2, gateway.restoreRequests.size)
            assertEquals(2, gateway.syncRequests.size)
        }

    @Test
    fun `empty sync renders empty state and refresh runs reconcile and sync again`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val viewModel = downloadsViewModel(gateway)
        viewModel.uiState.awaitState {
            it.content == DownloadsContentState.Empty && !it.isRefreshing
        }

        viewModel.refresh()
        viewModel.uiState.awaitState {
            it.content == DownloadsContentState.Empty && !it.isRefreshing
        }
        assertEquals(2, gateway.restoreRequests.size)
        assertEquals(2, gateway.syncRequests.size)
    }

    @Test
    fun `refresh failure preserves loaded rows and sets refresh error`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(sampleDownloadEntity(title = "Arrival"))
        var calls = 0
        gateway.syncHandler = {
            calls += 1
            if (calls == 2) {
                OfflineSyncOutcome.Failure(
                    OfflineDownloadFailure.Api(MarinerError.Network(java.io.IOException("offline")))
                )
            } else {
                syncSuccess()
            }
        }
        val viewModel = downloadsViewModel(gateway)
        viewModel.uiState.awaitState {
            it.content is DownloadsContentState.Loaded && !it.isRefreshing
        }

        viewModel.refresh()
        val failed = viewModel.uiState.awaitState {
            it.content is DownloadsContentState.Loaded && it.refreshError != null
        }
        assertEquals(
            context.getString(R.string.errors_offline),
            failed.refreshError
        )
        assertEquals(
            "Arrival",
            (failed.content as DownloadsContentState.Loaded).items.single().title
        )
        assertFalse(failed.isRefreshing)
    }

    @Test
    fun `cancel busy fence ignores duplicate tap while request is in flight`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val rows = MutableStateFlow(
            listOf(
                sampleDownloadEntity(
                    itemId = "item-1",
                    downloadId = "download-1",
                    localState = DownloadLocalState.QUEUED,
                    serverStatus = DownloadServerStatus.PREPARING
                )
            )
        )
        gateway.observeProvider = { rows }
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        gateway.cancelHandler = { _, itemId, _ ->
            started.complete(Unit)
            gate.await()
            OfflineDownloadActionOutcome.Success(sampleDownloadEntity(itemId = itemId))
        }
        val viewModel = downloadsViewModel(gateway)
        viewModel.uiState.awaitState { it.content is DownloadsContentState.Loaded }

        viewModel.cancel("item-1")
        started.await()
        assertTrue("item-1" in viewModel.uiState.value.busyItemIds)
        viewModel.cancel("item-1")

        assertEquals(1, gateway.cancelCalls.size)
        assertEquals("download-1", gateway.cancelCalls.single().third)
        gate.complete(Unit)
        viewModel.uiState.awaitState { it.busyItemIds.isEmpty() }
        assertTrue(viewModel.uiState.value.busyItemIds.isEmpty())
    }

    @Test
    fun `replacement during sync expiry preserves login and refreshes the new owner`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val session = OfflineFakeSessionGateway(testSession())
        session.beforeExpiry = { session.replaceLogin() }
        var calls = 0
        gateway.syncHandler = {
            if (++calls == 1) throw MarinerError.Unauthorized()
            syncSuccess()
        }
        val downloads = downloadsViewModel(gateway, session)
        testScheduler.runCurrent()
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(testSession(), session.session.value)
        assertEquals(2, calls)
        assertFalse(downloads.uiState.value.isRefreshing)
    }

    @Test
    fun `cancel 401 before replacement is observed cannot clear the new owner`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val session = OfflineFakeSessionGateway(testSession())
        gateway.rows.value = listOf(
            sampleDownloadEntity(
                localState = DownloadLocalState.QUEUED,
                serverStatus = DownloadServerStatus.PREPARING
            )
        )
        gateway.cancelHandler = { _, _, _ ->
            session.replaceLogin()
            throw MarinerError.Unauthorized()
        }
        val downloads = downloadsViewModel(gateway, session)
        downloads.uiState.awaitState { it.content is DownloadsContentState.Loaded }
        downloads.cancel("item-1")
        testScheduler.runCurrent()
        assertEquals(1, gateway.cancelCalls.size)
        assertEquals(0, session.unauthorizedCalls)
        assertEquals(testSession(), session.session.value)
        assertTrue(downloads.uiState.value.busyItemIds.isEmpty())
    }

    @Test
    fun `action failures map to localized text and unauthorized routes session expiry`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(
            sampleDownloadEntity(
                localState = DownloadLocalState.QUEUED,
                serverStatus = DownloadServerStatus.PREPARING
            )
        )
        gateway.cancelHandler = { _, _, _ ->
            OfflineDownloadActionOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Server(500, "raw prose"))
            )
        }
        val session = FakeSessionGateway()
        val viewModel = downloadsViewModel(gateway, session)
        viewModel.uiState.awaitState { it.content is DownloadsContentState.Loaded }

        viewModel.cancel("item-1")
        val failed = viewModel.uiState.awaitState { it.actionError != null }
        assertEquals(context.getString(R.string.downloads_errorFailed), failed.actionError)
        assertFalse(failed.actionError?.contains("raw prose") == true)
        assertTrue(failed.busyItemIds.isEmpty())

        gateway.cancelHandler = { _, _, _ ->
            OfflineDownloadActionOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Unauthorized())
            )
        }
        viewModel.clearActionError()
        viewModel.cancel("item-1")
        awaitCondition { session.unauthorizedCalls == 1 }
        assertNull(session.session.value)
    }

    @Test
    fun `original uses local actions and confirmation cannot delete a replacement`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val queued = sampleDownloadEntity(localState = DownloadLocalState.QUEUED)
            .copy(isOriginal = true)
        val failed = sampleDownloadEntity(
            itemId = "item-2",
            downloadId = "download-2",
            localState = DownloadLocalState.FAILED,
            serverStatus = DownloadServerStatus.FAILED
        ).copy(isOriginal = true)
        gateway.rows.value = listOf(queued, failed)
        val model = downloadsViewModel(gateway)
        val loaded = model.uiState.awaitState { it.content is DownloadsContentState.Loaded }
        val items = (loaded.content as DownloadsContentState.Loaded).items
        items.forEach {
            assertEquals(context.getString(R.string.downloads_original), it.summary.first())
        }
        model.cancel(queued.itemId)
        model.retryItem(failed.itemId)
        model.uiState.awaitState { it.busyItemIds.isEmpty() }
        assertEquals(queued.downloadId, gateway.cancelLocalCalls.single().third)
        assertEquals(failed.downloadId, gateway.retryLocalCalls.single().third)
        assertTrue(gateway.cancelCalls.isEmpty())
        assertTrue(gateway.retryCalls.isEmpty())
        model.requestDelete(queued.itemId)
        assertTrue(model.uiState.value.pendingDelete?.isOriginal == true)
        gateway.rows.value = listOf(queued.copy(isOriginal = false))
        model.uiState.awaitState {
            val replacement = (it.content as? DownloadsContentState.Loaded)?.items?.singleOrNull()
            replacement?.isOriginal == false
        }
        model.confirmDelete()
        assertTrue(gateway.deleteCalls.isEmpty())
    }

    @Test
    fun `retry delete confirmation and delete actions call gateway with original ids`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val failedItem = sampleDownloadEntity(
            itemId = "item-1",
            downloadId = "download-1",
            localState = DownloadLocalState.FAILED,
            serverStatus = DownloadServerStatus.FAILED,
            error = "network"
        )
        val readyItem = sampleDownloadEntity(
            itemId = "item-2",
            title = "Dune",
            downloadId = "download-2"
        )
        val rows = MutableStateFlow(listOf(failedItem, readyItem))
        gateway.observeProvider = { rows }
        val viewModel = downloadsViewModel(gateway)
        viewModel.uiState.awaitState {
            (it.content as? DownloadsContentState.Loaded)?.items?.size == 2
        }

        viewModel.retryItem("item-1")
        viewModel.uiState.awaitState { it.busyItemIds.isEmpty() }
        assertEquals(1, gateway.retryCalls.size)
        assertEquals("download-1", gateway.retryCalls.single().third)

        viewModel.requestDelete("item-2")
        assertEquals("Dune", viewModel.uiState.value.pendingDelete?.title)
        viewModel.dismissDelete()
        assertNull(viewModel.uiState.value.pendingDelete)
        assertTrue(gateway.deleteCalls.isEmpty())

        viewModel.requestDelete("item-2")
        viewModel.confirmDelete()
        viewModel.uiState.awaitState { it.busyItemIds.isEmpty() }
        assertNull(viewModel.uiState.value.pendingDelete)
        assertEquals(1, gateway.deleteCalls.size)
        assertEquals("item-2", gateway.deleteCalls.single().second)
        assertEquals("download-2", gateway.deleteCalls.single().third)
    }

    @Test
    fun `delete pending outcome keeps row and maps failure without raw prose`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(sampleDownloadEntity(downloadId = "download-1"))
        gateway.deleteHandler = { _, _, _ ->
            OfflineDeleteDownloadOutcome.Failure(
                OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE)
            )
        }
        val viewModel = downloadsViewModel(gateway)
        viewModel.uiState.awaitState { it.content is DownloadsContentState.Loaded }

        viewModel.requestDelete("item-1")
        viewModel.confirmDelete()
        val failed = viewModel.uiState.awaitState { it.actionError != null }
        assertEquals(
            context.getString(R.string.downloads_errorAccountUnavailable),
            failed.actionError
        )
    }

    @Test
    fun `play local requires verified local copy and emits play request once consumed`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val file = Files.createTempFile("local-copy", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2, 3, 4))
            gateway.rows.value = listOf(sampleDownloadEntity(itemId = "item-1"))
            gateway.localCopyHandler = { _, itemId ->
                sampleLocalCopy(file = file, itemId = itemId)
            }
            val viewModel = downloadsViewModel(gateway)
            viewModel.uiState.awaitState { it.content is DownloadsContentState.Loaded }

            viewModel.playLocal("item-1")
            val request = viewModel.uiState.awaitState { it.playRequest != null }.playRequest
            assertEquals(DownloadPlayRequest("item-1", "Arrival"), request)
            assertTrue(viewModel.uiState.value.busyItemIds.isEmpty())
            assertEquals(1, gateway.localCopyCalls.size)

            viewModel.consumePlayRequest()
            assertNull(viewModel.uiState.value.playRequest)
        } finally {
            file.delete()
        }
    }

    @Test
    fun `play local rejects missing or expired copies with localized message`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val file = Files.createTempFile("local-copy", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2))
            gateway.rows.value = listOf(sampleDownloadEntity(itemId = "item-1"))
            gateway.localCopyHandler = { _, itemId ->
                sampleLocalCopy(file = file, itemId = itemId, expiresAt = 1L)
            }
            val viewModel = downloadsViewModel(gateway)
            viewModel.uiState.awaitState { it.content is DownloadsContentState.Loaded }

            viewModel.playLocal("item-1")
            val expired = viewModel.uiState.awaitState { it.actionError != null }
            assertEquals(context.getString(R.string.downloads_errorExpired), expired.actionError)
            assertNull(expired.playRequest)
            assertTrue(expired.busyItemIds.isEmpty())

            viewModel.clearActionError()
            gateway.localCopyHandler = { _, _ -> null }
            viewModel.playLocal("item-1")
            val missing = viewModel.uiState.awaitState { it.actionError != null }
            assertEquals(
                context.getString(R.string.downloads_errorLocalMissing),
                missing.actionError
            )
            assertNull(missing.playRequest)
        } finally {
            file.delete()
        }
    }

    @Test
    fun `account switch resets state and fences stale sync and action callbacks`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        val rowsFirst = MutableStateFlow(
            listOf(sampleDownloadEntity(itemId = "item-1", title = "First", accountId = "user-1"))
        )
        val rowsSecond = MutableStateFlow(
            listOf(sampleDownloadEntity(itemId = "item-2", title = "Second", accountId = "user-2"))
        )
        gateway.observeProvider = { session ->
            if (session.userId == "user-1") rowsFirst else rowsSecond
        }
        val firstSyncStarted = CompletableDeferred<Unit>()
        val releaseFirstSync = CompletableDeferred<Unit>()
        gateway.syncHandler = { session ->
            if (session.userId == "user-1") {
                firstSyncStarted.complete(Unit)
                releaseFirstSync.await()
            }
            syncSuccess()
        }
        val session = FakeSessionGateway()
        val viewModel = downloadsViewModel(gateway, session)
        firstSyncStarted.await()

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        val second = viewModel.uiState.awaitState {
            val loaded = it.content as? DownloadsContentState.Loaded
            loaded != null && loaded.items.singleOrNull()?.title == "Second"
        }
        assertTrue(
            (second.content as DownloadsContentState.Loaded).items.none {
                it.title == "First"
            }
        )

        releaseFirstSync.complete(Unit)
        withContext(Dispatchers.Default) { delay(100) }
        val current = viewModel.uiState.value.content as DownloadsContentState.Loaded
        assertEquals(listOf("Second"), current.items.map { it.title })
        assertEquals("user-2", gateway.observeSessions.last().userId)
    }

    @Test
    fun `stale action result from previous account cannot publish into new account`() = runTest {
        val gateway = FakeOfflineDownloadsGateway()
        gateway.rows.value = listOf(
            sampleDownloadEntity(
                localState = DownloadLocalState.QUEUED,
                serverStatus = DownloadServerStatus.PREPARING
            )
        )
        val actionStarted = CompletableDeferred<Unit>()
        val releaseAction = CompletableDeferred<Unit>()
        gateway.cancelHandler = { _, itemId, _ ->
            actionStarted.complete(Unit)
            releaseAction.await()
            OfflineDownloadActionOutcome.Failure(
                OfflineDownloadFailure.Api(MarinerError.Server(500, "stale"))
            )
        }
        gateway.observeProvider = { session ->
            if (session.userId == "user-1") gateway.rows else MutableStateFlow(emptyList())
        }
        val session = FakeSessionGateway()
        val viewModel = downloadsViewModel(gateway, session)
        viewModel.uiState.awaitState { it.content is DownloadsContentState.Loaded }
        viewModel.cancel("item-1")
        actionStarted.await()

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        viewModel.uiState.awaitState {
            it.content == DownloadsContentState.Empty && !it.isRefreshing
        }
        releaseAction.complete(Unit)
        withContext(Dispatchers.Default) { delay(100) }

        assertNull(viewModel.uiState.value.actionError)
        assertFalse("item-1" in viewModel.uiState.value.busyItemIds)
    }

    private suspend fun awaitCondition(condition: () -> Boolean) {
        withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                while (!condition()) delay(10)
            }
        }
    }
}
