package blue.mariner.mariner.core.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.After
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
class OfflineDownloadPurgeTest {
    private lateinit var database: OfflineDatabase
    private lateinit var root: File
    private var now = 2_000L
    private lateinit var fileStore: OfflineFileStore
    private lateinit var repository: OfflineDownloadRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, OfflineDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        root = Files.createTempDirectory("offline-purge").toFile()
        now = 2_000L
        fileStore = OfflineFileStore(root, clock = { now })
        repository = OfflineDownloadRepository(
            database = database,
            fileStore = fileStore,
            clock = { now }
        )
    }

    @After
    fun tearDown() {
        database.close()
        root.deleteRecursively()
    }

    @Test
    fun `account purge removes files staging and rows without touching other accounts`() = runTest {
        publishReady("server-a", "account-1", "item-1", "download-1", byteArrayOf(1, 2))
        publishReady("server-a", "account-2", "item-1", "download-2", byteArrayOf(3, 4))
        val copy = requireNotNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        val otherCopy = requireNotNull(
            repository.lookupLocalCopy("server-a", "account-2", "item-1")
        )
        val staging = fileStore.createStaging(
            serverKey = "server-a",
            accountId = "account-1",
            itemId = "item-2",
            downloadId = "download-9",
            container = "mp4"
        )
        val cleaned = mutableListOf<String>()
        val cleaner = OfflineRemoteDownloadCleaner { _, _, rows ->
            cleaned.addAll(rows.map { it.itemId })
            true
        }

        val outcome = repository.purgeAccount("server-a", "account-1", cleaner)

        assertTrue(outcome.complete)
        assertFalse(outcome.localCleanupPending)
        assertFalse(outcome.remoteCleanupPending)
        assertEquals(listOf("item-1"), cleaned)
        assertTrue(repository.listDownloads("server-a", "account-1").isEmpty())
        assertNull(database.purgeRequests().find("server-a", "account-1"))
        assertFalse(copy.file.exists())
        assertFalse(staging.stagingFile.exists())
        assertTrue(otherCopy.file.exists())
        assertNotNull(repository.lookupLocalCopy("server-a", "account-2", "item-1"))
    }

    @Test
    fun `failed local purge stays pending and retry cannot resurrect copies`() = runTest {
        publishReady("server-a", "account-1", "item-1", "download-1", byteArrayOf(5, 6))
        val copy = requireNotNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        val obstacle = copy.file
        assertTrue(obstacle.delete())
        assertTrue(obstacle.mkdir())
        assertTrue(obstacle.isDirectory)

        val first = repository.purgeAccount("server-a", "account-1")

        assertFalse(first.complete)
        assertTrue(first.localCleanupPending)
        assertFalse(first.remoteCleanupPending)
        val marker = requireNotNull(database.purgeRequests().find("server-a", "account-1"))
        assertTrue(marker.localCleanupPending)
        assertEquals(
            DownloadLocalState.DELETING,
            markerRow("server-a", "account-1", "item-1").localState
        )
        assertNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        assertNull(repository.readLocalBytes("server-a", "account-1", "item-1"))

        val restoredWhilePending = repository.restoreLocalCatalogue("server-a", "account-1")
        assertTrue(restoredWhilePending.ready.isEmpty())
        assertTrue(restoredWhilePending.pendingPurge)
        assertEquals(listOf("item-1"), restoredWhilePending.pendingDeletionItemIds)
        assertNull(
            repository.updateLocalState(
                "server-a",
                "account-1",
                "item-1",
                DownloadLocalState.READY
            )
        )

        assertTrue(obstacle.delete())
        val retried = repository.retryPendingDeletions()

        assertEquals(0, retried.pendingPurges)
        assertEquals(0, retried.pendingItems)
        assertNull(database.purgeRequests().find("server-a", "account-1"))
        assertNull(repository.findItem("server-a", "account-1", "item-1"))
        val restored = repository.restoreLocalCatalogue("server-a", "account-1")
        assertTrue(restored.ready.isEmpty())
        assertFalse(restored.pendingPurge)
    }

    @Test
    fun `failed remote cleanup stays pending until cleaner succeeds`() = runTest {
        publishReady("server-a", "account-1", "item-1", "download-1", byteArrayOf(7, 8))
        val copy = requireNotNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        var attempts = 0
        val cleanedRows = mutableListOf<List<OfflineDownloadEntity>>()
        val cleaner = OfflineRemoteDownloadCleaner { _, _, rows ->
            attempts += 1
            cleanedRows.add(rows)
            attempts >= 2
        }

        val first = repository.purgeAccount("server-a", "account-1", cleaner)
        assertFalse(first.complete)
        assertTrue(first.remoteCleanupPending)
        assertFalse(first.localCleanupPending)
        assertFalse(copy.file.exists())
        assertNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        val pendingRow = markerRow("server-a", "account-1", "item-1")
        assertEquals(DownloadLocalState.DELETING, pendingRow.localState)
        assertEquals("", pendingRow.relativePath)
        val marker = requireNotNull(database.purgeRequests().find("server-a", "account-1"))
        assertTrue(marker.remoteCleanupPending)

        val restored = repository.restoreLocalCatalogue("server-a", "account-1")
        assertTrue(restored.ready.isEmpty())
        assertTrue(restored.pendingPurge)
        assertEquals(1, attempts)

        val retried = repository.retryPendingDeletions(cleaner)
        assertEquals(0, retried.pendingPurges)
        assertEquals(0, retried.pendingItems)
        assertEquals(2, attempts)
        assertEquals("download-1", cleanedRows.last().single().downloadId)
        assertNull(database.purgeRequests().find("server-a", "account-1"))
        assertNull(repository.findItem("server-a", "account-1", "item-1"))
    }

    @Test
    fun `individual delete failure and remote failure stay pending and retry`() = runTest {
        publishReady("server-a", "account-1", "item-1", "download-1", byteArrayOf(1))
        val copy = requireNotNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        val obstacle = copy.file
        assertTrue(obstacle.delete())
        assertTrue(obstacle.mkdir())

        val localFailed = repository.deleteDownload("server-a", "account-1", "item-1")
        assertFalse(localFailed.deleted)
        assertTrue(localFailed.pending)
        assertEquals(
            DownloadLocalState.DELETING,
            markerRow("server-a", "account-1", "item-1").localState
        )
        assertNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        val restored = repository.restoreLocalCatalogue("server-a", "account-1")
        assertTrue(restored.ready.isEmpty())
        assertEquals(listOf("item-1"), restored.pendingDeletionItemIds)
        assertTrue(obstacle.delete())
        assertEquals(0, repository.retryPendingDeletions().pendingItems)
        assertNull(repository.findItem("server-a", "account-1", "item-1"))

        publishReady("server-a", "account-1", "item-2", "download-2", byteArrayOf(2))
        val remoteFailed = repository.deleteDownload(
            "server-a",
            "account-1",
            "item-2",
            OfflineRemoteDownloadCleaner { _, _, _ -> false }
        )
        assertTrue(remoteFailed.pending)
        assertEquals(
            DownloadLocalState.DELETING,
            markerRow("server-a", "account-1", "item-2").localState
        )
        val retry = repository.retryPendingDeletions(
            OfflineRemoteDownloadCleaner { _, _, rows -> rows.single().itemId == "item-2" }
        )
        assertEquals(0, retry.pendingItems)
        assertNull(repository.findItem("server-a", "account-1", "item-2"))
    }

    @Test
    fun `sign-out purge coordinates queue cancellation before account purge`() = runTest {
        publishReady("server-a", "account-1", "item-1", "download-1", byteArrayOf(9))
        val events = mutableListOf<String>()
        val queue = RecordingQueue { events.add("cancel:$it") }
        var cleanerCalls = 0
        val cleaner = OfflineRemoteDownloadCleaner { _, _, _ ->
            events.add("cleanup")
            cleanerCalls += 1
            cleanerCalls > 1
        }
        val coordinator = OfflineDownloadCoordinator(repository, queue, cleaner)

        val first = coordinator.signOutPurge("server-a", "account-1")
        assertFalse(first.complete)
        assertTrue(first.remoteCleanupPending)
        assertEquals(
            listOf("cancel:server-a:account-1", "cleanup"),
            events
        )
        val restored = repository.restoreLocalCatalogue("server-a", "account-1")
        assertTrue(restored.ready.isEmpty())
        assertTrue(restored.pendingPurge)
        val retried = coordinator.retryPendingDeletions()
        assertEquals(0, retried.pendingPurges)
        assertEquals(listOf("cancel:server-a:account-1", "cleanup", "cleanup"), events)
        assertNull(repository.findItem("server-a", "account-1", "item-1"))
    }

    private suspend fun markerRow(
        serverKey: String,
        accountId: String,
        itemId: String
    ): OfflineDownloadEntity = requireNotNull(
        repository.findItem(serverKey, accountId, itemId)
    )

    private suspend fun publishReady(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String,
        bytes: ByteArray
    ): OfflineDownloadEntity {
        repository.upsertServerDownload(
            OfflineDownloadMetadata(
                serverKey = serverKey,
                accountId = accountId,
                itemId = itemId,
                downloadId = downloadId,
                title = "Title $itemId",
                container = "mp4",
                videoCodec = "h264",
                audioCodec = "aac",
                serverStatus = DownloadServerStatus.READY,
                expectedSizeBytes = bytes.size.toLong(),
                finalSizeBytes = bytes.size.toLong()
            )
        )
        val staged = requireNotNull(
            repository.beginDownload(serverKey, accountId, itemId, downloadId, "mp4")
        )
        staged.stagedFile.stagingFile.writeBytes(bytes)
        val committed = requireNotNull(repository.commitStagedDownload(staged))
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

    private class RecordingQueue(private val onCancelAccount: (String) -> Unit) :
        DownloadWorkQueue {
        override fun enqueue(request: DownloadWorkRequest): UUID = UUID.randomUUID()

        override fun retry(request: DownloadWorkRequest): UUID = UUID.randomUUID()

        override fun cancel(
            serverKey: String,
            accountId: String,
            itemId: String,
            downloadId: String
        ) = Unit

        override fun cancelAccount(serverKey: String, accountId: String) {
            onCancelAccount("$serverKey:$accountId")
        }

        override fun pruneFinishedWork() = Unit
    }
}
