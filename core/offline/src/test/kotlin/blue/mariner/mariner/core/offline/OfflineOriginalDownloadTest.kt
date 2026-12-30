package blue.mariner.mariner.core.offline

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class OfflineOriginalDownloadTest : OfflineRepositoryFixture() {
    private val server = "server-a"
    private val account = "account-1"
    private val item = "movie"
    private val original = metadata(
        itemId = item,
        downloadId = "original-first",
        serverStatus = DownloadServerStatus.READY,
        expectedSizeBytes = 3
    ).copy(isOriginal = true)
    private val request = workRequest(item, original.downloadId)
    private val prepared = original.copy(isOriginal = false, downloadId = "server-job")
    private val transport = DownloadFileTransport { input, file, progress ->
        assertTrue(input.isOriginal)
        assertEquals(3L, input.expectedSizeBytes)
        file.writeText("abc")
        progress(DownloadTransferProgress(3))
        assertEquals(3L, repository.findItem(server, account, item)?.progressDone)
        file.length()
    }

    @Test
    fun `only one original wins and prepared sync cannot replace the reservation`() = runTest {
        val attempts = (1..4).map { index ->
            async { repository.enqueueOriginal(original.copy(downloadId = "original-$index")) }
        }
        val winner = attempts.awaitAll().filterNotNull().single()
        assertTrue(winner.isOriginal)
        assertEquals(DownloadLocalState.QUEUED, winner.localState)
        assertEquals(DownloadServerStatus.READY, winner.serverStatus)
        assertNull(winner.expiresAt)
        assertNull(
            repository.enqueueOriginal(
                original.copy(itemId = "other", downloadId = winner.downloadId)
            )
        )
        assertEquals(winner, repository.upsertServerDownload(prepared))
        assertEquals(
            winner,
            repository.upsertServerDownload(prepared.copy(downloadId = winner.downloadId))
        )
        assertEquals(
            winner,
            repository.updateServerState(server, account, item, DownloadServerStatus.FAILED)
        )
        assertFalse(repository.updateProgress(server, account, item, DownloadProgress(done = 12)))
        assertFalse(
            repository.deleteMatchingDownload(
                server,
                account,
                item,
                downloadId = prepared.downloadId
            ).deleted
        )
        assertNull(
            repository.updateLocalState(
                server,
                account,
                item,
                DownloadLocalState.FAILED,
                expectedDownloadId = prepared.downloadId
            )
        )
        repository.restoreLocalCatalogue(server, account)
        assertEquals(winner, repository.findItem(server, account, item))
    }

    @Test
    fun `prepared rows stay prepared even when the id resembles an original`() = runTest {
        assertNull(repository.enqueueOriginal(prepared))
        assertNull(repository.enqueueOriginal(original.copy(expiresAt = now)))
        assertNull(repository.upsertServerDownload(original))
        val row = requireNotNull(repository.upsertServerDownload(original.copy(isOriginal = false)))
        assertFalse(row.isOriginal)
        assertNull(repository.enqueueOriginal(original.copy(downloadId = "original-next")))
        val preparedTransport = DownloadFileTransport { input, file, _ ->
            assertFalse(input.isOriginal)
            file.writeText("abc")
            file.length()
        }
        val executor = DownloadWorkExecutor(FakeRuntime(repository, preparedTransport))
        assertTrue(executor.execute(request) is DownloadWorkOutcome.Completed)
        assertNull(repository.enqueueOriginal(original))
        assertFalse(requireNotNull(repository.lookupLocalCopy(server, account, item)).isOriginal)
    }

    @Test
    fun `cancel fences delayed work and retry publishes a restorable original`() = runTest {
        requireNotNull(repository.enqueueOriginal(original))
        val stale = requireNotNull(
            repository.beginDownload(server, account, item, request.downloadId, "mp4")
        )
        stale.stagedFile.stagingFile.writeText("old")
        repository.updateLocalState(
            server,
            account,
            item,
            DownloadLocalState.FAILED,
            error = OfflineDownloadErrorCodes.CANCELLED,
            expectedDownloadId = request.downloadId
        )
        val executor = DownloadWorkExecutor(FakeRuntime(repository, transport))
        assertEquals(
            DownloadWorkOutcome.Failed(DownloadWorkExecutor.ERROR_STALE_REQUEST),
            executor.execute(request)
        )
        repository.prepareRetry(request)
        assertNull(repository.commitStagedDownload(stale))
        assertTrue(executor.execute(request) is DownloadWorkOutcome.Completed)
        val restored = repository.restoreLocalCatalogue(server, account).ready.single()
        assertTrue(restored.isOriginal)
        val copy = requireNotNull(
            repository.lookupLocalCopyByDownloadId(server, account, request.downloadId)
        )
        assertTrue(copy.isOriginal)
        assertEquals("abc", copy.file.readText())
        assertNull(repository.lookupLocalCopy(server, "another", item))
        assertNull(repository.lookupLocalCopy("another", account, item))
    }

    @Test
    fun `deleted worker cannot publish into a fresh original or invoke remote cleanup`() = runTest {
        requireNotNull(repository.enqueueOriginal(original))
        val replacement = original.copy(downloadId = "original-second")
        val late = DownloadFileTransport { _, file, progress ->
            file.writeText("old")
            val result = repository.deleteDownload(server, account, item) { _, _, _ ->
                throw AssertionError("Original has no remote job")
            }
            assertTrue(result.deleted)
            requireNotNull(repository.enqueueOriginal(replacement))
            progress(DownloadTransferProgress(3))
            file.length()
        }
        val executor = DownloadWorkExecutor(FakeRuntime(repository, late))
        val stale = DownloadWorkOutcome.Failed(DownloadWorkExecutor.ERROR_STALE_REQUEST)
        assertEquals(stale, executor.execute(request))
        assertEquals(stale, executor.execute(request))
        val row = requireNotNull(repository.findItem(server, account, item))
        assertEquals(replacement.downloadId, row.downloadId)
        assertEquals(0L, row.progressDone)
        assertEquals(DownloadLocalState.QUEUED, row.localState)
    }

    @Test
    fun `pending original delete and purge stay local and block resurrection only for owner`() =
        runTest {
            requireNotNull(repository.enqueueOriginal(original))
            val executor = DownloadWorkExecutor(FakeRuntime(repository, transport))
            assertTrue(executor.execute(request) is DownloadWorkOutcome.Completed)
            val obstacle = requireNotNull(repository.lookupLocalCopy(server, account, item)).file
            assertTrue(obstacle.delete())
            assertTrue(obstacle.mkdir())
            val cleaner = OfflineRemoteDownloadCleaner { _, _, _ ->
                throw AssertionError("Original has no remote job")
            }
            assertTrue(repository.deleteDownload(server, account, item, cleaner).pending)
            assertFalse(
                requireNotNull(repository.findItem(server, account, item)).remoteCleanupPending
            )
            assertEquals(1, repository.retryPendingDeletions(cleaner).pendingItems)
            assertFalse(repository.purgeAccount(server, account).complete)
            assertNull(
                repository.enqueueOriginal(original.copy(itemId = "next", downloadId = "next"))
            )
            val other = repository.enqueueOriginal(original.copy(accountId = "other"))
            requireNotNull(other)
            assertEquals(1, repository.retryPendingDeletions(cleaner).pendingPurges)
            assertTrue(obstacle.delete())
            assertEquals(OfflineRetrySummary(0, 0), repository.retryPendingDeletions(cleaner))
            assertNull(repository.findItem(server, account, item))
            assertEquals(other, repository.findItem(server, "other", item))
        }
}
