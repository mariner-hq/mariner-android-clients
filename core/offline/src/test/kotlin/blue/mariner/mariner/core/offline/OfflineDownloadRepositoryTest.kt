package blue.mariner.mariner.core.offline

import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class OfflineDownloadRepositoryTest : OfflineRepositoryFixture(stagingMaxAgeMillis = 0L) {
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
                expiresAt = 9_000,
                hdr = true,
                deliveredMode = "remux",
                subtitleTrackId = "subtitle-1"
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
        assertTrue(queued.hdr)
        assertEquals("remux", queued.deliveredMode)
        assertEquals("subtitle-1", queued.subtitleTrackId)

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
    fun `sync with different download id preserves committed ready local copy`() = runTest {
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

        val retained = requireNotNull(
            repository.upsertServerDownload(
                metadata(
                    itemId = "item-1",
                    downloadId = "download-2",
                    serverStatus = DownloadServerStatus.PREPARING,
                    expectedSizeBytes = 50,
                    finalSizeBytes = 0
                )
            )
        )
        val retainedForFailedServer = requireNotNull(
            repository.upsertServerDownload(
                metadata(
                    itemId = "item-1",
                    downloadId = "download-3",
                    serverStatus = DownloadServerStatus.FAILED,
                    expectedSizeBytes = 50,
                    finalSizeBytes = 0
                )
            )
        )

        assertEquals(old.downloadId, retained.downloadId)
        assertEquals(DownloadLocalState.READY, retained.localState)
        assertEquals(old.relativePath, retained.relativePath)
        assertEquals(DownloadServerStatus.READY, retained.serverStatus)
        assertEquals(old.downloadId, retainedForFailedServer.downloadId)
        assertEquals(DownloadLocalState.READY, retainedForFailedServer.localState)
        assertTrue(oldFile.exists())
        assertArrayEquals(
            byteArrayOf(1, 2),
            repository.readLocalBytes("server-a", "account-1", "item-1")
        )
        val copy = requireNotNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        assertEquals("download-1", copy.downloadId)
        assertEquals(oldFile.canonicalFile, copy.file.canonicalFile)
    }

    @Test
    fun `sync adopts new download id when existing row has no committed local copy`() = runTest {
        repository.upsertServerDownload(
            metadata(
                itemId = "item-1",
                downloadId = "download-old",
                serverStatus = DownloadServerStatus.FAILED,
                expectedSizeBytes = 10,
                error = "prepare_failed"
            )
        )
        val failed = requireNotNull(repository.findItem("server-a", "account-1", "item-1"))
        assertEquals(DownloadLocalState.FAILED, failed.localState)

        val replacement = requireNotNull(
            repository.upsertServerDownload(
                metadata(
                    itemId = "item-1",
                    downloadId = "download-new",
                    serverStatus = DownloadServerStatus.READY,
                    expectedSizeBytes = 20,
                    finalSizeBytes = 20
                )
            )
        )

        assertEquals("download-new", replacement.downloadId)
        assertEquals(DownloadServerStatus.READY, replacement.serverStatus)
        assertEquals(DownloadLocalState.QUEUED, replacement.localState)
        assertEquals("", replacement.relativePath)
        assertEquals("Title item-1", replacement.title)
        assertNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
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

    @Test
    fun `legacy v1 ready row with empty relative path is removed without touching legacy path`() =
        runTest {
            val legacyFile = File(root, "legacy.mp4")
            legacyFile.writeBytes(byteArrayOf(9, 9))
            val legacy = OfflineDownloadEntity(
                serverKey = "server-a",
                accountId = "account-1",
                itemId = "legacy-item",
                title = "Legacy",
                filePath = legacyFile.absolutePath,
                sizeBytes = 2,
                state = "ready",
                createdAt = 1,
                updatedAt = 1,
                serverStatus = DownloadServerStatus.READY,
                localState = DownloadLocalState.READY,
                relativePath = ""
            )
            database.downloads().upsert(legacy)

            val restored = repository.restoreLocalCatalogue("server-a", "account-1")

            assertTrue(restored.ready.isEmpty())
            assertTrue(restored.removedItemIds.contains("legacy-item"))
            assertNull(repository.findItem("server-a", "account-1", "legacy-item"))
            assertTrue(legacyFile.exists())
            legacyFile.delete()
        }

    @Test
    fun `reconcile retains pending deleting row when expired file deletion fails`() = runTest {
        publishReady(
            "server-a",
            "account-1",
            "item-1",
            "download-1",
            byteArrayOf(1, 2),
            expiresAt = 500L
        )
        repository.saveLocalPlaybackState("server-a", "account-1", "item-1", 30.0, 100.0)
        val copy = requireNotNull(repository.lookupLocalCopy("server-a", "account-1", "item-1"))
        val obstacle = copy.file
        assertTrue(obstacle.delete())
        assertTrue(obstacle.mkdir())

        val restored = repository.restoreLocalCatalogue("server-a", "account-1")

        assertTrue(restored.ready.isEmpty())
        assertTrue(restored.removedItemIds.isEmpty())
        assertEquals(listOf("item-1"), restored.pendingDeletionItemIds)
        val pending = requireNotNull(repository.findItem("server-a", "account-1", "item-1"))
        assertEquals(DownloadLocalState.DELETING, pending.localState)
        assertEquals(copy.relativePath, pending.relativePath)
        assertEquals(OfflineDownloadErrorCodes.LOCAL_DELETE_FAILED, pending.error)
        assertNull(repository.readLocalResume("server-a", "account-1", "item-1"))
        assertTrue(obstacle.exists())

        assertEquals(1, repository.retryPendingDeletions().pendingItems)
        assertTrue(obstacle.delete())
        assertEquals(0, repository.retryPendingDeletions().pendingItems)
        assertNull(repository.findItem("server-a", "account-1", "item-1"))
    }
}
