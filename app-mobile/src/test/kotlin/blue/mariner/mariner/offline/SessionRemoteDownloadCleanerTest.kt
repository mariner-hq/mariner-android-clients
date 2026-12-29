package blue.mariner.mariner.offline

import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionRemoteDownloadCleanerTest {
    @Test
    fun `deletes nonblank download records with scoped headers and skips blank ids`() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(MockResponse.Builder().code(204).build())
                server.enqueue(MockResponse.Builder().code(204).build())
                server.start()
                val base = server.url("/").toString().trimEnd('/')
                val gateway = offlineGatewayFor(base)
                val cleaner = SessionRemoteDownloadCleaner(gateway)
                val key =
                    requireNotNull(
                        OfflineAccountIdentity.from(requireNotNull(gateway.session.value))
                    )

                val deleted = cleaner.cleanup(
                    key.serverKey,
                    key.accountId,
                    listOf(download("download-1"), download("download/2"), download(""))
                )

                assertTrue(deleted)
                val first = server.takeRequest()
                assertEquals("DELETE", first.method)
                assertEquals("/api/v1/downloads/download-1", first.target)
                assertEquals("Bearer session-token", first.headers["Authorization"])
                assertEquals("device-token", first.headers["X-Mariner-Device"])
                val second = server.takeRequest()
                assertEquals("DELETE", second.method)
                assertEquals("/api/v1/downloads/download%2F2", second.target)
                assertEquals(2, server.requestCount)
            }
        }

    @Test
    fun `returns false without network for missing or mismatched active session`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val base = server.url("/").toString().trimEnd('/')
            val gateway = offlineGatewayFor(base)
            gateway.sessionState.value = null
            val cleaner = SessionRemoteDownloadCleaner(gateway)
            assertFalse(cleaner.cleanup("server-key", "user-1", listOf(download("download-1"))))
            assertEquals(0, server.requestCount)

            val session = offlineTestSession(serverUrl = base, userId = "user-1")
            gateway.sessionState.value = session
            val key = requireNotNull(OfflineAccountIdentity.from(session))
            assertFalse(cleaner.cleanup(key.serverKey, "user-2", listOf(download("download-1"))))
            assertFalse(cleaner.cleanup("other", key.accountId, listOf(download("download-1"))))
            assertEquals(0, server.requestCount)
            assertTrue(cleaner.cleanup(key.serverKey, key.accountId, emptyList()))
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun `continues best effort deletes and reports failure for server errors`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().code(500).build())
            server.enqueue(MockResponse.Builder().code(204).build())
            server.enqueue(MockResponse.Builder().code(404).build())
            server.enqueue(MockResponse.Builder().code(500).build())
            server.start()
            val base = server.url("/").toString().trimEnd('/')
            val gateway = offlineGatewayFor(base)
            val cleaner = SessionRemoteDownloadCleaner(gateway)
            val key =
                requireNotNull(OfflineAccountIdentity.from(requireNotNull(gateway.session.value)))

            val result = cleaner.cleanup(
                key.serverKey,
                key.accountId,
                listOf(download("download-1"), download("download-2"), download("download-3"))
            )

            assertFalse(result)
            assertEquals(3, server.requestCount)
            assertFalse(
                cleaner.cleanup(
                    key.serverKey,
                    key.accountId,
                    listOf(download("download-4"))
                )
            )
            assertEquals(4, server.requestCount)
        }
    }

    @Test
    fun `treats already removed records as cleaned`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().code(404).build())
            server.enqueue(MockResponse.Builder().code(410).build())
            server.start()
            val base = server.url("/").toString().trimEnd('/')
            val gateway = offlineGatewayFor(base)
            val cleaner = SessionRemoteDownloadCleaner(gateway)
            val key =
                requireNotNull(OfflineAccountIdentity.from(requireNotNull(gateway.session.value)))

            assertTrue(
                cleaner.cleanup(
                    key.serverKey,
                    key.accountId,
                    listOf(download("download-1"), download("download-2"))
                )
            )
        }
    }

    @Test
    fun `late cleanup 401 stops the batch without expiring same user replacement`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val gateway = offlineGatewayFor(server.url("/").toString().trimEnd('/'))
            val session = checkNotNull(gateway.session.value)
            val key = checkNotNull(OfflineAccountIdentity.from(session))
            server.replaceLoginOnRequest(gateway)
            val result = SessionRemoteDownloadCleaner(gateway).cleanup(
                key.serverKey,
                key.accountId,
                listOf(download("first"), download("second"))
            )
            assertFalse(result)
            assertEquals(1, server.requestCount)
            assertEquals(0, gateway.unauthorizedCalls)
            assertEquals(session, gateway.session.value)
        }
    }

    @Test
    fun `unauthorized cleanup routes session expiry and stops`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                offlineJsonResponse(401, """{"code":"unauthorized","message":"session-token"}""")
            )
            server.enqueue(MockResponse.Builder().code(204).build())
            server.start()
            val base = server.url("/").toString().trimEnd('/')
            val gateway = offlineGatewayFor(base)
            val cleaner = SessionRemoteDownloadCleaner(gateway)
            val key =
                requireNotNull(OfflineAccountIdentity.from(requireNotNull(gateway.session.value)))

            val result = cleaner.cleanup(
                key.serverKey,
                key.accountId,
                listOf(download("download-1"), download("download-2"))
            )

            assertFalse(result)
            assertEquals(1, gateway.unauthorizedCalls)
            assertNull(gateway.sessionState.value)
            assertEquals(1, server.requestCount)
        }
    }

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
