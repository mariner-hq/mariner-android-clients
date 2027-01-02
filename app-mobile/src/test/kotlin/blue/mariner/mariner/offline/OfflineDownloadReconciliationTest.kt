package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.DownloadResponse
import blue.mariner.mariner.core.api.MarinerError
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineDownloadReconciliationTest {
    @Test
    fun `removing the first row between pages cannot delete the skipped ready copy`() =
        connectedGatewayTest { server, session, key ->
            val rows = (1..22).map { downloadResponse("download-$it", "item-$it") }
            val remaining = rows.drop(1)
            server.enqueuePage(rows, 0)
            server.enqueuePage(remaining, 20)
            server.enqueuePage(remaining, 0)
            server.enqueuePage(remaining, 20)
            val bytes = byteArrayOf(2, 1)
            seedReadyCopy(key, "item-21", "download-21", bytes)

            val outcome = gateway.syncServerDownloads(session)

            val copy = repository.lookupLocalCopy(key.serverKey, key.accountId, "item-21")
            assertNotNull(copy)
            assertArrayEquals(bytes, requireNotNull(copy).file.readBytes())
            val failure = (outcome as OfflineSyncOutcome.Failure).failure
            assertEquals(
                OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.DOWNLOAD_LIST_CHANGED),
                failure
            )
            assertTrue(scheduler.cancelledNames.isEmpty())
            assertTrue(scheduler.enqueued.isEmpty())
            assertEquals(4, server.requestCount)
        }

    @Test
    fun `confirmed absence removes stale copy and next scan needs no confirmation`() =
        connectedGatewayTest { server, session, key ->
            seedReadyCopy(key, "old", "gone", byteArrayOf(1))
            val rows = (1..21).map { downloadResponse("download-$it", "item-$it") }
            repeat(3) {
                server.enqueuePage(rows, 0)
                server.enqueuePage(rows, 20)
            }

            val first = gateway.syncServerDownloads(session) as OfflineSyncOutcome.Success
            assertEquals(1, first.result.removedStale)
            assertNull(repository.findItem(key.serverKey, key.accountId, "old"))
            assertEquals(4, server.requestCount)

            val next = gateway.syncServerDownloads(session) as OfflineSyncOutcome.Success
            assertEquals(0, next.result.removedStale)
            assertEquals(6, server.requestCount)
        }

    @Test
    fun `failed confirmation continuation preserves the entire local catalogue`() =
        connectedGatewayTest { server, session, key ->
            seedReadyCopy(key, "local", "old", byteArrayOf(1))
            val rows = (1..21).map { downloadResponse("download-$it", "item-$it") }
            server.enqueuePage(rows, 0)
            server.enqueuePage(rows, 20)
            server.enqueuePage(rows, 0)
            server.enqueue(offlineJsonResponse(200, "[]"))

            val failure = gateway.syncServerDownloads(session) as OfflineSyncOutcome.Failure

            val api = failure.failure as OfflineDownloadFailure.Api
            assertTrue(api.error is MarinerError.Decoding)
            assertEquals(4, server.requestCount)
            assertNotNull(repository.lookupLocalCopy(key.serverKey, key.accountId, "local"))
            assertTrue(scheduler.cancelledNames.isEmpty())
            assertTrue(scheduler.enqueued.isEmpty())
        }

    @Test
    fun `confirmation must belong to the same account even if IDs agree`() =
        connectedGatewayTest { server, session, key ->
            seedReadyCopy(key, "local", "old", byteArrayOf(1))
            server.enqueueDownloads(downloadResponse("new", "local"))
            server.enqueueDownloads(downloadResponse("new", "local", userId = "user-2"))

            val failure = gateway.syncServerDownloads(session) as OfflineSyncOutcome.Failure

            assertEquals(
                OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.ACCOUNT_MISMATCH),
                failure.failure
            )
            assertNotNull(repository.lookupLocalCopy(key.serverKey, key.accountId, "local"))
            assertTrue(scheduler.cancelledNames.isEmpty())
        }

    @Test
    fun `replacement login during confirmation cannot authorize cleanup`() =
        connectedGatewayTest { server, session, key ->
            seedReadyCopy(key, "local", "old", byteArrayOf(1))
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (server.requestCount == 2) sessionGateway.replaceLogin()
                    return offlineJsonResponse(200, "[]")
                }
            }

            val failure = gateway.syncServerDownloads(session) as OfflineSyncOutcome.Failure

            assertTrue(failure.failure.isUnauthorized)
            assertEquals(0, sessionGateway.unauthorizedCalls)
            assertNotNull(repository.lookupLocalCopy(key.serverKey, key.accountId, "local"))
            assertTrue(scheduler.cancelledNames.isEmpty())
        }

    private fun MockWebServer.enqueuePage(rows: List<DownloadResponse>, offset: Int) {
        val items = downloadListJson(rows.drop(offset).take(20))
        val more = rows.size > offset + 20
        val page = """{"items":$items,"offset":$offset,"limit":20,"has_more":$more}"""
        enqueue(offlineJsonResponse(200, page))
    }
}
