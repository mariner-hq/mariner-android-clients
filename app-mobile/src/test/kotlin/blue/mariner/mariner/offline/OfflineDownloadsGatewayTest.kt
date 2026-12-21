package blue.mariner.mariner.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ExistingWorkPolicy
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.DownloadCodecResponse
import blue.mariner.mariner.core.api.DownloadOptionsResponse
import blue.mariner.mariner.core.api.DownloadOriginalResponse
import blue.mariner.mariner.core.api.DownloadProgressResponse
import blue.mariner.mariner.core.api.DownloadRequest
import blue.mariner.mariner.core.api.DownloadTierResponse
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.DownloadWorkIdentity
import blue.mariner.mariner.core.offline.OfflineDatabase
import blue.mariner.mariner.core.offline.OfflineDeleteOutcome
import blue.mariner.mariner.core.offline.OfflineDownloadCoordinator
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.core.offline.OfflineFileStore
import blue.mariner.mariner.core.offline.OfflineRemoteDownloadCleaner
import blue.mariner.mariner.core.offline.WorkManagerDownloadQueue
import blue.mariner.mariner.core.session.Session
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineDownloadsGatewayTest {
    private lateinit var database: OfflineDatabase
    private lateinit var root: File
    private lateinit var repository: OfflineDownloadRepository
    private lateinit var scheduler: RecordingScheduler
    private lateinit var queue: WorkManagerDownloadQueue
    private lateinit var sessionGateway: OfflineFakeSessionGateway
    private lateinit var gateway: SessionOfflineDownloadsGateway
    private var now = 1_000_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, OfflineDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        root = Files.createTempDirectory("offline-gateway").toFile()
        repository = OfflineDownloadRepository(
            database = database,
            fileStore = OfflineFileStore(root, clock = { now }),
            clock = { now }
        )
        scheduler = RecordingScheduler()
        queue = WorkManagerDownloadQueue(scheduler)
        sessionGateway = OfflineFakeSessionGateway(null)
        val cleaner = SessionRemoteDownloadCleaner(sessionGateway)
        val coordinator = OfflineDownloadCoordinator(repository, queue, cleaner)
        gateway = SessionOfflineDownloadsGateway(
            sessionGateway = sessionGateway,
            repository = repository,
            coordinator = coordinator,
            queue = queue,
            clock = { now }
        )
    }

    @After
    fun tearDown() {
        database.close()
        root.deleteRecursively()
    }

    @Test
    fun `sync maps server downloads enqueues ready work and cancels stale rows`() = runBlocking {
        MockWebServer().use { server ->
            val downloads = listOf(
                downloadResponse(
                    id = "download-1",
                    mediaItemId = "item-1",
                    status = "ready",
                    title = "Movie One",
                    container = "mkv",
                    videoCodec = "hevc",
                    audioCodec = "opus",
                    tierName = "1080p",
                    estimatedBytes = 12,
                    fileSize = 10,
                    progress = DownloadProgressResponse(10, 10, "bytes", 100.0, 1.5),
                    expiresAt = now + 100_000L,
                    readyAt = now - 1_000L,
                    deviceLabel = "Tablet",
                    createdAt = 500
                ),
                downloadResponse(
                    id = "download-2",
                    mediaItemId = "item-2",
                    status = "preparing",
                    estimatedBytes = 20,
                    progress = DownloadProgressResponse(5, 20, "bytes", 25.0, 0.5),
                    waitingReason = "playback_active"
                ),
                downloadResponse(
                    id = "download-3",
                    mediaItemId = "item-3",
                    status = "failed",
                    estimatedBytes = 7,
                    error = "prepare_failed"
                )
            )
            server.enqueue(offlineJsonResponse(200, downloadListJson(downloads)))
            server.start()
            val session = connectTo(server)
            val key = keyFor(session)
            repository.seedReadyCopy(
                key.serverKey,
                key.accountId,
                "item-4",
                "download-old",
                byteArrayOf(1, 2)
            )
            repository.seedReadyCopy(
                key.serverKey,
                key.accountId,
                "item-5",
                "download-5",
                byteArrayOf(9)
            )
            val pending = repository.deleteDownload(
                key.serverKey,
                key.accountId,
                "item-5",
                OfflineRemoteDownloadCleaner { _, _, _ -> false }
            )
            assertTrue(pending.pending)

            val outcome = gateway.syncServerDownloads(session)

            val result = (outcome as OfflineSyncOutcome.Success).result
            assertEquals(3, result.upserted)
            assertEquals(1, result.enqueued)
            assertEquals(1, result.removedStale)

            val row1 = requireNotNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
            assertEquals("Movie One", row1.title)
            assertEquals("mkv", row1.container)
            assertEquals("hevc", row1.videoCodec)
            assertEquals("opus", row1.audioCodec)
            assertEquals("1080p", row1.tierName)
            assertEquals(DownloadServerStatus.READY, row1.serverStatus)
            assertEquals(DownloadLocalState.QUEUED, row1.localState)
            assertEquals(12L, row1.expectedSizeBytes)
            assertEquals(10L, row1.finalSizeBytes)
            assertEquals(10L, row1.progressDone)
            assertEquals(100.0, row1.progressPercent ?: 0.0, 0.0)
            assertEquals(1.5, row1.progressRate ?: 0.0, 0.0)
            assertEquals("bytes", row1.progressUnit)
            assertEquals(now + 100_000L, row1.expiresAt)
            assertEquals(now - 1_000L, row1.readyAt)
            assertEquals("Tablet", row1.deviceLabel)
            assertEquals(500L, row1.createdAt)

            val row2 = requireNotNull(repository.findItem(key.serverKey, key.accountId, "item-2"))
            assertEquals(DownloadServerStatus.PREPARING, row2.serverStatus)
            assertEquals(DownloadLocalState.QUEUED, row2.localState)
            assertEquals("playback_active", row2.waitingReason)
            val row3 = requireNotNull(repository.findItem(key.serverKey, key.accountId, "item-3"))
            assertEquals(DownloadServerStatus.FAILED, row3.serverStatus)
            assertEquals(DownloadLocalState.FAILED, row3.localState)
            assertEquals("prepare_failed", row3.error)
            assertNull(repository.findItem(key.serverKey, key.accountId, "item-4"))
            assertEquals(
                DownloadLocalState.DELETING,
                repository.findItem(key.serverKey, key.accountId, "item-5")?.localState
            )

            val expected = expectedWorkRequest(
                key.serverKey,
                key.accountId,
                "item-1",
                "download-1",
                "mkv"
            )
            val enqueued = scheduler.enqueued.single()
            assertEquals(expected.uniqueWorkName, enqueued.name)
            assertEquals(ExistingWorkPolicy.KEEP, enqueued.policy)
            assertEquals(expected.toWorkData(), enqueued.request.workSpec.input)
            assertNull(enqueued.request.workSpec.input.getString("token"))
            assertNull(enqueued.request.workSpec.input.getString("session_token"))
            assertNull(enqueued.request.workSpec.input.getString("device_token"))
            assertTrue(enqueued.request.tags.contains(expected.accountTag))
            assertTrue(enqueued.request.tags.contains(expected.itemTag))
            assertTrue(
                scheduler.cancelledNames.contains(
                    expectedWorkRequest(
                        key.serverKey,
                        key.accountId,
                        "item-2",
                        "download-2",
                        "mp4"
                    ).uniqueWorkName
                )
            )
            assertTrue(
                scheduler.cancelledNames.contains(
                    expectedWorkRequest(
                        key.serverKey,
                        key.accountId,
                        "item-4",
                        "download-old",
                        "mp4"
                    ).uniqueWorkName
                )
            )
            assertTrue(scheduler.pruned)
            val recorded = server.takeRequest()
            assertEquals("GET", recorded.method)
            assertEquals("/api/v1/downloads", recorded.target)
            assertEquals("Bearer session-token", recorded.headers["Authorization"])
            assertEquals("device-token", recorded.headers["X-Mariner-Device"])
            assertEquals("fr-CA", recorded.headers["Accept-Language"])
        }
    }

    @Test
    fun `sync keeps committed copies when server lists a new rendition without data loss`() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(
                    offlineJsonResponse(
                        200,
                        downloadListJson(
                            listOf(
                                downloadResponse("download-1", "item-1", fileSize = 4),
                                downloadResponse("download-2", "item-2", fileSize = 4)
                            )
                        )
                    )
                )
                server.start()
                val session = connectTo(server)
                val key = keyFor(session)
                repository.seedReadyCopy(
                    key.serverKey,
                    key.accountId,
                    "item-1",
                    "download-1",
                    byteArrayOf(1, 2, 3, 4)
                )
                repository.seedReadyCopy(
                    key.serverKey,
                    key.accountId,
                    "item-2",
                    "download-old",
                    byteArrayOf(5, 6)
                )

                val outcome = gateway.syncServerDownloads(session)

                val result = (outcome as OfflineSyncOutcome.Success).result
                assertEquals(2, result.upserted)
                assertEquals(0, result.enqueued)
                assertTrue(scheduler.enqueued.isEmpty())
                val firstCopy = requireNotNull(
                    repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1")
                )
                val secondCopy = requireNotNull(
                    repository.lookupLocalCopy(key.serverKey, key.accountId, "item-2")
                )
                assertEquals("download-1", firstCopy.downloadId)
                assertArrayEquals(byteArrayOf(1, 2, 3, 4), firstCopy.file.readBytes())
                assertEquals("download-old", secondCopy.downloadId)
                assertArrayEquals(byteArrayOf(5, 6), secondCopy.file.readBytes())
                val kept = requireNotNull(
                    repository.findItem(key.serverKey, key.accountId, "item-2")
                )
                assertEquals("download-old", kept.downloadId)
                assertEquals(DownloadLocalState.READY, kept.localState)
                assertEquals(
                    DownloadLocalState.READY,
                    repository.findItem(key.serverKey, key.accountId, "item-1")?.localState
                )
                assertTrue(
                    scheduler.cancelledNames.contains(
                        expectedWorkRequest(
                            key.serverKey,
                            key.accountId,
                            "item-1",
                            "download-1",
                            "mp4"
                        ).uniqueWorkName
                    )
                )
                assertTrue(
                    scheduler.cancelledNames.contains(
                        expectedWorkRequest(
                            key.serverKey,
                            key.accountId,
                            "item-2",
                            "download-2",
                            "mp4"
                        ).uniqueWorkName
                    )
                )
            }
        }

    @Test
    fun `sync maps unauthorized and expired session and fences account switch after response`() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(
                    offlineJsonResponse(
                        401,
                        """{"code":"unauthorized","message":"session-token"}"""
                    )
                )
                server.start()
                val session = connectTo(server)
                val failure = gateway.syncServerDownloads(session) as OfflineSyncOutcome.Failure
                val apiFailure = failure.failure as OfflineDownloadFailure.Api
                assertEquals(MarinerError.Unauthorized(), apiFailure.error)
                assertEquals(1, sessionGateway.unauthorizedCalls)
                assertNull(sessionGateway.sessionState.value)
            }

            MockWebServer().use { server ->
                val body = downloadListJson(
                    listOf(downloadResponse("download-1", "item-1", fileSize = 4))
                )
                server.enqueue(
                    MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "application/json")
                        .body(body)
                        .headersDelay(200, TimeUnit.MILLISECONDS)
                        .build()
                )
                server.start()
                val session = connectTo(server)
                val key = keyFor(session)
                val unauthorizedBefore = sessionGateway.unauthorizedCalls
                val deferred = async(Dispatchers.Default) {
                    gateway.syncServerDownloads(session)
                }
                val request = withContext(Dispatchers.IO) {
                    server.takeRequest(2, TimeUnit.SECONDS)
                }
                assertNotNull(request)
                sessionGateway.sessionState.value = session.copy(userId = "user-2")

                val outcome = deferred.await()

                val failure = outcome as OfflineSyncOutcome.Failure
                val apiFailure = failure.failure as OfflineDownloadFailure.Api
                assertTrue(apiFailure.error is MarinerError.Unauthorized)
                assertNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
                assertTrue(scheduler.enqueued.isEmpty())
                assertEquals("user-2", sessionGateway.sessionState.value?.userId)
                assertEquals(unauthorizedBefore, sessionGateway.unauthorizedCalls)
            }
        }

    @Test
    fun `request download maps ready and pending responses and typed api errors`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                offlineJsonResponse(
                    202,
                    downloadJson(
                        downloadResponse(
                            id = "download-1",
                            mediaItemId = "item/1",
                            status = "ready",
                            estimatedBytes = 4,
                            fileSize = 4
                        )
                    )
                )
            )
            server.enqueue(
                offlineJsonResponse(
                    202,
                    downloadJson(
                        downloadResponse(
                            id = "download-2",
                            mediaItemId = "item-2",
                            status = "queued",
                            estimatedBytes = 4
                        )
                    )
                )
            )
            server.enqueue(
                offlineJsonResponse(
                    422,
                    """{"code":"unprocessable_entity","message":"item must be probed first"}"""
                )
            )
            server.enqueue(
                offlineJsonResponse(401, """{"code":"unauthorized","message":"session-token"}""")
            )
            server.start()
            val session = connectTo(server)
            val key = keyFor(session)

            val ready = gateway.requestDownload(
                session,
                "item/1",
                DownloadRequest(tier = "1080p", videoCodec = "hevc")
            ) as OfflineRequestDownloadOutcome.Accepted
            assertNotNull(ready.workId)
            assertEquals("download-1", ready.download.downloadId)
            assertEquals(DownloadLocalState.QUEUED, ready.download.localState)
            val expected = expectedWorkRequest(
                key.serverKey,
                key.accountId,
                "item/1",
                "download-1",
                "mp4"
            )
            assertEquals(expected.uniqueWorkName, scheduler.enqueued.single().name)
            assertEquals(ExistingWorkPolicy.KEEP, scheduler.enqueued.single().policy)
            val post = server.takeRequest()
            assertEquals("POST", post.method)
            assertEquals("/api/v1/items/item%2F1/download", post.target)
            val postBody = checkNotNull(post.body).utf8()
            assertTrue(postBody.contains("\"tier\":\"1080p\""))
            assertTrue(postBody.contains("\"video_codec\":\"hevc\""))

            val pending = gateway.requestDownload(session, "item-2")
                as OfflineRequestDownloadOutcome.Accepted
            assertNull(pending.workId)
            assertEquals("download-2", pending.download.downloadId)
            assertEquals(DownloadServerStatus.QUEUED, pending.download.serverStatus)
            assertEquals(DownloadLocalState.QUEUED, pending.download.localState)
            assertEquals(1, scheduler.enqueued.size)
            assertTrue(
                scheduler.cancelledNames.contains(
                    expectedWorkRequest(
                        key.serverKey,
                        key.accountId,
                        "item-2",
                        "download-2",
                        "mp4"
                    ).uniqueWorkName
                )
            )

            val rejected = gateway.requestDownload(session, "item-3")
                as OfflineRequestDownloadOutcome.Failure
            assertEquals(
                MarinerError.Server(422, "item must be probed first", "unprocessable_entity"),
                (rejected.failure as OfflineDownloadFailure.Api).error
            )
            assertNull(repository.findItem(key.serverKey, key.accountId, "item-3"))

            val unauthorized = gateway.requestDownload(session, "item-4")
                as OfflineRequestDownloadOutcome.Failure
            assertEquals(
                MarinerError.Unauthorized(),
                (unauthorized.failure as OfflineDownloadFailure.Api).error
            )
            assertEquals(1, sessionGateway.unauthorizedCalls)
            assertNull(sessionGateway.sessionState.value)
        }
    }

    @Test
    fun `cancel retry and local id validation mirror server queue and repository`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                offlineJsonResponse(
                    200,
                    downloadJson(
                        downloadResponse(
                            id = "download-1",
                            mediaItemId = "item-1",
                            status = "cancelled",
                            estimatedBytes = 4,
                            error = "cancelled"
                        )
                    )
                )
            )
            server.enqueue(
                offlineJsonResponse(
                    200,
                    downloadJson(
                        downloadResponse(
                            id = "download-1",
                            mediaItemId = "item-1",
                            status = "ready",
                            estimatedBytes = 4,
                            fileSize = 4
                        )
                    )
                )
            )
            server.enqueue(
                offlineJsonResponse(
                    200,
                    downloadJson(
                        downloadResponse(
                            id = "download-1",
                            mediaItemId = "item-1",
                            status = "queued",
                            estimatedBytes = 4
                        )
                    )
                )
            )
            server.enqueue(
                offlineJsonResponse(
                    409,
                    """{"code":"conflict","message":"no active preparation"}"""
                )
            )
            server.start()
            val session = connectTo(server)
            val key = keyFor(session)
            repository.seedReadyCopy(
                key.serverKey,
                key.accountId,
                "item-1",
                "download-1",
                byteArrayOf(1, 2, 3, 4)
            )

            val cancelled = gateway.cancelDownload(session, "item-1", "download-1")
                as OfflineDownloadActionOutcome.Success
            assertEquals(DownloadLocalState.FAILED, cancelled.download.localState)
            assertEquals(DownloadServerStatus.CANCELLED, cancelled.download.serverStatus)
            assertEquals("", cancelled.download.relativePath)
            assertNull(repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1"))
            assertTrue(
                scheduler.cancelledNames.contains(
                    expectedWorkRequest(
                        key.serverKey,
                        key.accountId,
                        "item-1",
                        "download-1",
                        "mp4"
                    ).uniqueWorkName
                )
            )
            val cancelRequest = server.takeRequest()
            assertEquals("POST", cancelRequest.method)
            assertEquals("/api/v1/downloads/download-1/cancel", cancelRequest.target)

            val retried = gateway.retryDownload(session, "item-1", "download-1")
                as OfflineDownloadActionOutcome.Success
            assertNotNull(retried.workId)
            assertEquals(DownloadLocalState.QUEUED, retried.download.localState)
            assertEquals(DownloadServerStatus.READY, retried.download.serverStatus)
            val retryWork = scheduler.enqueued.single()
            assertEquals(ExistingWorkPolicy.REPLACE, retryWork.policy)
            assertEquals(
                expectedWorkRequest(
                    key.serverKey,
                    key.accountId,
                    "item-1",
                    "download-1",
                    "mp4"
                ).uniqueWorkName,
                retryWork.name
            )
            val retryRequest = server.takeRequest()
            assertEquals("POST", retryRequest.method)
            assertEquals("/api/v1/downloads/download-1/retry", retryRequest.target)

            val pendingRetry = gateway.retryDownload(session, "item-1", "download-1")
                as OfflineDownloadActionOutcome.Success
            assertNull(pendingRetry.workId)
            assertEquals(DownloadLocalState.QUEUED, pendingRetry.download.localState)
            assertEquals(DownloadServerStatus.QUEUED, pendingRetry.download.serverStatus)
            assertEquals(1, scheduler.enqueued.size)
            server.takeRequest()

            val conflict = gateway.cancelDownload(session, "item-1", "download-1")
                as OfflineDownloadActionOutcome.Failure
            assertEquals(
                MarinerError.Server(409, "no active preparation", "conflict"),
                (conflict.failure as OfflineDownloadFailure.Api).error
            )
            server.takeRequest()

            val missingId = gateway.retryDownload(session, "item-1", " ")
                as OfflineDownloadActionOutcome.Failure
            assertEquals(
                OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.DOWNLOAD_ID_REQUIRED),
                missingId.failure
            )
        }
    }

    @Test
    fun `delete mirrors server delete removes local files and keeps pending cleanup retriable`() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(MockResponse.Builder().code(204).build())
                server.enqueue(MockResponse.Builder().code(500).build())
                server.enqueue(MockResponse.Builder().code(204).build())
                server.start()
                val session = connectTo(server)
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
                    key.accountId,
                    "item-2",
                    "download-2",
                    byteArrayOf(3, 4)
                )

                val deleted = gateway.deleteDownload(session, "item-1")
                    as OfflineDeleteDownloadOutcome.Success
                assertEquals(OfflineDeleteOutcome(deleted = true, pending = false), deleted.outcome)
                assertNull(repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1"))
                assertNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
                assertEquals(1, scheduler.cancelledNames.size)
                val deleteRequest = server.takeRequest()
                assertEquals("DELETE", deleteRequest.method)
                assertEquals("/api/v1/downloads/download-1", deleteRequest.target)

                val pending = gateway.deleteDownload(session, "item-2")
                    as OfflineDeleteDownloadOutcome.Success
                assertFalse(pending.outcome.deleted)
                assertTrue(pending.outcome.pending)
                assertNull(repository.lookupLocalCopy(key.serverKey, key.accountId, "item-2"))
                assertEquals(
                    DownloadLocalState.DELETING,
                    repository.findItem(key.serverKey, key.accountId, "item-2")?.localState
                )
                server.takeRequest()

                val retry = gateway.retryPendingDeletions(session)
                assertEquals(0, retry.pendingItems)
                assertEquals(0, retry.pendingPurges)
                assertNull(repository.findItem(key.serverKey, key.accountId, "item-2"))
                val retryDelete = server.takeRequest()
                assertEquals("DELETE", retryDelete.method)
                assertEquals("/api/v1/downloads/download-2", retryDelete.target)
            }
        }

    @Test
    fun `sign out purge cancels account work and clears local copies and remote cleanup markers`() =
        runBlocking {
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
                val pendingBefore = repository.retryPendingDeletions(cleaner = null)
                assertEquals(1, pendingBefore.pendingItems)

                val purge = gateway.signOutPurge(session)

                assertTrue(purge.complete)
                assertFalse(purge.localCleanupPending)
                assertFalse(purge.remoteCleanupPending)
                assertTrue(
                    scheduler.cancelledTags.contains(
                        DownloadWorkIdentity.accountTag(key.serverKey, key.accountId)
                    )
                )
                assertNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
                assertNull(repository.findItem(key.serverKey, key.accountId, "item-2"))
                assertNull(repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1"))
                assertFalse(repository.isPurgePending(key.serverKey, key.accountId))
                assertFalse(gateway.pendingPurge(session))
                assertFalse(gateway.observePendingPurge(session).first())
                assertEquals(0, server.requestCount)
            }
        }

    @Test
    fun `sign out purge local failure keeps local marker and retries without network`() =
        runBlocking {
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
                val blockedFile = requireNotNull(
                    repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1")?.file
                )
                assertTrue(blockedFile.delete())
                assertTrue(blockedFile.mkdir())
                sessionGateway.sessionState.value = session.copy(userId = "user-2")

                val purge = gateway.signOutPurge(session)

                assertFalse(purge.complete)
                assertTrue(purge.localCleanupPending)
                assertFalse(purge.remoteCleanupPending)
                assertTrue(repository.isPurgePending(key.serverKey, key.accountId))
                assertNull(repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1"))
                assertEquals(0, server.requestCount)

                assertTrue(blockedFile.delete())
                sessionGateway.sessionState.value = session
                val retry = gateway.retryPendingDeletions(session)
                assertEquals(0, retry.pendingPurges)
                assertEquals(0, retry.pendingItems)
                assertNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
                assertEquals(0, server.requestCount)
            }
        }

    @Test
    fun `restore local catalogue reconciles files and exposes account scoped reads`() =
        runBlocking {
            val session = offlineTestSession()
            sessionGateway.sessionState.value = session
            val key = keyFor(session)
            repository.seedReadyCopy(
                key.serverKey,
                key.accountId,
                "item-1",
                "download-1",
                byteArrayOf(1, 2),
                expiresAt = now + 10_000L
            )
            repository.seedReadyCopy(
                key.serverKey,
                key.accountId,
                "item-2",
                "download-2",
                byteArrayOf(3, 4),
                expiresAt = now + 10_000L
            )
            val missingFile = requireNotNull(
                repository.lookupLocalCopy(key.serverKey, key.accountId, "item-2")?.file
            )
            assertTrue(missingFile.delete())
            repository.seedReadyCopy(
                key.serverKey,
                key.accountId,
                "item-3",
                "download-3",
                byteArrayOf(5),
                expiresAt = now - 1
            )

            val restored = gateway.restoreLocalCatalogue(session)

            assertEquals(listOf("item-1"), restored.ready.map { it.itemId })
            assertEquals(setOf("item-2", "item-3"), restored.removedItemIds.toSet())
            assertFalse(restored.pendingPurge)
            assertNotNull(gateway.localCopy(session, "item-1"))
            assertNull(gateway.localCopy(session, "item-2"))
            assertEquals(
                listOf("item-1"),
                gateway.observeDownloads(session).first().map { it.itemId }
            )
            val other = session.copy(userId = "user-2")
            sessionGateway.sessionState.value = other
            assertNull(gateway.localCopy(other, "item-1"))
            assertTrue(gateway.observeDownloads(other).first().isEmpty())
        }

    @Test
    fun `download options maps typed success and error`() = runBlocking {
        MockWebServer().use { server ->
            val options = DownloadOptionsResponse(
                tiers = listOf(DownloadTierResponse("720p", 1280, 720, 2800)),
                original = DownloadOriginalResponse(
                    filename = "Movie.mkv",
                    sizeBytes = 100,
                    contentType = "video/x-matroska",
                    container = "matroska",
                    videoCodec = "hevc",
                    audioCodec = "aac",
                    durationSeconds = 90.0
                ),
                codecs = listOf(DownloadCodecResponse("h264", "mp4", "H.264", true)),
                hdrAvailable = true
            )
            server.enqueue(offlineJsonResponse(200, optionsJson(options)))
            server.enqueue(
                offlineJsonResponse(404, """{"code":"not_found","message":"missing"}""")
            )
            server.start()
            val session = connectTo(server)

            val success = gateway.downloadOptions(session, "item/1")
                as OfflineDownloadOptionsOutcome.Success
            assertEquals(1, success.options.tiers.size)
            assertEquals("720p", success.options.tiers.single().name)
            assertEquals("Movie.mkv", success.options.original?.filename)
            assertEquals("h264", success.options.codecs.single().videoCodec)
            assertTrue(success.options.hdrAvailable)
            assertEquals(
                "/api/v1/items/item%2F1/download/options",
                server.takeRequest().target
            )

            val failure = gateway.downloadOptions(session, "item-2")
                as OfflineDownloadOptionsOutcome.Failure
            assertEquals(
                MarinerError.Server(404, "missing", "not_found"),
                (failure.failure as OfflineDownloadFailure.Api).error
            )
        }
    }

    @Test
    fun `stale passed session is rejected before any network or local mutation`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val active = connectTo(server)
            val stale = active.copy(userId = "user-2")

            val sync = gateway.syncServerDownloads(stale) as OfflineSyncOutcome.Failure
            assertTrue(
                (sync.failure as OfflineDownloadFailure.Api).error is MarinerError.Unauthorized
            )
            val request = gateway.requestDownload(stale, "item-1")
                as OfflineRequestDownloadOutcome.Failure
            assertTrue(
                (request.failure as OfflineDownloadFailure.Api).error is MarinerError.Unauthorized
            )
            val delete = gateway.deleteDownload(stale, "item-1")
                as OfflineDeleteDownloadOutcome.Failure
            assertTrue(
                (delete.failure as OfflineDownloadFailure.Api).error is MarinerError.Unauthorized
            )
            assertNull(gateway.localCopy(stale, "item-1"))
            assertTrue(gateway.observeDownloads(stale).first().isEmpty())
            assertEquals(0, server.requestCount)
            assertTrue(scheduler.enqueued.isEmpty())
            assertEquals(0, sessionGateway.unauthorizedCalls)
        }
    }

    private fun connectTo(server: MockWebServer, userId: String = "user-1"): Session {
        val base = server.url("/").toString().trimEnd('/')
        val session = offlineTestSession(serverUrl = base, userId = userId)
        sessionGateway.sessionState.value = session
        sessionGateway.client = MarinerApiClient(
            baseUrl = base,
            credentials = AuthCredentialsProvider {
                sessionGateway.sessionState.value?.let { active ->
                    AuthCredentials(active.sessionToken, active.deviceToken)
                }
            },
            languageProvider = { "fr-CA" }
        )
        return session
    }

    private fun keyFor(session: Session): OfflineAccountKey =
        requireNotNull(OfflineAccountIdentity.from(session))
}
