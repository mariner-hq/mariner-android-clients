package blue.mariner.mariner.offline

import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionRemoteDownloadCleanerTest {
    @Test
    fun `deletes nonblank download records with scoped headers and skips blank ids`() =
        offlineServerTest {
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(MockResponse.Builder().code(204).build())
            val cleaner = SessionRemoteDownloadCleaner(gateway)

            val deleted = cleaner.cleanupIds(key, "download-1", "download/2", "")

            assertTrue(deleted)
            val first = server.awaitRequest()
            assertEquals("DELETE", first.method)
            assertEquals("/api/v1/downloads/download-1", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            assertEquals("device-token", first.headers["X-Mariner-Device"])
            val second = server.awaitRequest()
            assertEquals("DELETE", second.method)
            assertEquals("/api/v1/downloads/download%2F2", second.target)
            assertEquals(2, server.requestCount)
        }

    @Test
    fun `returns false without network for missing or mismatched active session`() =
        offlineServerTest {
            gateway.sessionState.value = null
            val cleaner = SessionRemoteDownloadCleaner(gateway)
            assertFalse(cleaner.cleanup("server-key", "user-1", listOf(download("download-1"))))
            assertEquals(0, server.requestCount)

            gateway.sessionState.value = session
            assertFalse(cleaner.cleanup(key.serverKey, "user-2", listOf(download("download-1"))))
            assertFalse(cleaner.cleanup("other", key.accountId, listOf(download("download-1"))))
            assertEquals(0, server.requestCount)
            assertTrue(cleaner.cleanup(key.serverKey, key.accountId, emptyList()))
            assertEquals(0, server.requestCount)
        }

    @Test
    fun `continues best effort deletes and reports failure for server errors`() =
        offlineServerTest {
            server.enqueue(MockResponse.Builder().code(500).build())
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(MockResponse.Builder().code(404).build())
            server.enqueue(MockResponse.Builder().code(500).build())
            val cleaner = SessionRemoteDownloadCleaner(gateway)

            val result = cleaner.cleanupIds(key, "download-1", "download-2", "download-3")

            assertFalse(result)
            assertEquals(3, server.requestCount)
            assertFalse(cleaner.cleanupIds(key, "download-4"))
            assertEquals(4, server.requestCount)
        }

    @Test
    fun `treats already removed records as cleaned`() = offlineServerTest {
        server.enqueue(MockResponse.Builder().code(404).build())
        server.enqueue(MockResponse.Builder().code(410).build())
        val cleaner = SessionRemoteDownloadCleaner(gateway)

        assertTrue(cleaner.cleanupIds(key, "download-1", "download-2"))
    }

    @Test
    fun `late cleanup 401 stops the batch without expiring same user replacement`() =
        offlineServerTest {
            server.replaceLoginOnRequest(gateway)
            val cleaner = SessionRemoteDownloadCleaner(gateway)
            val result = cleaner.cleanupIds(key, "first", "second")
            assertFalse(result)
            assertEquals(1, server.requestCount)
            assertEquals(0, gateway.unauthorizedCalls)
            assertEquals(session, gateway.session.value)
        }

    @Test
    fun `unauthorized cleanup routes session expiry and stops`() = offlineServerTest {
        server.enqueue(
            offlineJsonResponse(401, """{"code":"unauthorized","message":"session-token"}""")
        )
        server.enqueue(MockResponse.Builder().code(204).build())
        val cleaner = SessionRemoteDownloadCleaner(gateway)

        val result = cleaner.cleanupIds(key, "download-1", "download-2")

        assertFalse(result)
        assertEquals(1, gateway.unauthorizedCalls)
        assertNull(gateway.sessionState.value)
        assertEquals(1, server.requestCount)
    }

    private suspend fun SessionRemoteDownloadCleaner.cleanupIds(
        key: OfflineAccountKey,
        vararg ids: String
    ) = cleanup(key.serverKey, key.accountId, ids.map(::download))

    private fun download(downloadId: String): OfflineDownloadEntity = OfflineDownloadEntity(
        serverKey = "server-key",
        accountId = "user-1",
        itemId = "item-$downloadId",
        title = "Title",
        filePath = "",
        sizeBytes = 0,
        state = "deleting",
        createdAt = 1,
        updatedAt = 1,
        downloadId = downloadId
    )
}
