package blue.mariner.mariner.core.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.flow.first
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
    fun `account purge removes files staging rows and resume locally`() = runTest {
        publishReady("server-a", "account-1", "item-1", "download-1", byteArrayOf(1, 2))
        publishReady("server-a", "account-2", "item-1", "download-2", byteArrayOf(3, 4))
        val copy = requireNotNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        val otherCopy = requireNotNull(
            repository.lookupLocalCopy("server-a", "account-2", "item-1")
        )
        repository.saveLocalPlaybackState("server-a", "account-1", "item-1", 10.0, 100.0)
        val staging = fileStore.createStaging(
            serverKey = "server-a",
            accountId = "account-1",
            itemId = "item-2",
            downloadId = "download-9",
            container = "mp4"
        )

        val outcome = repository.purgeAccount("server-a", "account-1")

        assertTrue(outcome.complete)
        assertFalse(outcome.localCleanupPending)
        assertFalse(outcome.remoteCleanupPending)
        assertTrue(repository.listDownloads("server-a", "account-1").isEmpty())
        assertNull(database.purgeRequests().find("server-a", "account-1"))
        assertFalse(repository.isPurgePending("server-a", "account-1"))
        assertNull(repository.readLocalResume("server-a", "account-1", "item-1"))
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
        assertFalse(marker.remoteCleanupPending)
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
    fun `purge marker blocks sync writes and prevents new download resurrection`() = runTest {
        publishReady("server-a", "account-1", "item-1", "download-1", byteArrayOf(7, 8))
        val copy = requireNotNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        val obstacle = copy.file
        assertTrue(obstacle.delete())
        assertTrue(obstacle.mkdir())

        val purge = repository.purgeAccount("server-a", "account-1")
        assertFalse(purge.complete)
        assertTrue(repository.isPurgePending("server-a", "account-1"))
        assertTrue(repository.observePurgePending("server-a", "account-1").first())

        val newMetadata = metadata("item-1", "download-2", DownloadServerStatus.READY, 4)
        assertNull(repository.upsertServerDownload(newMetadata))
        assertNull(
            repository.updateServerState(
                "server-a",
                "account-1",
                "item-1",
                DownloadServerStatus.PREPARING
            )
        )
        assertFalse(
            repository.updateProgress(
                "server-a",
                "account-1",
                "item-1",
                DownloadProgress(done = 2, total = 4, unit = "bytes")
            )
        )
        val row = markerRow("server-a", "account-1", "item-1")
        assertEquals("download-1", row.downloadId)
        assertEquals(DownloadLocalState.DELETING, row.localState)
        assertNotNull(database.purgeRequests().find("server-a", "account-1"))
        assertFalse(repository.isPurgePending("server-b", "account-1"))

        assertTrue(obstacle.delete())
        assertEquals(0, repository.retryPendingDeletions().pendingPurges)
        assertFalse(repository.isPurgePending("server-a", "account-1"))
        assertNull(repository.findItem("server-a", "account-1", "item-1"))

        val recreated = requireNotNull(repository.upsertServerDownload(newMetadata))
        assertEquals("download-2", recreated.downloadId)
        assertEquals(DownloadLocalState.QUEUED, recreated.localState)
    }

    @Test
    fun `explicit delete invokes remote cleaner best effort and keeps pending marker`() = runTest {
        publishReady("server-a", "account-1", "item-1", "download-1", byteArrayOf(1, 2))
        repository.saveLocalPlaybackState("server-a", "account-1", "item-1", 12.0, 100.0)
        var cleanerCalls = 0
        val deletingCleaner = OfflineRemoteDownloadCleaner { _, _, rows ->
            cleanerCalls += 1
            assertEquals("download-1", rows.single().downloadId)
            false
        }

        val failed = repository.deleteDownload(
            "server-a",
            "account-1",
            "item-1",
            deletingCleaner
        )

        assertFalse(failed.deleted)
        assertTrue(failed.pending)
        assertEquals(1, cleanerCalls)
        assertNull(repository.readLocalResume("server-a", "account-1", "item-1"))
        val pending = markerRow("server-a", "account-1", "item-1")
        assertEquals(DownloadLocalState.DELETING, pending.localState)
        assertTrue(pending.remoteCleanupPending)
        assertEquals("", pending.relativePath)
        assertNull(database.purgeRequests().find("server-a", "account-1"))

        val restored = repository.restoreLocalCatalogue("server-a", "account-1")
        assertTrue(restored.ready.isEmpty())
        assertFalse(restored.pendingPurge)
        assertEquals(listOf("item-1"), restored.pendingDeletionItemIds)
        assertNotNull(repository.findItem("server-a", "account-1", "item-1"))

        val localRetry = repository.retryPendingDeletions()
        assertEquals(1, localRetry.pendingItems)
        assertNotNull(repository.findItem("server-a", "account-1", "item-1"))

        val retried = repository.retryPendingDeletions(
            OfflineRemoteDownloadCleaner { _, _, rows ->
                assertEquals("download-1", rows.single().downloadId)
                true
            }
        )
        assertEquals(0, retried.pendingItems)
        assertNull(repository.findItem("server-a", "account-1", "item-1"))

        publishReady("server-a", "account-1", "item-2", "download-3", byteArrayOf(3))
        var coordinatorRemoteCalls = 0
        val coordinator = OfflineDownloadCoordinator(
            repository,
            RecordingQueue {},
            OfflineRemoteDownloadCleaner { _, _, rows ->
                coordinatorRemoteCalls += 1
                assertEquals("item-2", rows.single().itemId)
                true
            }
        )
        val deleted = coordinator.deleteDownload(
            "server-a",
            "account-1",
            "item-2",
            "download-3"
        )
        assertTrue(deleted.deleted)
        assertEquals(1, coordinatorRemoteCalls)
        assertNull(repository.findItem("server-a", "account-1", "item-2"))
    }

    @Test
    fun `individual local delete failure stays pending and retry clears it`() = runTest {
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
    }

    @Test
    fun `sign-out purge is local only cancels queue and never calls remote cleaner`() = runTest {
        publishReady("server-a", "account-1", "item-1", "download-1", byteArrayOf(9))
        repository.saveLocalPlaybackState("server-a", "account-1", "item-1", 20.0, 100.0)
        val copy = requireNotNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        val events = mutableListOf<String>()
        val queue = RecordingQueue { events.add("cancel:$it") }
        var remoteCalls = 0
        val cleaner = OfflineRemoteDownloadCleaner { _, _, _ ->
            remoteCalls += 1
            events.add("cleanup")
            true
        }
        val coordinator = OfflineDownloadCoordinator(repository, queue, cleaner)

        val outcome = coordinator.signOutPurge("server-a", "account-1")

        assertTrue(outcome.complete)
        assertFalse(outcome.localCleanupPending)
        assertFalse(outcome.remoteCleanupPending)
        assertEquals(0, remoteCalls)
        assertEquals(listOf("cancel:server-a:account-1"), events)
        assertFalse(copy.file.exists())
        assertTrue(repository.listDownloads("server-a", "account-1").isEmpty())
        assertNull(database.purgeRequests().find("server-a", "account-1"))
        assertFalse(repository.isPurgePending("server-a", "account-1"))
        assertNull(repository.readLocalResume("server-a", "account-1", "item-1"))
        val restored = coordinator.restoreLocalCatalogue("server-a", "account-1")
        assertTrue(restored.ready.isEmpty())
        assertFalse(restored.pendingPurge)
        assertEquals(0, remoteCalls)
    }

    private suspend fun markerRow(
        serverKey: String,
        accountId: String,
        itemId: String
    ): OfflineDownloadEntity = requireNotNull(
        repository.findItem(serverKey, accountId, itemId)
    )

    private fun metadata(
        itemId: String,
        downloadId: String,
        status: DownloadServerStatus,
        bytes: Int
    ) = OfflineDownloadMetadata(
        serverKey = "server-a",
        accountId = "account-1",
        itemId = itemId,
        downloadId = downloadId,
        title = "Title $itemId",
        container = "mp4",
        videoCodec = "h264",
        audioCodec = "aac",
        serverStatus = status,
        expectedSizeBytes = bytes.toLong(),
        finalSizeBytes = if (status == DownloadServerStatus.READY) bytes.toLong() else 0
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
