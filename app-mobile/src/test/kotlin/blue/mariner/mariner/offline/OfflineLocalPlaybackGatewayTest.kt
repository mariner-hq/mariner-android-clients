package blue.mariner.mariner.offline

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
class OfflineLocalPlaybackGatewayTest {
    @Test
    fun `save read and clear local resume through gateway with account fencing`() = gatewayTest {
        val session = offlineTestSession(userId = "user-1")
        sessionGateway.sessionState.value = session
        val key = keyFor(session)
        repository.seedReadyCopy(
            key.serverKey,
            key.accountId,
            "item-1",
            "download-1",
            byteArrayOf(1, 2)
        )
        repository.seedReadyCopy(
            key.serverKey,
            "user-2",
            "item-1",
            "download-2",
            byteArrayOf(3, 4)
        )
        assertNull(gateway.localResume(session, "item-1"))
        assertTrue(gateway.saveLocalResume(session, "item-1", 12.5, 100.0, false))

        val saved = requireNotNull(gateway.localResume(session, "item-1"))
        assertEquals("item-1", saved.itemId)
        assertEquals(12.5, saved.positionSeconds, 0.0)
        assertEquals(100.0, saved.durationSeconds ?: 0.0, 0.0)
        assertFalse(saved.completed)
        assertEquals(now, saved.updatedAt)
        val copy = requireNotNull(gateway.localCopy(session, "item-1"))
        assertEquals(12.5, copy.resume?.positionSeconds ?: 0.0, 0.0)
        assertNull(gateway.localResume(session, "item-2"))
        assertFalse(gateway.saveLocalResume(session, "item-2", 5.0, 100.0, false))
        assertFalse(
            gateway.saveLocalResume(session, "item-1", Double.NaN, 100.0, false)
        )
        assertFalse(
            gateway.saveLocalResume(session, "item-1", -1.0, 100.0, false)
        )
        assertFalse(
            gateway.saveLocalResume(session, "item-1", 5.0, -10.0, false)
        )
        assertTrue(gateway.saveLocalResume(session, "item-1", 96.0, 100.0, false))
        assertTrue(requireNotNull(gateway.localResume(session, "item-1")).completed)
        assertTrue(gateway.saveLocalResume(session, "item-1", 10.0, 100.0, true))
        assertTrue(requireNotNull(gateway.localResume(session, "item-1")).completed)

        val staleOtherUser = session.copy(userId = "user-2")
        assertNull(gateway.localResume(staleOtherUser, "item-1"))
        assertFalse(gateway.saveLocalResume(staleOtherUser, "item-1", 1.0, 100.0, false))
        assertFalse(gateway.clearLocalResume(staleOtherUser, "item-1"))
        val staleOtherServer = session.copy(serverUrl = "https://other.example.com")
        assertNull(gateway.localResume(staleOtherServer, "item-1"))
        assertFalse(gateway.saveLocalResume(staleOtherServer, "item-1", 1.0, 100.0, false))
        val otherCopy = requireNotNull(
            repository.lookupLocalCopy(key.serverKey, "user-2", "item-1")
        )
        assertNull(otherCopy.resume)
        val active = requireNotNull(gateway.localResume(session, "item-1"))
        assertEquals(10.0, active.positionSeconds, 0.0)
        assertTrue(active.completed)

        assertTrue(gateway.clearLocalResume(session, "item-1"))
        assertFalse(gateway.clearLocalResume(session, "item-1"))
        assertNull(gateway.localResume(session, "item-1"))
        assertNull(gateway.localCopy(session, "item-1")?.resume)
        assertEquals(0, scheduler.enqueued.size)
    }

    @Test
    fun `local resume is removed on expiry delete and account purge`() = gatewayTest {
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
                byteArrayOf(1),
                expiresAt = now + 1_000L
            )
            assertTrue(gateway.saveLocalResume(session, "item-1", 20.0, 100.0, false))
            assertNotNull(gateway.localResume(session, "item-1"))
            now += 2_000L
            assertNull(gateway.localResume(session, "item-1"))
            assertFalse(gateway.saveLocalResume(session, "item-1", 30.0, 100.0, false))
            assertNull(gateway.localCopy(session, "item-1")?.resume)
            assertTrue(
                gateway.restoreLocalCatalogue(session).removedItemIds.contains("item-1")
            )
            assertNull(gateway.localResume(session, "item-1"))

            repository.seedReadyCopy(
                key.serverKey,
                key.accountId,
                "item-2",
                "download-2",
                byteArrayOf(2),
                expiresAt = now + 100_000L
            )
            assertTrue(gateway.saveLocalResume(session, "item-2", 15.0, 100.0, false))
            assertNotNull(gateway.localResume(session, "item-2"))
            val deleted = gateway.deleteDownload(session, "item-2")
                as OfflineDeleteDownloadOutcome.Success
            assertTrue(deleted.outcome.deleted)
            assertNull(gateway.localResume(session, "item-2"))
            assertNull(gateway.localCopy(session, "item-2"))
            assertFalse(gateway.saveLocalResume(session, "item-2", 5.0, 100.0, false))
            val deleteRequest = server.takeRequest()
            assertEquals("DELETE", deleteRequest.method)
            assertEquals("/api/v1/downloads/download-2", deleteRequest.target)

            repository.seedReadyCopy(
                key.serverKey,
                key.accountId,
                "item-3",
                "download-3",
                byteArrayOf(3),
                expiresAt = now + 100_000L
            )
            assertTrue(gateway.saveLocalResume(session, "item-3", 25.0, 100.0, false))
            assertTrue(gateway.signOutPurge(session).complete)
            assertNull(gateway.localResume(session, "item-3"))
            assertNull(gateway.localCopy(session, "item-3"))
            assertFalse(gateway.saveLocalResume(session, "item-3", 5.0, 100.0, false))
            assertFalse(gateway.pendingPurge(session))
            assertEquals(1, server.requestCount)
        }
    }
}
