package blue.mariner.mariner.downloads

import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.offline.connectedGatewayTest
import blue.mariner.mariner.offline.downloadListJson
import blue.mariner.mariner.offline.downloadResponse
import blue.mariner.mariner.offline.offlineJsonResponse
import blue.mariner.mariner.offline.seedReadyCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadsPendingPurgeTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `pending purge blocks server sync and new download id resurrection until cleanup`() =
        connectedGatewayTest { server, _, key ->
            server.enqueue(
                offlineJsonResponse(
                    200,
                    downloadListJson(
                        listOf(
                            downloadResponse(
                                id = "download-new",
                                mediaItemId = "item-1",
                                status = "ready",
                                fileSize = 2
                            )
                        )
                    )
                )
            )
            repository.seedReadyCopy(
                key.serverKey,
                key.accountId,
                "item-1",
                "download-1",
                byteArrayOf(1, 2)
            )
            val blockedFile = requireNotNull(
                repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1")?.file
            )
            assertTrue(blockedFile.delete())
            assertTrue(blockedFile.mkdir())
            val purge = repository.purgeAccount(key.serverKey, key.accountId)
            assertFalse(purge.complete)
            assertTrue(repository.isPurgePending(key.serverKey, key.accountId))

            val viewModel = downloadsViewModel(gateway, sessionGateway)
            viewModel.uiState.awaitState {
                it.content == DownloadsContentState.PendingDeletion
            }

            assertEquals(0, server.requestCount)
            assertTrue(repository.isPurgePending(key.serverKey, key.accountId))
            val pendingRow = requireNotNull(
                repository.findItem(key.serverKey, key.accountId, "item-1")
            )
            assertEquals("download-1", pendingRow.downloadId)
            assertEquals(DownloadLocalState.DELETING, pendingRow.localState)
            assertTrue(scheduler.enqueued.isEmpty())

            assertTrue(blockedFile.delete())
            viewModel.retry()
            viewModel.uiState.awaitState {
                it.content is DownloadsContentState.Loaded && !it.isRefreshing
            }

            assertEquals(1, server.requestCount)
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/downloads", request.target)
            assertFalse(repository.isPurgePending(key.serverKey, key.accountId))
            val synced = requireNotNull(
                repository.findItem(key.serverKey, key.accountId, "item-1")
            )
            assertEquals("download-new", synced.downloadId)
            assertEquals(DownloadLocalState.QUEUED, synced.localState)
            assertEquals(1, scheduler.enqueued.size)
        }
}
