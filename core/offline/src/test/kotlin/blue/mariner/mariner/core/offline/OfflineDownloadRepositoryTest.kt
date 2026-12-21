package blue.mariner.mariner.core.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineDownloadRepositoryTest {
    private lateinit var database: OfflineDatabase
    private lateinit var root: File
    private var now = 1_000L
    private lateinit var fileStore: OfflineFileStore
    private lateinit var repository: OfflineDownloadRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, OfflineDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        root = Files.createTempDirectory("offline-repo").toFile()
        now = 1_000L
        fileStore = OfflineFileStore(root, clock = { now })
        repository = OfflineDownloadRepository(
            database = database,
            fileStore = fileStore,
            clock = { now },
            stagingMaxAgeMillis = 0L
        )
    }

    @After
    fun tearDown() {
        database.close()
        root.deleteRecursively()
    }

    @Test
    fun `server metadata, progress and local states update in place`() = runTest {
        repository.upsertServerDownload(
            metadata(
                itemId = "item-1",
                downloadId = "download-1",
                serverStatus = DownloadServerStatus.PREPARING,
                expectedSizeBytes = 100,
                finalSizeBytes = 0,
                progress = DownloadProgress(
                    done = 10,
                    total = 100,
                    percent = 10.0,
                    rate = 2.5,
                    unit = "bytes"
                ),
                waitingReason = "playback_active",
                expiresAt = 9_000
            )
        )

        val queued = requireNotNull(repository.findItem("server-a", "account-1", "item-1"))
        assertEquals("download-1", queued.downloadId)
        assertEquals("mp4", queued.container)
        assertEquals("h264", queued.videoCodec)
        assertEquals("aac", queued.audioCodec)
        assertEquals("720p", queued.tierName)
        assertEquals(100L, queued.expectedSizeBytes)
        assertEquals(10L, queued.progressDone)
        assertEquals("playback_active", queued.waitingReason)
        assertEquals(DownloadLocalState.QUEUED, queued.localState)

        assertTrue(
            repository.updateProgress(
                "server-a",
                "account-1",
                "item-1",
                DownloadProgress(done = 55, total = 100, percent = 55.0, unit = "bytes")
            )
        )
        assertEquals(
            55L,
            repository.findItem("server-a", "account-1", "item-1")?.progressDone
        )

        val ready = repository.updateServerState(
            serverKey = "server-a",
            accountId = "account-1",
            itemId = "item-1",
            serverStatus = DownloadServerStatus.READY,
            readyAt = 2_000L,
            expiresAt = 10_000L
        )
        assertEquals(DownloadServerStatus.READY, ready?.serverStatus)
        assertEquals(10_000L, ready?.expiresAt)
        assertEquals(2_000L, ready?.readyAt)

        val failed = repository.updateLocalState(
            "server-a",
            "account-1",
            "item-1",
            DownloadLocalState.FAILED,
            error = OfflineDownloadErrorCodes.DOWNLOAD_FAILED
        )
        assertEquals(DownloadLocalState.FAILED, failed?.localState)
        assertEquals(OfflineDownloadErrorCodes.DOWNLOAD_FAILED, failed?.error)

        repository.updateLocalState(
            "server-a",
            "account-1",
            "item-1",
            DownloadLocalState.DELETING
        )
        val resurrected = repository.updateLocalState(
            "server-a",
            "account-1",
            "item-1",
            DownloadLocalState.READY
        )
        assertEquals(DownloadLocalState.DELETING, resurrected?.localState)
        assertNotNull(resurrected?.deletionRequestedAt)
    }

    @Test
    fun `ready copies are account isolated and atomically readable`() = runTest {
        val bytes = byteArrayOf(7, 8, 9)
        publishReady("server-a", "account-1", "item-1", "download-1", bytes)
        publishReady("server-b", "account-1", "item-1", "download-2", bytes)
        publishReady("server-a", "account-2", "item-1", "download-3", bytes)

        assertEquals(
            "download-1",
            repository.lookupLocalCopy("server-a", "account-1", "item-1")?.downloadId
        )
        assertEquals(
            "download-2",
            repository.lookupLocalCopy("server-b", "account-1", "item-1")?.downloadId
        )
        assertEquals(
            "download-3",
            repository.lookupLocalCopyByDownloadId(
                "server-a",
                "account-2",
                "download-3"
            )?.downloadId
        )
        assertNull(repository.lookupLocalCopyByDownloadId("server-b", "account-1", "download-1"))

        val copy = requireNotNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        assertEquals(3L, copy.sizeBytes)
        assertTrue(copy.relativePath.startsWith("item-1/media-download-1.mp4"))
        assertTrue(
            OfflineStoragePaths.isWithin(
                fileStore.accountDirectory("server-a", "account-1"),
                copy.file
            )
        )
        assertArrayEquals(bytes, repository.readLocalBytes("server-a", "account-1", "item-1"))

        assertEquals(
            listOf("download-1"),
            repository.listDownloads("server-a", "account-1").map { it.downloadId }
        )
        assertEquals(
            listOf("download-1"),
            repository.observeDownloads("server-a", "account-1").first().map { it.downloadId }
        )
    }

    @Test
    fun `new download id replaces old local copy and resets local state`() = runTest {
        val old = publishReady(
            "server-a",
            "account-1",
            "item-1",
            "download-1",
            byteArrayOf(1, 2)
        )
        val oldFile = requireNotNull(
            repository.lookupLocalCopy("server-a", "account-1", "item-1")?.file
        )
        assertTrue(oldFile.exists())

        val replacement = repository.upsertServerDownload(
            metadata(
                itemId = "item-1",
                downloadId = "download-2",
                serverStatus = DownloadServerStatus.QUEUED,
                expectedSizeBytes = 50,
                finalSizeBytes = 0
            )
        )

        assertEquals("download-2", replacement.downloadId)
        assertEquals(DownloadLocalState.QUEUED, replacement.localState)
        assertEquals("", replacement.relativePath)
        assertFalse(oldFile.exists())
        assertNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        assertEquals(old.createdAt, replacement.createdAt)
    }

    @Test
    fun `restore returns ready copies and reconciles missing expired failed and stale rows`() =
        runTest {
            val valid = publishReady(
                "server-a",
                "account-1",
                "item-1",
                "download-1",
                byteArrayOf(1, 2, 3),
                expiresAt = 9_000L
            )
            publishReady(
                "server-a",
                "account-1",
                "item-2",
                "download-2",
                byteArrayOf(4, 5),
                expiresAt = 9_000L
            )
            val missingFile = requireNotNull(
                repository.lookupLocalCopy("server-a", "account-1", "item-2")?.file
            )
            assertTrue(missingFile.delete())
            publishReady(
                "server-a",
                "account-1",
                "item-3",
                "download-3",
                byteArrayOf(6),
                expiresAt = 500L
            )
            val expiredFile = requireNotNull(
                repository.lookupLocalCopy("server-a", "account-1", "item-3")?.file
            )

            repository.upsertServerDownload(
                metadata(
                    itemId = "item-4",
                    downloadId = "download-4",
                    serverStatus = DownloadServerStatus.FAILED,
                    expectedSizeBytes = 10,
                    finalSizeBytes = 0,
                    error = "prepare_failed"
                )
            )

            repository.upsertServerDownload(
                metadata(
                    itemId = "item-5",
                    downloadId = "download-5",
                    serverStatus = DownloadServerStatus.READY,
                    expectedSizeBytes = 3,
                    finalSizeBytes = 3
                )
            )
            val stale = requireNotNull(
                repository.beginDownload(
                    "server-a",
                    "account-1",
                    "item-5",
                    "download-5",
                    "mp4"
                )
            )
            stale.stagedFile.stagingFile.writeBytes(byteArrayOf(1, 2, 3))
            stale.stagedFile.stagingFile.setLastModified(now)

            publishReady(
                "server-a",
                "account-1",
                "item-6",
                "download-6",
                byteArrayOf(7, 7),
                expiresAt = 9_000L
            )
            val serverFailedFile = requireNotNull(
                repository.lookupLocalCopy("server-a", "account-1", "item-6")?.file
            )
            repository.updateServerState(
                "server-a",
                "account-1",
                "item-6",
                DownloadServerStatus.FAILED,
                error = "server_failed"
            )

            val restored = repository.restoreLocalCatalogue("server-a", "account-1")

            assertEquals(listOf("item-1"), restored.ready.map { it.itemId })
            assertEquals(valid.relativePath, restored.ready.single().relativePath)
            assertTrue(
                restored.removedItemIds.containsAll(listOf("item-2", "item-3", "item-5", "item-6"))
            )
            assertTrue(restored.removedItemIds.contains("item-2"))
            assertFalse(restored.pendingPurge)
            assertTrue(restored.pendingDeletionItemIds.isEmpty())
            assertNull(repository.findItem("server-a", "account-1", "item-2"))
            assertNull(repository.findItem("server-a", "account-1", "item-3"))
            assertFalse(expiredFile.exists())
            assertFalse(stale.stagedFile.stagingFile.exists())
            val interrupted = repository.findItem("server-a", "account-1", "item-5")
            assertEquals(DownloadLocalState.FAILED, interrupted?.localState)
            assertEquals(OfflineDownloadErrorCodes.INTERRUPTED, interrupted?.error)
            val serverFailed = repository.findItem("server-a", "account-1", "item-6")
            assertEquals(DownloadLocalState.FAILED, serverFailed?.localState)
            assertEquals(OfflineDownloadErrorCodes.SERVER_FAILED, serverFailed?.error)
            assertFalse(serverFailedFile.exists())
            val failed = repository.findItem("server-a", "account-1", "item-4")
            assertEquals(DownloadLocalState.FAILED, failed?.localState)
            assertNotNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
            assertNotNull(
                repository.lookupLocalCopy("server-a", "account-1", "item-1")?.file?.exists()
            )
        }

    private suspend fun publishReady(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String,
        bytes: ByteArray,
        expiresAt: Long? = null
    ): OfflineDownloadEntity {
        repository.upsertServerDownload(
            metadata(
                serverKey = serverKey,
                accountId = accountId,
                itemId = itemId,
                downloadId = downloadId,
                serverStatus = DownloadServerStatus.READY,
                expectedSizeBytes = bytes.size.toLong(),
                finalSizeBytes = bytes.size.toLong(),
                expiresAt = expiresAt
            )
        )
        val active = requireNotNull(
            repository.beginDownload(
                serverKey,
                accountId,
                itemId,
                downloadId,
                "mp4"
            )
        )
        active.stagedFile.stagingFile.writeBytes(bytes)
        val committed = requireNotNull(repository.commitStagedDownload(active))
        return requireNotNull(
            repository.publishCommittedDownload(
                serverKey = serverKey,
                accountId = accountId,
                itemId = itemId,
                downloadId = downloadId,
                relativePath = committed.relativePath,
                finalSizeBytes = committed.sizeBytes
            )
        )
    }

    private fun metadata(
        serverKey: String = "server-a",
        accountId: String = "account-1",
        itemId: String,
        downloadId: String,
        serverStatus: DownloadServerStatus,
        expectedSizeBytes: Long = 0,
        finalSizeBytes: Long = 0,
        progress: DownloadProgress = DownloadProgress(),
        waitingReason: String? = null,
        error: String? = null,
        expiresAt: Long? = null,
        readyAt: Long? = null
    ) = OfflineDownloadMetadata(
        serverKey = serverKey,
        accountId = accountId,
        itemId = itemId,
        downloadId = downloadId,
        title = "Title $itemId",
        container = "mp4",
        videoCodec = "h264",
        audioCodec = "aac",
        serverStatus = serverStatus,
        tierName = "720p",
        expectedSizeBytes = expectedSizeBytes,
        finalSizeBytes = finalSizeBytes,
        progress = progress,
        waitingReason = waitingReason,
        error = error,
        readyAt = readyAt,
        expiresAt = expiresAt
    )
}
