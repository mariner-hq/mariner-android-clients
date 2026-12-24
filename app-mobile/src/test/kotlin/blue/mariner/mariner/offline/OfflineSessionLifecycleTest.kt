package blue.mariner.mariner.offline

import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadWorkIdentity
import blue.mariner.mariner.core.offline.OfflineRemoteDownloadCleaner
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineSessionLifecycleTest {
    @Test
    fun `on signed in restores local catalogue retries cleanup and syncs server downloads`() =
        gatewayTest {
            MockWebServer().use { server ->
                server.enqueue(
                    offlineJsonResponse(
                        200,
                        downloadListJson(
                            listOf(downloadResponse("download-1", "item-1", fileSize = 4))
                        )
                    )
                )
                server.start()
                val session = connectTo(server)
                val key = keyFor(session)
                repository.seedReadyCopy(
                    key.serverKey,
                    key.accountId,
                    "item-old",
                    "download-old",
                    byteArrayOf(1),
                    expiresAt = now - 1
                )

                val outcome = lifecycle.onSignedIn(session)

                val restore = requireNotNull(outcome.restore)
                assertEquals(listOf("item-old"), restore.removedItemIds)
                assertTrue(restore.ready.isEmpty())
                assertEquals(0, outcome.retry.pendingItems)
                assertEquals(0, outcome.retry.pendingPurges)
                val sync = outcome.sync as OfflineSyncOutcome.Success
                assertEquals(1, sync.result.upserted)
                assertEquals(1, sync.result.enqueued)
                assertEquals(1, scheduler.enqueued.size)
                assertNull(repository.findItem(key.serverKey, key.accountId, "item-old"))
                assertNotNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
                assertEquals(1, server.requestCount)
            }
        }

    @Test
    fun `on restore without session retries local pending cleanup without network`() = gatewayTest {
        MockWebServer().use { server ->
            server.start()
            val session = offlineTestSession(serverUrl = server.url("/").toString().trimEnd('/'))
            sessionGateway.sessionState.value = session
            val key = keyFor(session)
            repository.seedReadyCopy(
                key.serverKey,
                key.accountId,
                "item-1",
                "download-1",
                byteArrayOf(1)
            )
            val pending = repository.deleteDownload(
                key.serverKey,
                key.accountId,
                "item-1",
                OfflineRemoteDownloadCleaner { _, _, _ -> false }
            )
            assertTrue(pending.pending)
            sessionGateway.sessionState.value = null

            val outcome = lifecycle.onRestore(null)

            assertNull(outcome.restore)
            assertNull(outcome.sync)
            assertEquals(1, outcome.retry.pendingItems)
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun `on account switched cancels previous work and syncs the new account`() = gatewayTest {
        MockWebServer().use { server ->
            server.enqueue(
                offlineJsonResponse(
                    200,
                    downloadListJson(listOf(downloadResponse("download-1", "item-1", fileSize = 4)))
                )
            )
            server.enqueue(
                offlineJsonResponse(
                    200,
                    downloadListJson(
                        listOf(
                            downloadResponse(
                                "download-2",
                                "item-2",
                                fileSize = 4,
                                userId = "user-2"
                            )
                        )
                    )
                )
            )
            server.start()
            val first = connectTo(server, userId = "user-1")
            val firstOutcome = lifecycle.onSignedIn(first)
            assertTrue(firstOutcome.sync is OfflineSyncOutcome.Success)
            val firstKey = keyFor(first)
            val second = connectTo(server, userId = "user-2")
            val secondKey = keyFor(second)

            val secondOutcome = lifecycle.onAccountSwitched(second)

            assertTrue(secondOutcome.sync is OfflineSyncOutcome.Success)
            assertTrue(
                scheduler.cancelledTags.contains(
                    DownloadWorkIdentity.accountTag(firstKey.serverKey, firstKey.accountId)
                )
            )
            assertEquals(2, scheduler.enqueued.size)
            assertNotNull(repository.findItem(secondKey.serverKey, secondKey.accountId, "item-2"))
            assertNotNull(repository.findItem(firstKey.serverKey, firstKey.accountId, "item-1"))
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `on sign out purges active account locally cancels work and makes no remote calls`() =
        gatewayTest {
            MockWebServer().use { server ->
                server.start()
                val session = connectTo(server)
                val key = keyFor(session)
                repository.seedReadyCopy(
                    key.serverKey,
                    key.accountId,
                    "item-1",
                    "download-1",
                    byteArrayOf(1)
                )
                queue.enqueue(
                    expectedWorkRequest(
                        key.serverKey,
                        key.accountId,
                        "item-1",
                        "download-1",
                        "mp4"
                    )
                )
                scheduler.enqueued.clear()

                val outcome = lifecycle.onSignOut(session)

                val purge = requireNotNull(outcome.purge)
                assertTrue(purge.complete)
                assertFalse(purge.localCleanupPending)
                assertFalse(purge.remoteCleanupPending)
                assertTrue(
                    scheduler.cancelledTags.contains(
                        DownloadWorkIdentity.accountTag(key.serverKey, key.accountId)
                    )
                )
                assertNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
                assertNull(repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1"))
                assertFalse(repository.isPurgePending(key.serverKey, key.accountId))
                assertEquals(0, server.requestCount)
                assertNull(lifecycle.onSignOut(null).purge)
            }
        }

    @Test
    fun `pending sign out local marker is retried on next sign in before syncing`() = gatewayTest {
        MockWebServer().use { server ->
            server.enqueue(offlineJsonResponse(200, downloadListJson(emptyList())))
            server.start()
            val session = connectTo(server)
            val key = keyFor(session)
            repository.seedReadyCopy(
                key.serverKey,
                key.accountId,
                "item-1",
                "download-1",
                byteArrayOf(1)
            )
            repository.seedReadyCopy(
                key.serverKey,
                key.accountId,
                "item-2",
                "download-2",
                byteArrayOf(2)
            )
            val blockedFile = requireNotNull(
                repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1")?.file
            )
            assertTrue(blockedFile.delete())
            assertTrue(blockedFile.mkdir())

            val first = lifecycle.onSignOut(session)

            val purge = requireNotNull(first.purge)
            assertFalse(purge.complete)
            assertTrue(purge.localCleanupPending)
            assertFalse(purge.remoteCleanupPending)
            assertTrue(repository.isPurgePending(key.serverKey, key.accountId))
            assertNull(repository.findItem(key.serverKey, key.accountId, "item-2"))
            assertEquals(0, server.requestCount)

            assertTrue(blockedFile.delete())
            sessionGateway.sessionState.value = null
            connectTo(server)
            val second = lifecycle.onSignedIn(session)

            val restore = requireNotNull(second.restore)
            assertFalse(restore.pendingPurge)
            assertEquals(0, second.retry.pendingPurges)
            val sync = second.sync as OfflineSyncOutcome.Success
            assertEquals(0, sync.result.upserted)
            assertNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
            assertEquals(0, repository.listDownloads(key.serverKey, key.accountId).size)
            assertFalse(repository.isPurgePending(key.serverKey, key.accountId))
            assertEquals(1, server.requestCount)
            val recorded = server.takeRequest()
            assertEquals("GET", recorded.method)
            assertEquals("/api/v1/downloads", recorded.target)
        }
    }

    @Test
    fun `expiry purge removes local copies and remote cleanup markers without remote calls`() =
        gatewayTest {
            MockWebServer().use { server ->
                server.enqueue(offlineJsonResponse(200, downloadListJson(emptyList())))
                server.start()
                val session = connectTo(server)
                val key = keyFor(session)
                assertTrue(lifecycle.onSignedIn(session).sync is OfflineSyncOutcome.Success)
                repository.seedReadyCopy(
                    key.serverKey,
                    key.accountId,
                    "item-1",
                    "download-1",
                    byteArrayOf(1)
                )
                repository.seedReadyCopy(
                    key.serverKey,
                    key.accountId,
                    "item-2",
                    "download-2",
                    byteArrayOf(2)
                )
                val pendingDelete = repository.deleteDownload(
                    key.serverKey,
                    key.accountId,
                    "item-2",
                    OfflineRemoteDownloadCleaner { _, _, _ -> false }
                )
                assertTrue(pendingDelete.pending)
                assertTrue(
                    repository.findItem(key.serverKey, key.accountId, "item-2")
                        ?.remoteCleanupPending == true
                )
                sessionGateway.sessionState.value = null

                val outcome = lifecycle.onRestore(null)

                assertNull(outcome.restore)
                assertNull(outcome.sync)
                assertEquals(0, outcome.retry.pendingItems)
                assertNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
                assertNull(repository.findItem(key.serverKey, key.accountId, "item-2"))
                assertNull(repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1"))
                assertFalse(repository.isPurgePending(key.serverKey, key.accountId))
                assertEquals(1, server.requestCount)
                val recorded = server.takeRequest()
                assertEquals("GET", recorded.method)
                assertEquals("/api/v1/downloads", recorded.target)
            }
        }

    @Test
    fun `on restore without session after tracked account cancels work and purges local copies`() =
        gatewayTest {
            MockWebServer().use { server ->
                server.enqueue(
                    offlineJsonResponse(
                        200,
                        downloadListJson(
                            listOf(downloadResponse("download-1", "item-1", fileSize = 4))
                        )
                    )
                )
                server.start()
                val session = connectTo(server)
                val key = keyFor(session)
                assertTrue(lifecycle.onSignedIn(session).sync is OfflineSyncOutcome.Success)
                sessionGateway.sessionState.value = null

                val outcome = lifecycle.onRestore(null)

                assertNull(outcome.restore)
                assertNull(outcome.sync)
                assertTrue(
                    scheduler.cancelledTags.contains(
                        DownloadWorkIdentity.accountTag(key.serverKey, key.accountId)
                    )
                )
                assertFalse(
                    repository.findItem(key.serverKey, key.accountId, "item-1")?.localState ==
                        DownloadLocalState.DOWNLOADING
                )
                assertEquals(1, server.requestCount)
            }
        }

    @Test
    fun `retry pending maintenance cleans active pending deletions`() = gatewayTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().code(204).build())
            server.start()
            val session = connectTo(server)
            val key = keyFor(session)
            repository.seedReadyCopy(
                key.serverKey,
                key.accountId,
                "item-1",
                "download-1",
                byteArrayOf(1)
            )
            repository.deleteDownload(
                key.serverKey,
                key.accountId,
                "item-1",
                OfflineRemoteDownloadCleaner { _, _, _ -> false }
            )

            val summary = lifecycle.retryPendingMaintenance(session)

            assertEquals(0, summary.pendingItems)
            assertNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `foreground maintenance cleans expired local copies and resume without network`() =
        gatewayTest {
            MockWebServer().use { server ->
                server.start()
                val session = connectTo(server)
                val key = keyFor(session)
                repository.seedReadyCopy(
                    key.serverKey,
                    key.accountId,
                    "item-1",
                    "download-1",
                    byteArrayOf(1, 2),
                    expiresAt = now + 100L
                )
                assertNotNull(
                    repository.saveLocalPlaybackState(
                        key.serverKey,
                        key.accountId,
                        "item-1",
                        positionSeconds = 30.0,
                        durationSeconds = 100.0
                    )
                )
                now += 1_000L

                val summary = lifecycle.retryPendingMaintenance(session)

                assertEquals(0, summary.pendingItems)
                assertEquals(0, summary.pendingPurges)
                assertNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
                assertNull(repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1"))
                assertNull(repository.readLocalResume(key.serverKey, key.accountId, "item-1"))
                assertEquals(0, server.requestCount)
            }
        }
}
