package blue.mariner.mariner.offline

import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import blue.mariner.mariner.core.offline.DownloadWorkIdentity
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflinePlaybackSyncTest {
    @Test
    fun `manual watched without duration retires queued progress on discovery`() =
        connectedGatewayTest { server, session, key ->
            seedReadyCopy(key, "item", "d", byteArrayOf(1))
            gateway.saveLocalResume(session, "item", 40.0, 100.0, false)
            server.enqueue(snapshot(5, completed = true, duration = 0))
            assertFalse(sync(key))
            assertEquals("GET", server.awaitRequest().method)
            assertEquals(1, server.requestCount)
            assertTrue(repository.playbackOutbox.pending(key.serverKey, key.accountId).isEmpty())
        }

    @Test
    fun `only valid manual watched conflict retires frozen progress without duration`() =
        connectedGatewayTest { server, session, key ->
            seedReadyCopy(key, "item", "d", byteArrayOf(1))
            gateway.saveLocalResume(session, "item", 40.0, 100.0, false)
            server.enqueue(snapshot(0))
            for (invalid in listOf(
                snapshot(1, "conflict", duration = 0, position = 0),
                snapshot(1, "conflict", completed = true, duration = 0, position = 1),
                snapshot(1, "conflict", completed = true, duration = -1, position = 0),
                snapshot(1, "applied", completed = true, duration = 0),
                snapshot(1, "duplicate", completed = true, duration = 0)
            )) {
                server.enqueue(invalid)
                assertTrue(sync(key))
            }
            server.enqueue(snapshot(1, "conflict", completed = true, duration = 0))
            assertFalse(sync(key))
            assertTrue(repository.playbackOutbox.pending(key.serverKey, key.accountId).isEmpty())
            assertFalse(requireNotNull(gateway.localResume(session, "item")).completed)
        }

    @Test
    fun `blocked forty percent then finish survives cancellation and duplicate retry`() =
        connectedGatewayTest { server, session, key ->
            seedReadyCopy(key, "item", "d", byteArrayOf(1))
            val writer = requireNotNull(gateway.localCopy(session, "item")?.writer)
            assertEquals(0, server.requestCount)
            assertTrue(gateway.saveLocalResume(session, "item", 20.0, 100.0, false, writer))
            assertTrue(gateway.saveLocalResume(session, "item", 40.0, 100.0, false, writer))
            val scheduled = playbackScheduler.enqueued.single()
            assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, scheduled.policy)
            assertEquals(
                NetworkType.CONNECTED,
                scheduled.request.workSpec.constraints.requiredNetworkType
            )
            assertTrue(
                scheduled.request.tags.contains(
                    DownloadWorkIdentity.accountTag(key.serverKey, key.accountId)
                )
            )
            server.enqueue(snapshot(0))
            server.enqueue(MockResponse.Builder().headersDelay(2, TimeUnit.SECONDS).build())
            val pass = async(Dispatchers.IO) { sync(key) }
            assertEquals("GET", server.awaitRequest().method)
            val first = requireNotNull(server.awaitRequest().body).utf8()
            assertTrue(first.contains("\"position_seconds\":40.0"))
            assertTrue(first.contains("\"expected_viewer\":\"user-1\""))
            assertTrue(first.contains("\"base_revision\":0"))
            assertTrue(gateway.saveLocalResume(session, "item", 100.0, 100.0, true, writer))
            assertEquals(2, playbackScheduler.enqueued.size)
            pass.cancelAndJoin()
            assertTrue(requireNotNull(gateway.localResume(session, "item")).completed)
            playbackScheduler.enqueued.clear()
            server.enqueue(offlineJsonResponse(503, "{}"))
            lifecycle.onRestore(session)
            server.awaitRequest()
            assertEquals(scheduled.name, playbackScheduler.enqueued.single().name)
            server.enqueue(snapshot(1, "duplicate"))
            server.enqueue(snapshot(2, "applied", completed = true))
            assertFalse(sync(key))
            assertEquals(first, requireNotNull(server.awaitRequest().body).utf8())
            val finish = requireNotNull(server.awaitRequest().body).utf8()
            assertTrue(finish.contains("\"base_revision\":1"))
            assertTrue(finish.contains("\"position_seconds\":100.0"))
            assertTrue(repository.playbackOutbox.pending(key.serverKey, key.accountId).isEmpty())
        }

    @Test
    fun `nonzero discovery retires remote writes but same copy keeps local completion`() =
        connectedGatewayTest { server, session, key ->
            seedReadyCopy(key, "item", "d", byteArrayOf(1))
            val writer = requireNotNull(gateway.localCopy(session, "item")?.writer)
            gateway.saveLocalResume(session, "item", 40.0, 100.0, false, writer)
            server.enqueue(snapshot(5))
            assertFalse(sync(key))
            assertTrue(gateway.saveLocalResume(session, "item", 100.0, 100.0, true, writer))
            assertFalse(sync(key))
            assertEquals(1, server.requestCount)
            assertTrue(requireNotNull(gateway.localResume(session, "item")).completed)
            lifecycle.onSignOut(session)
            seedReadyCopy(key, "item", "d", byteArrayOf(2))
            assertFalse(gateway.saveLocalResume(session, "item", 35.0, 100.0, false, writer))
        }

    @Test
    fun `refresh seeds revision and reconnect retries frozen payload until conflict`() =
        connectedGatewayTest { server, session, key ->
            seedReadyCopy(key, "item", "d", byteArrayOf(1))
            server.enqueueDownloads(downloadResponse("d", "item", fileSize = 1))
            gateway.syncServerDownloads(session)
            server.awaitRequest()
            assertEquals(ExistingWorkPolicy.KEEP, playbackScheduler.enqueued.single().policy)
            server.enqueue(snapshot(7))
            assertFalse(sync(key, refresh = true))
            assertEquals("GET", server.awaitRequest().method)
            val writer = requireNotNull(gateway.localCopy(session, "item")?.writer)
            gateway.saveLocalResume(session, "item", 40.0, 100.0, false, writer)
            server.enqueue(offlineJsonResponse(503, "{}"))
            assertTrue(sync(key))
            val sent = requireNotNull(server.awaitRequest().body).utf8()
            assertTrue(sent.contains("\"base_revision\":7"))
            gateway.saveLocalResume(session, "item", 100.0, 100.0, true, writer)
            for (invalid in listOf(
                snapshot(10, "applied"),
                snapshot(8, "applied", item = "other")
            )) {
                server.enqueue(invalid)
                assertTrue(sync(key))
                assertEquals(sent, requireNotNull(server.awaitRequest().body).utf8())
            }
            server.enqueue(snapshot(9, "conflict"))
            assertFalse(sync(key))
            assertEquals(sent, requireNotNull(server.awaitRequest().body).utf8())
            assertTrue(repository.playbackOutbox.pending(key.serverKey, key.accountId).isEmpty())
            assertTrue(requireNotNull(gateway.localResume(session, "item")).completed)
        }

    @Test
    fun `late ack cannot cross logins and 409 expires only current login`() =
        connectedGatewayTest { server, session, key ->
            seedReadyCopy(key, "item", "d", byteArrayOf(1))
            gateway.saveLocalResume(session, "item", 40.0, 100.0)
            server.enqueue(snapshot(0))
            server.enqueue(
                snapshot(1, "applied").newBuilder().headersDelay(500, TimeUnit.MILLISECONDS).build()
            )
            val pass = async(Dispatchers.IO) { sync(key) }
            server.awaitRequest()
            val sent = requireNotNull(server.awaitRequest().body).utf8()
            sessionGateway.replaceLogin()
            assertFalse(pass.await())
            server.enqueue(offlineJsonResponse(409, "{}"))
            assertFalse(sync(key))
            assertEquals(sent, requireNotNull(server.awaitRequest().body).utf8())
            assertEquals(1, sessionGateway.unauthorizedCalls)
            assertTrue(repository.playbackOutbox.pending(key.serverKey, key.accountId).isEmpty())
            assertTrue(repository.listDownloads(key.serverKey, key.accountId).isEmpty())
        }

    @Test
    fun `legacy endpoint absence never permits blind writes`() =
        connectedGatewayTest { server, session, key ->
            seedReadyCopy(key, "item", "d", byteArrayOf(1))
            gateway.saveLocalResume(session, "item", 100.0, 100.0, true)
            server.enqueue(
                offlineJsonResponse(404, """{"code":"not_found","message":"endpoint not found"}""")
            )
            assertFalse(sync(key))
            assertEquals("GET", server.awaitRequest().method)
            assertEquals(1, server.requestCount)
            assertTrue(requireNotNull(gateway.localResume(session, "item")).completed)
        }

    private suspend fun OfflineGatewayFixture.sync(
        key: OfflineAccountKey,
        refresh: Boolean = false
    ): Boolean = OfflinePlaybackSync(
        sessionGateway,
        repository,
        SessionLifecycleCoordinator(sessionGateway, lifecycle)
    ).run(key, refresh)

    private fun snapshot(
        revision: Int,
        outcome: String = "current",
        completed: Boolean = false,
        item: String = "item",
        duration: Int = 100,
        position: Int = if (completed) duration else 40
    ): MockResponse {
        val state = if (revision == 0) {
            "null"
        } else {
            """{"media_item_id":"$item","position_seconds":$position,
               "duration_seconds":$duration,"completed":$completed,"updated_at":12}"""
        }
        return offlineJsonResponse(
            200,
            """{"viewer_id":"user-1","version":1,"transport_read_only":true,
               "state":$state,"revision":$revision,"outcome":"$outcome"}"""
        )
    }
}
