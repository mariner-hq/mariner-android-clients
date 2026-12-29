package blue.mariner.mariner.core.offline

import androidx.work.Data
import androidx.work.ListenableWorker
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class OfflineDownloadWorkerTest : OfflineRepositoryFixture() {
    @Test
    fun `runtime registry installs and clears the active runtime`() {
        assertNull(DownloadWorkRuntimeRegistry.current())
        val runtime = FakeRuntime(repository, DownloadFileTransport { _, _, _ -> 0L })
        DownloadWorkRuntimeRegistry.install(runtime)
        try {
            assertNotNull(DownloadWorkRuntimeRegistry.current())
            assertTrue(DownloadWorkRuntimeRegistry.current() === runtime)
        } finally {
            DownloadWorkRuntimeRegistry.clear()
        }
        assertNull(DownloadWorkRuntimeRegistry.current())
    }

    @Test
    fun `worker retries when runtime is unavailable and rejects invalid input`() = runTest {
        val request = workRequest("item-1", "download-1")

        assertEquals(
            ListenableWorker.Result.retry(),
            OfflineDownloadWorker.runWork(
                runtimeProvider = { null },
                input = request.toWorkData(),
                isCancelled = { false }
            )
        )
        assertEquals(
            ListenableWorker.Result.failure(
                OfflineDownloadWorker.errorData("invalid_request")
            ),
            OfflineDownloadWorker.runWork(
                runtimeProvider = { null },
                input = Data.EMPTY,
                isCancelled = { false }
            )
        )
    }

    @Test
    fun `worker stages commits and publishes a verified ready copy`() = runTest {
        createQueued("item-1", "download-1", 4)
        val ownership = FakeOwnership()
        var stagedDestination: File? = null
        var lastRequest: DownloadTransportRequest? = null
        val progressSeen = mutableListOf<Long>()
        val transport = DownloadFileTransport { request, destination, onProgress ->
            lastRequest = request
            stagedDestination = destination
            destination.writeBytes(byteArrayOf(1, 2))
            onProgress(DownloadTransferProgress(2, 4, 50.0, 10.0))
            progressSeen.add(2L)
            destination.appendBytes(byteArrayOf(3, 4))
            onProgress(DownloadTransferProgress(4, 4, 100.0, 10.0))
            progressSeen.add(4L)
            4L
        }
        val runtime = FakeRuntime(repository, transport, ownership)
        val request = workRequest("item-1", "download-1")

        val outcome = DownloadWorkExecutor(runtime).execute(request)

        assertTrue(outcome is DownloadWorkOutcome.Completed)
        val row = requireNotNull(repository.findItem("server-a", "account-1", "item-1"))
        assertEquals(DownloadLocalState.READY, row.localState)
        assertEquals(DownloadServerStatus.READY, row.serverStatus)
        assertEquals(4L, row.finalSizeBytes)
        assertEquals(4L, row.sizeBytes)
        assertEquals("", row.error)
        assertEquals(100.0, row.progressPercent ?: 0.0, 0.0)
        assertTrue(row.relativePath.startsWith("item-1/media-download-1.mp4"))
        assertTrue(requireNotNull(stagedDestination).name.startsWith(".staging-"))
        assertEquals("download-1", lastRequest?.downloadId)
        assertEquals(4L, lastRequest?.expectedSizeBytes)
        val copy = requireNotNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), copy.file.readBytes())
        assertArrayEquals(
            byteArrayOf(1, 2, 3, 4),
            repository.readLocalBytes("server-a", "account-1", "item-1")
        )
        assertEquals(listOf(2L, 4L), progressSeen)
        assertTrue(ownership.calls >= 3)
        val accountDir = fileStore.accountDirectory("server-a", "account-1")
        val itemDir = OfflineStoragePaths.itemDirectory(accountDir, "item-1")
        assertEquals(0, itemDir.listFiles().orEmpty().count { it.name.startsWith(".staging-") })
    }

    @Test
    fun `transport failures mark failed retry or final and remove staging`() = runTest {
        createQueued("item-1", "download-1", 4)
        val retryOwnership = FakeOwnership()
        val retryTransport = DownloadFileTransport { _, destination, _ ->
            destination.writeBytes(byteArrayOf(1, 2))
            throw DownloadTransferException("network", retryable = true)
        }
        val retryOutcome = DownloadWorkExecutor(
            FakeRuntime(repository, retryTransport, retryOwnership)
        ).execute(workRequest("item-1", "download-1"))
        assertEquals(DownloadWorkOutcome.Retry("network"), retryOutcome)
        val retryRow = requireNotNull(repository.findItem("server-a", "account-1", "item-1"))
        assertEquals(DownloadLocalState.FAILED, retryRow.localState)
        assertEquals("network", retryRow.error)
        assertNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))

        createQueued("item-2", "download-2", 4)
        val finalTransport = DownloadFileTransport { _, _, _ ->
            throw DownloadTransferException("http_403", retryable = false)
        }
        val finalOutcome = DownloadWorkExecutor(
            FakeRuntime(repository, finalTransport)
        ).execute(workRequest("item-2", "download-2"))
        assertEquals(DownloadWorkOutcome.Failed("http_403"), finalOutcome)
        assertEquals(
            "http_403",
            repository.findItem("server-a", "account-1", "item-2")?.error
        )

        createQueued("item-3", "download-3", 4)
        val crashTransport = DownloadFileTransport { _, _, _ ->
            throw IOException("boom")
        }
        val crashOutcome = DownloadWorkExecutor(
            FakeRuntime(repository, crashTransport)
        ).execute(workRequest("item-3", "download-3"))
        assertEquals(
            DownloadWorkOutcome.Failed(OfflineDownloadErrorCodes.DOWNLOAD_FAILED),
            crashOutcome
        )
        assertEquals(
            OfflineDownloadErrorCodes.DOWNLOAD_FAILED,
            repository.findItem("server-a", "account-1", "item-3")?.error
        )

        createQueued("item-4", "download-4", 4)
        val shortTransport = DownloadFileTransport { _, destination, _ ->
            destination.writeBytes(byteArrayOf(1))
            1L
        }
        val mismatchOutcome = DownloadWorkExecutor(
            FakeRuntime(repository, shortTransport)
        ).execute(workRequest("item-4", "download-4"))
        assertEquals(
            DownloadWorkOutcome.Failed(OfflineDownloadErrorCodes.SIZE_MISMATCH),
            mismatchOutcome
        )
        assertEquals(
            OfflineDownloadErrorCodes.SIZE_MISMATCH,
            repository.findItem("server-a", "account-1", "item-4")?.error
        )
        for (itemId in listOf("item-1", "item-2", "item-3", "item-4")) {
            val accountDir = fileStore.accountDirectory("server-a", "account-1")
            val itemDir = OfflineStoragePaths.itemDirectory(accountDir, itemId)
            assertEquals(0, itemDir.listFiles().orEmpty().count { it.isFile })
            assertNull(repository.lookupLocalCopy("server-a", "account-1", itemId))
        }
    }

    @Test
    fun `cancelled worker removes staging and does not publish`() = runTest {
        createQueued("item-1", "download-1", 4)
        val started = CompletableDeferred<Unit>()
        val transport = DownloadFileTransport { _, destination, _ ->
            destination.writeBytes(byteArrayOf(1, 2))
            started.complete(Unit)
            awaitCancellation()
        }
        val runtime = FakeRuntime(repository, transport)
        val executor = DownloadWorkExecutor(runtime)
        val job = launch { executor.execute(workRequest("item-1", "download-1")) }

        started.await()
        job.cancelAndJoin()

        assertTrue(job.isCancelled)
        val row = requireNotNull(repository.findItem("server-a", "account-1", "item-1"))
        assertEquals(DownloadLocalState.FAILED, row.localState)
        assertEquals(OfflineDownloadErrorCodes.CANCELLED, row.error)
        assertNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        val accountDir = fileStore.accountDirectory("server-a", "account-1")
        val itemDir = OfflineStoragePaths.itemDirectory(accountDir, "item-1")
        assertEquals(0, itemDir.listFiles().orEmpty().count { it.isFile })
    }

    @Test
    fun `worker rejects stale or revoked sessions before start and around commit`() = runTest {
        createQueued("item-1", "download-1", 3)
        val preRevoked = FakeOwnership { false }
        var transportCalls = 0
        val recordingTransport = DownloadFileTransport { _, destination, _ ->
            transportCalls += 1
            destination.writeBytes(byteArrayOf(1, 2, 3))
            3L
        }
        val beforeStart = DownloadWorkExecutor(
            FakeRuntime(repository, recordingTransport, preRevoked)
        ).execute(workRequest("item-1", "download-1"))
        assertTrue(beforeStart is DownloadWorkOutcome.StaleSession)
        assertEquals(0, transportCalls)
        assertEquals(
            DownloadLocalState.QUEUED,
            repository.findItem("server-a", "account-1", "item-1")?.localState
        )
        assertNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))

        val revokedDuringTransfer = FakeOwnership { it == 1 }
        val duringTransfer = DownloadWorkExecutor(
            FakeRuntime(repository, recordingTransport, revokedDuringTransfer)
        ).execute(workRequest("item-1", "download-1"))
        assertTrue(duringTransfer is DownloadWorkOutcome.StaleSession)
        assertEquals(
            OfflineDownloadErrorCodes.SESSION_INACTIVE,
            repository.findItem("server-a", "account-1", "item-1")?.error
        )
        assertNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        assertEquals(0, publishedFileCount("item-1"))

        createQueued("item-2", "download-2", 3)
        val revokedBeforePublish = FakeOwnership { it <= 2 }
        val beforePublish = DownloadWorkExecutor(
            FakeRuntime(repository, recordingTransport, revokedBeforePublish)
        ).execute(workRequest("item-2", "download-2"))
        assertTrue(beforePublish is DownloadWorkOutcome.StaleSession)
        assertEquals(
            OfflineDownloadErrorCodes.SESSION_INACTIVE,
            repository.findItem("server-a", "account-1", "item-2")?.error
        )
        assertNull(repository.lookupLocalCopy("server-a", "account-1", "item-2"))
        assertEquals(0, publishedFileCount("item-2"))

        createQueued("item-3", "download-3", 3)
        val revokedAfterPublish = FakeOwnership { it <= 3 }
        val afterPublish = DownloadWorkExecutor(
            FakeRuntime(repository, recordingTransport, revokedAfterPublish)
        ).execute(workRequest("item-3", "download-3"))
        assertTrue(afterPublish is DownloadWorkOutcome.StaleSession)
        assertEquals(
            OfflineDownloadErrorCodes.SESSION_INACTIVE,
            repository.findItem("server-a", "account-1", "item-3")?.error
        )
        assertNull(repository.lookupLocalCopy("server-a", "account-1", "item-3"))
        assertEquals(0, publishedFileCount("item-3"))
    }

    @Test
    fun `restore and same rendition refresh preserve a running transfer`() = runTest {
        createQueued("item-1", "download-1", 2)
        val transport = DownloadFileTransport { _, destination, _ ->
            destination.writeBytes(byteArrayOf(1, 2))
            assertTrue(destination.setLastModified(1))
            now += OfflineDownloadRepository.DEFAULT_STAGING_MAX_AGE_MILLIS
            val restored = repository.restoreLocalCatalogue("server-a", "account-1")
            assertTrue(restored.removedItemIds.isEmpty())
            assertTrue(destination.exists())
            repository.updateLocalState(
                "server-a",
                "account-1",
                "item-1",
                DownloadLocalState.QUEUED
            )
            2L
        }
        val executor = DownloadWorkExecutor(FakeRuntime(repository, transport))
        val request = workRequest("item-1", "download-1")
        assertTrue(executor.execute(request) is DownloadWorkOutcome.Completed)
        assertEquals(
            DownloadWorkOutcome.Failed(DownloadWorkExecutor.ERROR_STALE_REQUEST),
            executor.execute(request)
        )
        assertArrayEquals(
            byteArrayOf(1, 2),
            repository.readLocalBytes("server-a", "account-1", "item-1")
        )
    }

    @Test
    fun `late progress and retryable failure cannot touch a replacement rendition`() = runTest {
        createQueued("item-1", "download-1", 2)
        val transport = DownloadFileTransport { _, destination, progress ->
            destination.writeBytes(byteArrayOf(1))
            createQueued("item-1", "download-2", 4)
            progress(DownloadTransferProgress(1, 2, 50.0, 10.0))
            throw DownloadTransferException("network", retryable = true)
        }
        val outcome = DownloadWorkExecutor(FakeRuntime(repository, transport))
            .execute(workRequest("item-1", "download-1"))

        assertEquals(DownloadWorkOutcome.Failed(DownloadWorkExecutor.ERROR_STALE_REQUEST), outcome)
        val row = requireNotNull(repository.findItem("server-a", "account-1", "item-1"))
        assertEquals("download-2", row.downloadId)
        assertEquals(DownloadLocalState.QUEUED, row.localState)
        assertEquals(0L, row.progressDone)
        assertTrue(root.walk().none { it.isFile })
    }

    @Test
    fun `same id retry owns the final path when the first worker loses its session`() = runTest {
        createQueued("item-1", "download-1", 2)
        val request = workRequest("item-1", "download-1")
        val transport = DownloadFileTransport { _, destination, _ ->
            destination.writeBytes(byteArrayOf(1, 2))
            2L
        }
        val replacement = DownloadFileTransport { _, destination, _ ->
            destination.writeBytes(byteArrayOf(3, 4))
            2L
        }
        val ownership = FakeOwnership { call ->
            if (call == 3) {
                val retry = DownloadWorkExecutor(FakeRuntime(repository, replacement))
                assertTrue(retry.execute(request) is DownloadWorkOutcome.Completed)
                false
            } else {
                true
            }
        }
        val first = DownloadWorkExecutor(FakeRuntime(repository, transport, ownership))
        assertEquals(
            DownloadWorkOutcome.Failed(DownloadWorkExecutor.ERROR_STALE_REQUEST),
            first.execute(request)
        )
        assertArrayEquals(
            byteArrayOf(3, 4),
            repository.readLocalBytes("server-a", "account-1", "item-1")
        )
        assertEquals(1, root.walk().count { it.isFile })
    }

    @Test
    fun `purge between rename and publication removes unpublished bytes`() = runTest {
        createQueued("item-1", "download-1", 2)
        val transport = DownloadFileTransport { _, destination, _ ->
            destination.writeBytes(byteArrayOf(1, 2))
            2L
        }
        val ownership = FakeOwnership { call ->
            if (call == 3) {
                assertEquals(1, publishedFileCount("item-1"))
                assertNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
                assertTrue(repository.purgeAccount("server-a", "account-1").complete)
                assertEquals(0, publishedFileCount("item-1"))
                createQueued("item-1", "download-1", 2)
            }
            true
        }
        val executor = DownloadWorkExecutor(FakeRuntime(repository, transport, ownership))
        assertEquals(
            DownloadWorkOutcome.Failed(DownloadWorkExecutor.ERROR_STALE_REQUEST),
            executor.execute(workRequest("item-1", "download-1"))
        )
        val recreated = requireNotNull(repository.findItem("server-a", "account-1", "item-1"))
        assertEquals(DownloadLocalState.QUEUED, recreated.localState)
        assertEquals("", recreated.error)
    }

    private suspend fun publishedFileCount(itemId: String): Int {
        val accountDir = fileStore.accountDirectory("server-a", "account-1")
        val itemDir = OfflineStoragePaths.itemDirectory(accountDir, itemId)
        return itemDir.listFiles().orEmpty().count { it.isFile && !it.name.startsWith(".staging-") }
    }

    private suspend fun createQueued(itemId: String, downloadId: String, bytes: Int) {
        repository.upsertServerDownload(
            metadata(
                itemId = itemId,
                downloadId = downloadId,
                serverStatus = DownloadServerStatus.READY,
                expectedSizeBytes = bytes.toLong(),
                finalSizeBytes = bytes.toLong()
            )
        )
    }
}
