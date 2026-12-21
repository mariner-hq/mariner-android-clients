package blue.mariner.mariner.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ExistingWorkPolicy
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.OfflineDatabase
import blue.mariner.mariner.core.offline.OfflineDownloadCoordinator
import blue.mariner.mariner.core.offline.OfflineDownloadErrorCodes
import blue.mariner.mariner.core.offline.OfflineDownloadMetadata
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.core.offline.OfflineFileStore
import blue.mariner.mariner.core.offline.WorkManagerDownloadQueue
import blue.mariner.mariner.core.session.Session
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineLocalDownloadActionsGatewayTest {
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
        root = Files.createTempDirectory("offline-local-actions").toFile()
        repository = OfflineDownloadRepository(
            database = database,
            fileStore = OfflineFileStore(root, clock = { now }),
            clock = { now }
        )
        scheduler = RecordingScheduler()
        queue = WorkManagerDownloadQueue(scheduler)
        sessionGateway = OfflineFakeSessionGateway(null)
        val coordinator = OfflineDownloadCoordinator(
            repository,
            queue,
            SessionRemoteDownloadCleaner(sessionGateway)
        )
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
    fun `retry local download re-enqueues failed ready row without server call`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val session = connectTo(server)
            val key = keyFor(session)
            repository.upsertServerDownload(
                OfflineDownloadMetadata(
                    serverKey = key.serverKey,
                    accountId = key.accountId,
                    itemId = "item-1",
                    downloadId = "download-1",
                    title = "Title item-1",
                    container = "mp4",
                    videoCodec = "h264",
                    audioCodec = "aac",
                    serverStatus = DownloadServerStatus.READY,
                    expectedSizeBytes = 4,
                    finalSizeBytes = 4
                )
            )
            repository.markDownloadFailed(
                key.serverKey,
                key.accountId,
                "item-1",
                "download-1",
                "network"
            )
            repository.upsertServerDownload(
                OfflineDownloadMetadata(
                    serverKey = key.serverKey,
                    accountId = key.accountId,
                    itemId = "item-2",
                    downloadId = "download-2",
                    title = "Title item-2",
                    container = "mp4",
                    videoCodec = "h264",
                    audioCodec = "aac",
                    serverStatus = DownloadServerStatus.PREPARING
                )
            )

            val outcome = gateway.retryLocalDownload(session, "item-1", "download-1")
                as OfflineDownloadActionOutcome.Success

            assertEquals(DownloadLocalState.QUEUED, outcome.download.localState)
            assertEquals(DownloadServerStatus.READY, outcome.download.serverStatus)
            assertEquals("", outcome.download.error)
            assertNotNull(outcome.workId)
            val queued = scheduler.enqueued.single()
            assertEquals(ExistingWorkPolicy.REPLACE, queued.policy)
            assertEquals(
                expectedWorkRequest(
                    key.serverKey,
                    key.accountId,
                    "item-1",
                    "download-1",
                    "mp4"
                ).uniqueWorkName,
                queued.name
            )
            val row = requireNotNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
            assertEquals(DownloadLocalState.QUEUED, row.localState)
            assertEquals("", row.error)

            val notReady = gateway.retryLocalDownload(session, "item-2", "download-2")
                as OfflineDownloadActionOutcome.Failure
            assertEquals(
                OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.SERVER_NOT_READY),
                notReady.failure
            )
            val stale = gateway.retryLocalDownload(session, "item-1", "download-other")
                as OfflineDownloadActionOutcome.Failure
            assertEquals(
                OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.DOWNLOAD_NOT_FOUND),
                stale.failure
            )
            val staleSession = gateway.retryLocalDownload(
                session.copy(userId = "user-2"),
                "item-1",
                "download-1"
            ) as OfflineDownloadActionOutcome.Failure
            val staleError = (staleSession.failure as OfflineDownloadFailure.Api).error
            assertTrue(staleError is MarinerError.Unauthorized)
            assertEquals(0, server.requestCount)
            assertEquals(1, scheduler.enqueued.size)
        }
    }

    @Test
    fun `cancel local downloading suppresses sync re-enqueue until explicit retry`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                offlineJsonResponse(
                    200,
                    downloadListJson(
                        listOf(
                            downloadResponse(
                                id = "download-1",
                                mediaItemId = "item-1",
                                status = "ready",
                                fileSize = 4
                            )
                        )
                    )
                )
            )
            server.enqueue(
                offlineJsonResponse(
                    200,
                    downloadListJson(
                        listOf(
                            downloadResponse(
                                id = "download-1",
                                mediaItemId = "item-1",
                                status = "ready",
                                fileSize = 4
                            )
                        )
                    )
                )
            )
            server.start()
            val session = connectTo(server)
            val key = keyFor(session)
            repository.upsertServerDownload(
                OfflineDownloadMetadata(
                    serverKey = key.serverKey,
                    accountId = key.accountId,
                    itemId = "item-1",
                    downloadId = "download-1",
                    title = "Title item-1",
                    container = "mp4",
                    videoCodec = "h264",
                    audioCodec = "aac",
                    serverStatus = DownloadServerStatus.READY,
                    expectedSizeBytes = 4,
                    finalSizeBytes = 4
                )
            )
            requireNotNull(
                repository.beginDownload(
                    key.serverKey,
                    key.accountId,
                    "item-1",
                    "download-1",
                    "mp4"
                )
            )

            val cancelled = gateway.cancelLocalDownload(session, "item-1", "download-1")
                as OfflineDownloadActionOutcome.Success

            assertEquals(DownloadLocalState.FAILED, cancelled.download.localState)
            assertEquals(OfflineDownloadErrorCodes.CANCELLED, cancelled.download.error)
            assertEquals(0, server.requestCount)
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

            val firstSync = gateway.syncServerDownloads(session)
            assertTrue(firstSync is OfflineSyncOutcome.Success)
            assertTrue(scheduler.enqueued.isEmpty())
            val suppressed = requireNotNull(
                repository.findItem(key.serverKey, key.accountId, "item-1")
            )
            assertEquals(DownloadLocalState.FAILED, suppressed.localState)
            assertEquals(OfflineDownloadErrorCodes.CANCELLED, suppressed.error)
            assertEquals(DownloadServerStatus.READY, suppressed.serverStatus)

            val secondSync = gateway.syncServerDownloads(session)
            assertTrue(secondSync is OfflineSyncOutcome.Success)
            assertTrue(scheduler.enqueued.isEmpty())
            assertEquals(2, server.requestCount)

            val retried = gateway.retryLocalDownload(session, "item-1", "download-1")
                as OfflineDownloadActionOutcome.Success
            assertEquals(DownloadLocalState.QUEUED, retried.download.localState)
            assertEquals("", retried.download.error)
            assertNotNull(retried.workId)
            assertEquals(ExistingWorkPolicy.REPLACE, scheduler.enqueued.single().policy)
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `cancel local download preserves committed ready copy`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val session = connectTo(server)
            val key = keyFor(session)
            repository.seedReadyCopy(
                key.serverKey,
                key.accountId,
                "item-1",
                "download-1",
                byteArrayOf(1, 2, 3)
            )

            val cancelled = gateway.cancelLocalDownload(session, "item-1", "download-1")
                as OfflineDownloadActionOutcome.Success

            assertEquals(DownloadLocalState.READY, cancelled.download.localState)
            val copy = requireNotNull(
                repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1")
            )
            assertArrayEquals(byteArrayOf(1, 2, 3), copy.file.readBytes())
            val retried = gateway.retryLocalDownload(session, "item-1", "download-1")
                as OfflineDownloadActionOutcome.Success
            assertNull(retried.workId)
            assertTrue(scheduler.enqueued.isEmpty())
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun `server retry and cancel target preparation states without local work`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                offlineJsonResponse(
                    200,
                    downloadJson(
                        downloadResponse(
                            id = "download-1",
                            mediaItemId = "item-1",
                            status = "queued"
                        )
                    )
                )
            )
            server.enqueue(
                offlineJsonResponse(
                    200,
                    downloadJson(
                        downloadResponse(
                            id = "download-2",
                            mediaItemId = "item-2",
                            status = "failed",
                            error = "prepare_failed"
                        )
                    )
                )
            )
            server.enqueue(
                offlineJsonResponse(
                    200,
                    downloadJson(
                        downloadResponse(
                            id = "download-3",
                            mediaItemId = "item-3",
                            status = "cancelled",
                            error = "cancelled"
                        )
                    )
                )
            )
            server.start()
            val session = connectTo(server)
            val key = keyFor(session)
            repository.upsertServerDownload(
                OfflineDownloadMetadata(
                    serverKey = key.serverKey,
                    accountId = key.accountId,
                    itemId = "item-1",
                    downloadId = "download-1",
                    title = "Title item-1",
                    container = "mp4",
                    videoCodec = "h264",
                    audioCodec = "aac",
                    serverStatus = DownloadServerStatus.FAILED
                )
            )
            repository.upsertServerDownload(
                OfflineDownloadMetadata(
                    serverKey = key.serverKey,
                    accountId = key.accountId,
                    itemId = "item-2",
                    downloadId = "download-2",
                    title = "Title item-2",
                    container = "mp4",
                    videoCodec = "h264",
                    audioCodec = "aac",
                    serverStatus = DownloadServerStatus.FAILED
                )
            )
            repository.upsertServerDownload(
                OfflineDownloadMetadata(
                    serverKey = key.serverKey,
                    accountId = key.accountId,
                    itemId = "item-3",
                    downloadId = "download-3",
                    title = "Title item-3",
                    container = "mp4",
                    videoCodec = "h264",
                    audioCodec = "aac",
                    serverStatus = DownloadServerStatus.PREPARING
                )
            )

            val queued = gateway.retryDownload(session, "item-1", "download-1")
                as OfflineDownloadActionOutcome.Success
            assertNull(queued.workId)
            assertEquals(DownloadLocalState.QUEUED, queued.download.localState)
            assertEquals(DownloadServerStatus.QUEUED, queued.download.serverStatus)
            val retryQueuedRequest = server.takeRequest()
            assertEquals("POST", retryQueuedRequest.method)
            assertEquals("/api/v1/downloads/download-1/retry", retryQueuedRequest.target)

            val failed = gateway.retryDownload(session, "item-2", "download-2")
                as OfflineDownloadActionOutcome.Success
            assertNull(failed.workId)
            assertEquals(DownloadLocalState.FAILED, failed.download.localState)
            assertEquals(DownloadServerStatus.FAILED, failed.download.serverStatus)
            assertEquals("prepare_failed", failed.download.error)
            val retryFailedRequest = server.takeRequest()
            assertEquals("POST", retryFailedRequest.method)
            assertEquals("/api/v1/downloads/download-2/retry", retryFailedRequest.target)

            val cancelled = gateway.cancelDownload(session, "item-3", "download-3")
                as OfflineDownloadActionOutcome.Success
            assertEquals(DownloadLocalState.FAILED, cancelled.download.localState)
            assertEquals(DownloadServerStatus.CANCELLED, cancelled.download.serverStatus)
            assertNull(repository.lookupLocalCopy(key.serverKey, key.accountId, "item-3"))
            val cancelRequest = server.takeRequest()
            assertEquals("POST", cancelRequest.method)
            assertEquals("/api/v1/downloads/download-3/cancel", cancelRequest.target)
            assertTrue(scheduler.enqueued.isEmpty())
            assertTrue(
                scheduler.cancelledNames.contains(
                    expectedWorkRequest(
                        key.serverKey,
                        key.accountId,
                        "item-3",
                        "download-3",
                        "mp4"
                    ).uniqueWorkName
                )
            )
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
