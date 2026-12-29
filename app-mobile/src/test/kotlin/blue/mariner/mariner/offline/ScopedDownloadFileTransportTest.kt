package blue.mariner.mariner.offline

import blue.mariner.mariner.core.offline.DownloadTransferException
import blue.mariner.mariner.core.offline.DownloadTransferProgress
import blue.mariner.mariner.core.offline.DownloadTransportRequest
import blue.mariner.mariner.core.offline.OfflineDownloadErrorCodes
import blue.mariner.mariner.core.session.Session
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ScopedDownloadFileTransportTest {
    private lateinit var root: File

    @Before
    fun setUp() {
        root = Files.createTempDirectory("offline-transport").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun `streams file with progress and scoped headers`() = runBlocking {
        val body = "x".repeat(20_000)
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "video/mp4")
                    .addHeader("Content-Disposition", "attachment; filename=\"copy.mp4\"")
                    .body(body)
                    .build()
            )
            server.start()
            val gateway = gatewayFor(server)
            val session = requireNotNull(gateway.session.value)
            var now = 1_000L
            val transport = ScopedDownloadFileTransport(
                sessionGateway = gateway,
                clock = {
                    now += 100L
                    now
                },
                progressIntervalBytes = 1L,
                progressIntervalMillis = 0L
            )
            val destination = File(root, "copy.bin")
            val progress = mutableListOf<DownloadTransferProgress>()

            val written = transport.download(
                request = transportRequest(
                    session,
                    downloadId = "download/1",
                    expected = body.length.toLong()
                ),
                destination = destination,
                onProgress = { progress.add(it) }
            )

            assertEquals(body.length.toLong(), written)
            assertEquals(body, destination.readText())
            assertTrue(progress.size >= 2)
            assertTrue(
                progress.zipWithNext().all { (first, second) ->
                    second.doneBytes >= first.doneBytes
                }
            )
            val last = progress.last()
            assertEquals(body.length.toLong(), last.doneBytes)
            assertEquals(body.length.toLong(), last.totalBytes)
            assertEquals(100.0, last.percent ?: 0.0, 0.0)
            assertTrue((last.rateBytesPerSecond ?: 0.0) > 0.0)
            val recorded = server.takeRequest()
            assertEquals("GET", recorded.method)
            assertEquals("/api/v1/downloads/download%2F1/file", recorded.target)
            assertEquals("Bearer session-token", recorded.headers["Authorization"])
            assertEquals("device-token", recorded.headers["X-Mariner-Device"])
            assertEquals("fr-CA", recorded.headers["Accept-Language"])
        }
    }

    @Test
    fun `accepts a complete partial content response with range metadata`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(206)
                    .addHeader("Content-Type", "video/mp4")
                    .addHeader("Content-Length", "4")
                    .addHeader("Content-Range", "bytes 0-3/4")
                    .body("data")
                    .build()
            )
            server.start()
            val gateway = gatewayFor(server)
            val session = requireNotNull(gateway.session.value)
            val transport = ScopedDownloadFileTransport(gateway)
            val destination = File(root, "range.bin")
            val progress = mutableListOf<DownloadTransferProgress>()

            val written = transport.download(
                request = transportRequest(session, expected = 4),
                destination = destination,
                onProgress = { progress.add(it) }
            )

            assertEquals(4L, written)
            assertArrayEquals("data".toByteArray(), destination.readBytes())
            assertEquals(4L, progress.last().totalBytes)
            assertEquals(100.0, progress.last().percent ?: 0.0, 0.0)
        }
    }

    @Test
    fun `maps retryable and fatal http failures without leaking text or partial files`() =
        runBlocking {
            val cases = listOf(
                408 to true,
                429 to true,
                500 to true,
                503 to true,
                400 to false,
                403 to false,
                404 to false,
                409 to false,
                422 to false
            )
            MockWebServer().use { server ->
                server.start()
                val gateway = gatewayFor(server)
                val session = requireNotNull(gateway.session.value)
                val transport = ScopedDownloadFileTransport(gateway)
                for ((status, retryable) in cases) {
                    server.enqueue(
                        offlineJsonResponse(
                            status,
                            """{"code":"failure","message":"session-token"}"""
                        )
                    )
                    val destination = File(root, "error-$status.bin")
                    val error = expectFailure {
                        transport.download(
                            transportRequest(session, expected = 4),
                            destination,
                            {}
                        )
                    }
                    assertEquals("http_$status", error.errorCode)
                    assertEquals(retryable, error.retryable)
                    assertFalse(destination.exists())
                    assertEquals("http_$status", error.message)
                    assertFalse(error.toString().contains("session-token"))
                    assertFalse(error.toString().contains("localhost"))
                }
            }
        }

    @Test
    fun `maps network and timeout failures as retryable`() = runBlocking {
        val closedPort = ServerSocket(0).use { it.localPort }
        val baseUrl = "http://127.0.0.1:$closedPort"
        val gateway = offlineGatewayFor(baseUrl)
        val session = requireNotNull(gateway.session.value)
        val networkError = expectFailure {
            ScopedDownloadFileTransport(gateway).download(
                transportRequest(session, expected = 4),
                File(root, "network.bin"),
                {}
            )
        }
        assertEquals("network", networkError.errorCode)
        assertTrue(networkError.retryable)
        assertFalse(File(root, "network.bin").exists())

        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("late")
                    .headersDelay(1, TimeUnit.SECONDS)
                    .build()
            )
            server.start()
            val timeoutGateway = gatewayFor(server)
            val timeoutSession = requireNotNull(timeoutGateway.session.value)
            val timeoutTransport = ScopedDownloadFileTransport(
                sessionGateway = timeoutGateway,
                readTimeoutMillis = 100L
            )
            val timeoutError = expectFailure {
                timeoutTransport.download(
                    transportRequest(timeoutSession, expected = 4),
                    File(root, "timeout.bin"),
                    {}
                )
            }
            assertEquals("timeout", timeoutError.errorCode)
            assertTrue(timeoutError.retryable)
            assertFalse(File(root, "timeout.bin").exists())
        }
    }

    @Test
    fun `rejects incomplete or mismatched content and removes destination`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .code(206)
                    .addHeader("Content-Length", "2")
                    .addHeader("Content-Range", "bytes 0-1/10")
                    .body("ab")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(206)
                    .addHeader("Content-Length", "2")
                    .addHeader("Content-Range", "bytes 2-3/10")
                    .body("cd")
                    .build()
            )
            server.start()
            val gateway = gatewayFor(server)
            val session = requireNotNull(gateway.session.value)
            val transport = ScopedDownloadFileTransport(gateway)
            val firstDestination = File(root, "short.bin")
            val firstError = expectFailure {
                transport.download(transportRequest(session, expected = 10), firstDestination, {})
            }
            assertFalse(firstError.retryable)
            assertFalse(firstDestination.exists())

            val secondDestination = File(root, "partial.bin")
            val secondError = expectFailure {
                transport.download(transportRequest(session, expected = 10), secondDestination, {})
            }
            assertFalse(secondError.retryable)
            assertFalse(secondDestination.exists())
        }
    }

    @Test
    fun `rejects invalid partial content range and no content responses`() = runBlocking {
        val responses = listOf(
            "missing-range" to MockResponse.Builder()
                .code(206)
                .addHeader("Content-Length", "4")
                .body("data")
                .build(),
            "malformed-range" to MockResponse.Builder()
                .code(206)
                .addHeader("Content-Range", "bytes 0-3")
                .body("data")
                .build(),
            "bad-total-range" to MockResponse.Builder()
                .code(206)
                .addHeader("Content-Range", "bytes 0-3/3")
                .body("data")
                .build(),
            "empty-partial" to MockResponse.Builder()
                .code(206)
                .addHeader("Content-Length", "0")
                .addHeader("Content-Range", "bytes 0-3/4")
                .body("")
                .build(),
            "no-content" to MockResponse.Builder().code(204).build(),
            "reset-content" to MockResponse.Builder().code(205).build()
        )
        MockWebServer().use { server ->
            responses.forEach { (_, response) -> server.enqueue(response) }
            server.start()
            val gateway = gatewayFor(server)
            val session = requireNotNull(gateway.session.value)
            val transport = ScopedDownloadFileTransport(gateway)
            for ((name, _) in responses) {
                val destination = File(root, "$name.bin")
                val error = expectFailure {
                    transport.download(transportRequest(session, expected = 4), destination, {})
                }
                assertEquals(
                    "case $name",
                    ScopedDownloadFileTransport.ERROR_INVALID_RESPONSE,
                    error.errorCode
                )
                assertFalse(error.retryable)
                assertFalse(destination.exists())
            }
            assertEquals(responses.size, server.requestCount)
        }
    }

    @Test
    fun `cancellation during open wins even when socket close reaches IO first`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.Stall).build())
            server.start()
            val gateway = gatewayFor(server)
            val session = requireNotNull(gateway.session.value)
            val destination = File(root, "cancel.bin")
            val io = Executors.newSingleThreadExecutor()
            io.asCoroutineDispatcher().use { dispatcher ->
                val cancellingThread = Thread.currentThread()
                // Run the close continuation inline. Drain the IO worker before cancellation
                // advances to the next child, forcing the interrupted open to return first.
                val caller = Executor { task ->
                    task.run()
                    if (Thread.currentThread() === cancellingThread) {
                        io.submit {}.get(2, TimeUnit.SECONDS)
                    }
                }.asCoroutineDispatcher()
                val transport = ScopedDownloadFileTransport(gateway, ioDispatcher = dispatcher)
                val job = launch(caller, start = CoroutineStart.UNDISPATCHED) {
                    transport.download(transportRequest(session, expected = 4), destination, {})
                }
                val request = withContext(Dispatchers.IO) {
                    server.takeRequest(2, TimeUnit.SECONDS)
                }
                assertNotNull(request)
                withTimeout(3_000) { job.cancelAndJoin() }
                assertTrue(job.isCancelled)
                assertFalse(destination.exists())
            }
        }
    }

    @Test
    fun `cancellation cancels the blocked request and removes staging bytes`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse.Builder()
                    .body("part")
                    .setHeader("Content-Length", 8)
                    .onResponseEnd(SocketEffect.Stall)
                    .build()
            )
            server.start()
            val gateway = gatewayFor(server)
            val session = requireNotNull(gateway.session.value)
            val destination = File(root, "cancel.bin")
            val staged = CompletableDeferred<Unit>()
            val job = launch(Dispatchers.Default) {
                ScopedDownloadFileTransport(gateway, progressIntervalBytes = 1L).download(
                    transportRequest(session, expected = 8),
                    destination
                ) { progress ->
                    if (progress.doneBytes == 4L) staged.complete(Unit)
                }
            }
            withTimeout(2_000) { staged.await() }
            assertEquals("part", destination.readText())
            assertTrue(job.isActive)
            withTimeout(3_000) { job.cancelAndJoin() }
            assertTrue(job.isCancelled)
            assertFalse(destination.exists())
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `rejects account mismatch invalid ids and signed out sessions without network`() =
        runBlocking {
            MockWebServer().use { server ->
                server.start()
                val gateway = gatewayFor(server)
                val session = requireNotNull(gateway.session.value)
                val destination = File(root, "rejected.bin")
                val mismatch = expectFailure {
                    ScopedDownloadFileTransport(gateway).download(
                        transportRequest(session, accountId = "user-2", expected = 4),
                        destination,
                        {}
                    )
                }
                assertEquals(OfflineDownloadErrorCodes.SESSION_INACTIVE, mismatch.errorCode)
                assertFalse(mismatch.retryable)

                val wrongServer = expectFailure {
                    ScopedDownloadFileTransport(gateway).download(
                        transportRequest(session, expected = 4).copy(serverKey = "other"),
                        destination,
                        {}
                    )
                }
                assertEquals(OfflineDownloadErrorCodes.SESSION_INACTIVE, wrongServer.errorCode)

                val invalidId = expectFailure {
                    ScopedDownloadFileTransport(gateway).download(
                        transportRequest(session, downloadId = "../secret", expected = 4),
                        destination,
                        {}
                    )
                }
                assertEquals(ScopedDownloadFileTransport.ERROR_INVALID_REQUEST, invalidId.errorCode)
                assertFalse(invalidId.retryable)

                gateway.sessionState.value = null
                val signedOut = expectFailure {
                    ScopedDownloadFileTransport(gateway).download(
                        transportRequest(session, expected = 4),
                        destination,
                        {}
                    )
                }
                assertEquals(OfflineDownloadErrorCodes.SESSION_INACTIVE, signedOut.errorCode)
                assertEquals(0, server.requestCount)
                assertFalse(destination.exists())
            }
        }

    @Test
    fun `late transfer 401 removes staging bytes and preserves same user replacement`() =
        runBlocking {
            MockWebServer().use { server ->
                server.start()
                val gateway = gatewayFor(server)
                val session = requireNotNull(gateway.session.value)
                server.replaceLoginOnRequest(gateway)
                val destination = File(root, "late.bin").apply { writeText("partial") }
                val error = expectFailure {
                    ScopedDownloadFileTransport(gateway).download(
                        transportRequest(session, expected = 4),
                        destination,
                        {}
                    )
                }
                assertEquals(OfflineDownloadErrorCodes.SESSION_INACTIVE, error.errorCode)
                assertFalse(error.retryable)
                assertFalse(destination.exists())
                assertEquals(0, gateway.unauthorizedCalls)
                assertEquals(session, gateway.session.value)
            }
        }

    @Test
    fun `unauthorized response expires session and records session inactive`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                offlineJsonResponse(401, """{"code":"unauthorized","message":"session-token"}""")
            )
            server.start()
            val gateway = gatewayFor(server)
            val session = requireNotNull(gateway.session.value)
            val destination = File(root, "expired.bin")
            val error = expectFailure {
                ScopedDownloadFileTransport(gateway).download(
                    transportRequest(session, expected = 4),
                    destination,
                    {}
                )
            }
            assertEquals(OfflineDownloadErrorCodes.SESSION_INACTIVE, error.errorCode)
            assertFalse(error.retryable)
            assertEquals(1, gateway.unauthorizedCalls)
            assertEquals(null, gateway.sessionState.value)
            assertFalse(error.toString().contains("session-token"))
            assertFalse(error.toString().contains("/api/v1/"))
            assertFalse(destination.exists())
        }
    }

    @Test
    fun `strips credentials on cross origin and out of mount redirects`() = runBlocking {
        MockWebServer().use { allowed ->
            MockWebServer().use { other ->
                allowed.start()
                other.start()
                allowed.enqueue(
                    MockResponse.Builder()
                        .code(302)
                        .addHeader("Location", other.url("/copy.mp4").toString())
                        .build()
                )
                other.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "video/mp4")
                        .body("cross-origin")
                        .build()
                )
                val base = allowed.url("/mariner/").toString().trimEnd('/')
                val gateway = offlineGatewayFor(base)
                val session = requireNotNull(gateway.session.value)
                val destination = File(root, "cross-origin.bin")

                val written = ScopedDownloadFileTransport(gateway).download(
                    transportRequest(session, expected = 12),
                    destination,
                    {}
                )

                assertEquals(12L, written)
                assertEquals("cross-origin", destination.readText())
                val first = allowed.takeRequest()
                assertEquals("/mariner/api/v1/downloads/download-1/file", first.target)
                assertEquals("Bearer session-token", first.headers["Authorization"])
                assertEquals("device-token", first.headers["X-Mariner-Device"])
                assertEquals("fr-CA", first.headers["Accept-Language"])
                val second = other.takeRequest()
                assertEquals("/copy.mp4", second.target)
                assertEquals(null, second.headers["Authorization"])
                assertEquals(null, second.headers["X-Mariner-Device"])
                assertEquals(null, second.headers["Accept-Language"])
            }
        }

        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder()
                    .code(302)
                    .addHeader("Location", server.url("/other/copy.mp4").toString())
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "video/mp4")
                    .body("outside-mount")
                    .build()
            )
            val base = server.url("/mariner/").toString().trimEnd('/')
            val gateway = offlineGatewayFor(base)
            val session = requireNotNull(gateway.session.value)
            val destination = File(root, "out-of-mount.bin")

            ScopedDownloadFileTransport(gateway).download(
                transportRequest(session, expected = 13),
                destination,
                {}
            )

            assertEquals("outside-mount", destination.readText())
            val first = server.takeRequest()
            assertEquals("/mariner/api/v1/downloads/download-1/file", first.target)
            assertEquals("Bearer session-token", first.headers["Authorization"])
            val second = server.takeRequest()
            assertEquals("/other/copy.mp4", second.target)
            assertEquals(null, second.headers["Authorization"])
            assertEquals(null, second.headers["X-Mariner-Device"])
            assertEquals(null, second.headers["Accept-Language"])
        }
    }

    private fun gatewayFor(server: MockWebServer): OfflineFakeSessionGateway =
        offlineGatewayFor(server.url("/").toString().trimEnd('/'))

    private fun transportRequest(
        session: Session,
        accountId: String = session.userId,
        downloadId: String = "download-1",
        expected: Long = 0L
    ): DownloadTransportRequest {
        val key = requireNotNull(OfflineAccountIdentity.from(session))
        return DownloadTransportRequest(
            serverKey = key.serverKey,
            accountId = accountId,
            itemId = "item-1",
            downloadId = downloadId,
            container = "mp4",
            expectedSizeBytes = expected
        )
    }

    private suspend fun expectFailure(block: suspend () -> Unit): DownloadTransferException {
        try {
            block()
            fail("Expected DownloadTransferException")
            throw AssertionError("unreachable")
        } catch (error: DownloadTransferException) {
            return error
        }
    }
}
