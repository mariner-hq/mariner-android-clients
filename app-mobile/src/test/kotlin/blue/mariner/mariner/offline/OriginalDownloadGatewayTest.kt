package blue.mariner.mariner.offline

import androidx.work.ExistingWorkPolicy
import blue.mariner.mariner.core.api.DownloadOptionsResponse
import blue.mariner.mariner.core.api.DownloadOriginalResponse
import blue.mariner.mariner.core.offline.DownloadLocalState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OriginalDownloadGatewayTest {
    private val source = DownloadOriginalResponse("../../name.mp4", 123, "video/mp4", "mp4")

    @Test
    fun `original options failure from an earlier login cannot expire the new login`() =
        connectedGatewayTest { server, session, key ->
            server.replaceLoginOnRequest(sessionGateway)
            val result = gateway.requestOriginal(session, "item", "Movie")
            assertTrue(result is OfflineRequestDownloadOutcome.Failure)
            assertEquals(0, sessionGateway.unauthorizedCalls)
            assertNull(repository.findItem(key.serverKey, key.accountId, "item"))
            assertTrue(scheduler.enqueued.isEmpty())
        }

    @Test
    fun `restore schedules queued originals with KEEP and respects local cancellation`() =
        connectedGatewayTest { server, session, _ ->
            val options = DownloadOptionsResponse(original = source)
            server.enqueue(offlineJsonResponse(200, optionsJson(options)))
            val result = gateway.requestOriginal(session, "item", "Movie")
                as OfflineRequestDownloadOutcome.Accepted
            val name = scheduler.enqueued.single().name
            scheduler.enqueued.clear()
            gateway.restoreLocalCatalogue(session)
            val recovered = scheduler.enqueued.single()
            assertEquals(name, recovered.name)
            assertEquals(ExistingWorkPolicy.KEEP, recovered.policy)
            gateway.cancelLocalDownload(session, "item", result.download.downloadId)
            gateway.restoreLocalCatalogue(session)
            assertEquals(1, scheduler.enqueued.size)
            assertEquals(1, server.requestCount)
        }

    @Test
    fun `original survives missing and competing preparations and only uses local actions`() =
        connectedGatewayTest { server, session, key ->
            val options = DownloadOptionsResponse(original = source)
            server.enqueue(offlineJsonResponse(200, optionsJson(options)))
            server.enqueueDownloads()
            server.enqueueDownloads(downloadResponse("prepared", "item"))
            val result = gateway.requestOriginal(session, "item", "Movie")
                as OfflineRequestDownloadOutcome.Accepted
            val row = result.download
            assertNotNull(result.workId)
            assertTrue(row.isOriginal)
            assertEquals("Movie", row.title)
            assertEquals(123L, row.expectedSizeBytes)
            assertEquals(DownloadLocalState.QUEUED, row.localState)
            assertNull(row.expiresAt)
            repeat(2) {
                assertTrue(gateway.syncServerDownloads(session) is OfflineSyncOutcome.Success)
                assertEquals(row, repository.findItem(key.serverKey, key.accountId, "item"))
            }
            assertEquals(1, scheduler.enqueued.size)
            val id = row.downloadId
            val prepared = gateway.requestDownload(session, "item")
            assertTrue(prepared is OfflineRequestDownloadOutcome.Failure)
            val remoteCancel = gateway.cancelDownload(session, "item", id)
            assertTrue(remoteCancel is OfflineDownloadActionOutcome.Failure)
            val remoteRetry = gateway.retryDownload(session, "item", id)
            assertTrue(remoteRetry is OfflineDownloadActionOutcome.Failure)
            val cancel = gateway.cancelLocalDownload(session, "item", id)
            assertTrue(cancel is OfflineDownloadActionOutcome.Success)
            val retry = gateway.retryLocalDownload(session, "item", id)
            assertTrue(retry is OfflineDownloadActionOutcome.Success)
            val stale = gateway.deleteDownload(session, "item", "prepared")
            assertTrue(stale is OfflineDeleteDownloadOutcome.Failure)
            val delete = gateway.deleteDownload(session, "item", id)
            assertTrue((delete as OfflineDeleteDownloadOutcome.Success).outcome.deleted)
            assertNull(repository.findItem(key.serverKey, key.accountId, "item"))
            val repeated = gateway.deleteDownload(session, "item", id)
            assertTrue(repeated is OfflineDeleteDownloadOutcome.Failure)
            assertEquals(3, server.requestCount)
        }

    @Test
    fun `absent and invalid sources cannot start work or replace a prepared copy`() =
        connectedGatewayTest { server, session, key ->
            for (original in listOf(null, source.copy(sizeBytes = 0))) {
                val options = DownloadOptionsResponse(original = original)
                server.enqueue(offlineJsonResponse(200, optionsJson(options)))
                val result = gateway.requestOriginal(session, "item", "Movie")
                assertTrue(result is OfflineRequestDownloadOutcome.Failure)
                assertNull(repository.findItem(key.serverKey, key.accountId, "item"))
            }
            seedReadyCopy(key, "item", "prepared", byteArrayOf(1))
            val result = gateway.requestOriginal(session, "item", "Movie")
            assertTrue(result is OfflineRequestDownloadOutcome.Failure)
            assertEquals("prepared", gateway.localCopy(session, "item")?.downloadId)
            assertEquals(2, server.requestCount)
            assertTrue(scheduler.enqueued.isEmpty())
        }
}
