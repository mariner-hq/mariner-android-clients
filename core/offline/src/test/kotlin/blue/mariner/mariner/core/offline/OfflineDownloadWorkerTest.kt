package blue.mariner.mariner.core.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Data
import androidx.work.ListenableWorker
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineDownloadWorkerTest {
    private lateinit var database: OfflineDatabase
    private lateinit var root: File
    private lateinit var fileStore: OfflineFileStore
    private lateinit var repository: OfflineDownloadRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, OfflineDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        root = Files.createTempDirectory("offline-worker").toFile()
        fileStore = OfflineFileStore(root)
        repository = OfflineDownloadRepository(database, fileStore)
    }

    @After
    fun tearDown() {
        database.close()
        root.deleteRecursively()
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
            FakeRuntime(repository, finalTransport, FakeOwnership())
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
            FakeRuntime(repository, crashTransport, FakeOwnership())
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
            FakeRuntime(repository, shortTransport, FakeOwnership())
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
        val runtime = FakeRuntime(repository, transport, FakeOwnership())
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
        var calls = 0
        val preRevoked = FakeOwnership {
            calls += 1
            false
        }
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

        var revokeCalls = 0
        val revokedDuringTransfer = FakeOwnership {
            revokeCalls += 1
            revokeCalls == 1
        }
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
        var publishRaceCalls = 0
        val revokedBeforePublish = FakeOwnership {
            publishRaceCalls += 1
            publishRaceCalls <= 2
        }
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
        var afterPublishCalls = 0
        val revokedAfterPublish = FakeOwnership {
            afterPublishCalls += 1
            afterPublishCalls <= 3
        }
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

    private suspend fun publishedFileCount(itemId: String): Int {
        val accountDir = fileStore.accountDirectory("server-a", "account-1")
        val itemDir = OfflineStoragePaths.itemDirectory(accountDir, itemId)
        return itemDir.listFiles().orEmpty().count { it.isFile && !it.name.startsWith(".staging-") }
    }

    private suspend fun createQueued(itemId: String, downloadId: String, bytes: Int) {
        repository.upsertServerDownload(
            OfflineDownloadMetadata(
                serverKey = "server-a",
                accountId = "account-1",
                itemId = itemId,
                downloadId = downloadId,
                title = "Title $itemId",
                container = "mp4",
                videoCodec = "h264",
                audioCodec = "aac",
                serverStatus = DownloadServerStatus.READY,
                expectedSizeBytes = bytes.toLong(),
                finalSizeBytes = bytes.toLong()
            )
        )
    }

    private fun workRequest(itemId: String, downloadId: String) = DownloadWorkRequest(
        serverKey = "server-a",
        accountId = "account-1",
        itemId = itemId,
        downloadId = downloadId,
        container = "mp4"
    )

    private class FakeOwnership(private val responder: (Int) -> Boolean = { true }) :
        DownloadSessionOwnership {
        var calls = 0

        override suspend fun isActive(serverKey: String, accountId: String): Boolean {
            calls += 1
            return responder(calls)
        }
    }

    private class FakeRuntime(
        override val repository: OfflineDownloadRepository,
        override val transport: DownloadFileTransport,
        override val sessionOwnership: DownloadSessionOwnership
    ) : DownloadWorkRuntime
}
