package blue.mariner.mariner.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.DownloadRequest
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.DownloadWorkIdentity
import blue.mariner.mariner.core.offline.OfflineDatabase
import blue.mariner.mariner.core.offline.OfflineDownloadCoordinator
import blue.mariner.mariner.core.offline.OfflineDownloadMetadata
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.core.offline.OfflineFileStore
import blue.mariner.mariner.core.offline.WorkManagerDownloadQueue
import blue.mariner.mariner.core.session.Session
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineDownloadsGatewayHardeningTest {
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
        root = Files.createTempDirectory("offline-hardening").toFile()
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
    fun `sync prefers ready rendition over preparing and maps hdr delivery fields`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                offlineJsonResponse(
                    200,
                    downloadListJson(
                        listOf(
                            downloadResponse(
                                id = "download-preparing",
                                mediaItemId = "item-1",
                                status = "preparing",
                                createdAt = 300
                            ),
                            downloadResponse(
                                id = "download-ready",
                                mediaItemId = "item-1",
                                status = "ready",
                                fileSize = 4,
                                hdr = true,
                                deliveredMode = "hdr10",
                                subtitleTrackId = "subtitle-1",
                                createdAt = 200
                            )
                        )
                    )
                )
            )
            server.start()
            val session = connectTo(server)
            val key = keyFor(session)

            val outcome = gateway.syncServerDownloads(session)

            val result = (outcome as OfflineSyncOutcome.Success).result
            assertEquals(1, result.upserted)
            assertEquals(1, result.enqueued)
            val row =
                requireNotNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
            assertEquals("download-ready", row.downloadId)
            assertEquals(DownloadServerStatus.READY, row.serverStatus)
            assertEquals(DownloadLocalState.QUEUED, row.localState)
            assertTrue(row.hdr)
            assertEquals("hdr10", row.deliveredMode)
            assertEquals("subtitle-1", row.subtitleTrackId)
            val enqueued = scheduler.enqueued.single()
            assertEquals(
                expectedWorkRequest(
                    key.serverKey,
                    key.accountId,
                    "item-1",
                    "download-ready",
                    "mp4"
                ).uniqueWorkName,
                enqueued.name
            )
            assertTrue(
                scheduler.cancelledNames.contains(
                    expectedWorkRequest(
                        key.serverKey,
                        key.accountId,
                        "item-1",
                        "download-preparing",
                        "mp4"
                    ).uniqueWorkName
                )
            )
        }
    }

    @Test
    fun `sync failed plus ready renditions prefers ready and replaces local failed row`() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(
                    offlineJsonResponse(
                        200,
                        downloadListJson(
                            listOf(
                                downloadResponse(
                                    id = "download-old",
                                    mediaItemId = "item-1",
                                    status = "failed",
                                    error = "prepare_failed"
                                ),
                                downloadResponse(
                                    id = "download-new",
                                    mediaItemId = "item-1",
                                    status = "ready",
                                    fileSize = 4
                                ),
                                downloadResponse(
                                    id = "download-failed-fresh",
                                    mediaItemId = "item-2",
                                    status = "failed",
                                    error = "prepare_failed"
                                ),
                                downloadResponse(
                                    id = "download-ready-fresh",
                                    mediaItemId = "item-2",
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
                        downloadId = "download-old",
                        title = "Title item-1",
                        container = "mp4",
                        videoCodec = "h264",
                        audioCodec = "aac",
                        serverStatus = DownloadServerStatus.FAILED
                    )
                )

                val outcome = gateway.syncServerDownloads(session)

                val result = (outcome as OfflineSyncOutcome.Success).result
                assertEquals(2, result.upserted)
                assertEquals(2, result.enqueued)
                val first =
                    requireNotNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
                assertEquals("download-new", first.downloadId)
                assertEquals(DownloadServerStatus.READY, first.serverStatus)
                assertEquals(DownloadLocalState.QUEUED, first.localState)
                val second =
                    requireNotNull(repository.findItem(key.serverKey, key.accountId, "item-2"))
                assertEquals("download-ready-fresh", second.downloadId)
                assertEquals(DownloadServerStatus.READY, second.serverStatus)
                assertEquals(DownloadLocalState.QUEUED, second.localState)
                assertEquals(
                    setOf(
                        "download-new",
                        "download-ready-fresh"
                    ),
                    scheduler.enqueued.mapNotNull {
                        it.request.workSpec.input.getString("download_id")
                    }
                        .toSet()
                )
            }
        }

    @Test
    fun `sync existing local ready tile plus new server renditions keeps committed file`() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(
                    offlineJsonResponse(
                        200,
                        downloadListJson(
                            listOf(
                                downloadResponse(
                                    id = "download-new-preparing",
                                    mediaItemId = "item-1",
                                    status = "preparing"
                                ),
                                downloadResponse(
                                    id = "download-new-ready",
                                    mediaItemId = "item-1",
                                    status = "ready",
                                    fileSize = 3
                                )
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
                    "download-local",
                    byteArrayOf(7, 8, 9)
                )

                val outcome = gateway.syncServerDownloads(session)

                val result = (outcome as OfflineSyncOutcome.Success).result
                assertEquals(1, result.upserted)
                assertEquals(0, result.enqueued)
                assertTrue(scheduler.enqueued.isEmpty())
                val row =
                    requireNotNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
                assertEquals("download-local", row.downloadId)
                assertEquals(DownloadLocalState.READY, row.localState)
                val copy = requireNotNull(
                    repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1")
                )
                assertEquals("download-local", copy.downloadId)
                assertArrayEquals(byteArrayOf(7, 8, 9), copy.file.readBytes())
                assertTrue(
                    scheduler.cancelledNames.contains(
                        DownloadWorkIdentity.uniqueWorkName(
                            key.serverKey,
                            key.accountId,
                            "item-1",
                            "download-new-ready"
                        )
                    )
                )
                assertTrue(
                    scheduler.cancelledNames.contains(
                        DownloadWorkIdentity.uniqueWorkName(
                            key.serverKey,
                            key.accountId,
                            "item-1",
                            "download-new-preparing"
                        )
                    )
                )
            }
        }

    @Test
    fun `pending purge blocks sync request and local actions without network or resurrection`() =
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
                assertTrue(gateway.pendingPurge(session))
                assertTrue(gateway.observePendingPurge(session).first())

                val sync = gateway.syncServerDownloads(session) as OfflineSyncOutcome.Success
                assertEquals(OfflineSyncResult(0, 0, 0, 0), sync.result)
                val request = gateway.requestDownload(
                    session,
                    "item-1",
                    DownloadRequest()
                ) as OfflineRequestDownloadOutcome.Failure
                assertEquals(
                    OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.PURGE_PENDING),
                    request.failure
                )
                val target = "item-1"
                val localRetry = gateway.retryLocalDownload(session, target, "download-1")
                    as OfflineDownloadActionOutcome.Failure
                assertEquals(
                    OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.PURGE_PENDING),
                    localRetry.failure
                )
                val localCancel = gateway.cancelLocalDownload(session, target, "download-1")
                    as OfflineDownloadActionOutcome.Failure
                assertEquals(
                    OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.PURGE_PENDING),
                    localCancel.failure
                )
                assertEquals(0, server.requestCount)
                assertTrue(scheduler.enqueued.isEmpty())
                val row =
                    requireNotNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
                assertEquals("download-1", row.downloadId)
                assertEquals(DownloadLocalState.DELETING, row.localState)
                assertNull(repository.findItem(key.serverKey, key.accountId, "item-2"))

                assertTrue(blockedFile.delete())
                assertEquals(
                    0,
                    gateway.retryPendingDeletions(session).pendingPurges
                )
                assertFalse(gateway.pendingPurge(session))
                assertFalse(gateway.observePendingPurge(session).first())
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
                val after = gateway.syncServerDownloads(session) as OfflineSyncOutcome.Success
                assertEquals(1, after.result.upserted)
                assertEquals(1, after.result.enqueued)
                val recreated = requireNotNull(
                    repository.findItem(key.serverKey, key.accountId, "item-1")
                )
                assertEquals("download-new", recreated.downloadId)
                assertEquals(DownloadLocalState.QUEUED, recreated.localState)
            }
        }

    @Test
    fun `request download rejects mismatched response account before upsert or enqueue`() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(
                    offlineJsonResponse(
                        202,
                        downloadJson(
                            downloadResponse(
                                id = "download-other",
                                mediaItemId = "item-1",
                                status = "ready",
                                fileSize = 4,
                                userId = "user-2"
                            )
                        )
                    )
                )
                server.start()
                val session = connectTo(server)
                val key = keyFor(session)

                val outcome = gateway.requestDownload(session, "item-1")
                    as OfflineRequestDownloadOutcome.Failure

                assertEquals(
                    OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.ACCOUNT_MISMATCH),
                    outcome.failure
                )
                assertNull(repository.findItem(key.serverKey, key.accountId, "item-1"))
                assertTrue(scheduler.enqueued.isEmpty())
                assertEquals(1, server.requestCount)
            }
        }

    @Test
    fun `sync cancel and retry reject mismatched response account without local mutation`() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(
                    offlineJsonResponse(
                        200,
                        downloadListJson(
                            listOf(
                                downloadResponse(
                                    id = "download-other",
                                    mediaItemId = "item-1",
                                    status = "ready",
                                    fileSize = 4,
                                    userId = "user-2"
                                )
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
                                status = "cancelled",
                                userId = "user-2"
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
                                fileSize = 4,
                                userId = "user-2"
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
                    byteArrayOf(1, 2)
                )
                val copy = requireNotNull(
                    repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1")
                )
                val originalBytes = copy.file.readBytes()

                val sync = gateway.syncServerDownloads(session) as OfflineSyncOutcome.Failure
                assertEquals(
                    OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.ACCOUNT_MISMATCH),
                    sync.failure
                )
                val cancel = gateway.cancelDownload(session, "item-1", "download-1")
                    as OfflineDownloadActionOutcome.Failure
                assertEquals(
                    OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.ACCOUNT_MISMATCH),
                    cancel.failure
                )
                val retry = gateway.retryDownload(session, "item-1", "download-1")
                    as OfflineDownloadActionOutcome.Failure
                assertEquals(
                    OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.ACCOUNT_MISMATCH),
                    retry.failure
                )
                val preserved = requireNotNull(
                    repository.lookupLocalCopy(key.serverKey, key.accountId, "item-1")
                )
                assertArrayEquals(originalBytes, preserved.file.readBytes())
                assertEquals(3, server.requestCount)
                assertTrue(scheduler.cancelledNames.isEmpty())
                assertTrue(scheduler.enqueued.isEmpty())
            }
        }

    @Test
    fun `pending purge account local failure marker blocks explicit delete mutation`() =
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
                assertFalse(repository.purgeAccount(key.serverKey, key.accountId).complete)

                val deleted = gateway.deleteDownload(session, "item-1")
                    as OfflineDeleteDownloadOutcome.Failure

                assertEquals(
                    OfflineDownloadFailure.Local(OfflineDownloadLocalErrorCodes.PURGE_PENDING),
                    deleted.failure
                )
                assertEquals(0, server.requestCount)
                assertTrue(scheduler.cancelledNames.isEmpty())
                assertTrue(blockedFile.delete())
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
