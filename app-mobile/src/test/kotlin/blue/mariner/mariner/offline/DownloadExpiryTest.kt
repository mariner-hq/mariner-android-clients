package blue.mariner.mariner.offline

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.downloads.DownloadStatus
import blue.mariner.mariner.downloads.DownloadsContentMapper
import java.text.DateFormat
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadExpiryTest {
    private val ready = downloadResponse(
        "download",
        "orbit",
        readyAt = 1_798_645_811L,
        expiresAt = 1_798_732_211L
    )

    @Test
    fun `default lifetime queues transfer and displays the actual expiry until the deadline`() =
        connectedGatewayTest { server, session, _ ->
            now = 1_798_645_831_555L
            server.enqueue(offlineJsonResponse(202, downloadJson(ready)))
            val result = gateway.requestDownload(session, "orbit")
                as OfflineRequestDownloadOutcome.Accepted
            assertNotNull(result.workId)
            assertEquals(1, scheduler.enqueued.size)
            val deadline = 1_798_732_211_000L
            assertEquals(deadline, result.download.expiresAt)
            val context = ApplicationProvider.getApplicationContext<Context>()
            val mapper = DownloadsContentMapper(context)
            val active = mapper.map(result.download, deadline - 1)
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            assertEquals(DownloadStatus.Queued, active.status)
            val formatted = date.format(Date(deadline))
            val label = context.getString(R.string.downloads_metaExpires, formatted)
            assertTrue(label in active.metadata)
            assertEquals(DownloadStatus.Expired, mapper.map(result.download, deadline).status)
        }

    @Test
    fun `refresh repairs a falsely expired seconds row and schedules the ready copy`() =
        connectedGatewayTest { server, session, key ->
            now = 1_798_645_831_555L
            repository.seedRow(
                key,
                "orbit",
                "download",
                DownloadServerStatus.READY,
                expiresAt = ready.expiresAt
            )
            repository.updateLocalState(
                key.serverKey,
                key.accountId,
                "orbit",
                DownloadLocalState.EXPIRED,
                error = "expired"
            )
            server.enqueue(offlineJsonResponse(200, downloadListJson(listOf(ready))))
            val sync = gateway.syncServerDownloads(session) as OfflineSyncOutcome.Success
            assertEquals(1, sync.result.enqueued)
            assertEquals(1, scheduler.enqueued.size)
            val row = requireNotNull(repository.findItem(key.serverKey, key.accountId, "orbit"))
            assertEquals(1_798_732_211_000L, row.expiresAt)
            assertEquals(DownloadLocalState.QUEUED, row.localState)
            assertEquals("", row.error)
        }

    @Test
    fun `refresh queues unlimited downloads and copies with one millisecond remaining`() =
        connectedGatewayTest { server, session, key ->
            now = 1_798_732_210_999L
            val downloads = listOf(
                ready,
                downloadResponse("unlimited", "beacon", expiresAt = null),
                downloadResponse("sentinel", "legacy", expiresAt = Long.MAX_VALUE)
            )
            server.enqueue(offlineJsonResponse(200, downloadListJson(downloads)))
            val sync = gateway.syncServerDownloads(session) as OfflineSyncOutcome.Success
            assertEquals(3, sync.result.enqueued)
            for (item in listOf("beacon", "legacy")) {
                val row = requireNotNull(repository.findItem(key.serverKey, key.accountId, item))
                assertNull(row.expiresAt)
            }
        }

    @Test
    fun `at and after expiry requests never schedule a transfer`() =
        connectedGatewayTest { server, session, _ ->
            for (instant in listOf(1_798_732_211_000L, 1_798_732_211_001L)) {
                now = instant
                server.enqueue(offlineJsonResponse(202, downloadJson(ready)))
                val result = gateway.requestDownload(session, "orbit")
                    as OfflineRequestDownloadOutcome.Accepted
                assertNull(result.workId)
                assertEquals(DownloadLocalState.EXPIRED, result.download.localState)
            }
            assertTrue(scheduler.enqueued.isEmpty())
        }
}
