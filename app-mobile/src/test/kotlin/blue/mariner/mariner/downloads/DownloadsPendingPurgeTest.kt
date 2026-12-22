package blue.mariner.mariner.downloads

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.OfflineDatabase
import blue.mariner.mariner.core.offline.OfflineDownloadCoordinator
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.core.offline.OfflineFileStore
import blue.mariner.mariner.core.offline.WorkManagerDownloadQueue
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.offline.OfflineAccountIdentity
import blue.mariner.mariner.offline.OfflineAccountKey
import blue.mariner.mariner.offline.OfflineFakeSessionGateway
import blue.mariner.mariner.offline.RecordingScheduler
import blue.mariner.mariner.offline.SessionOfflineDownloadsGateway
import blue.mariner.mariner.offline.SessionRemoteDownloadCleaner
import blue.mariner.mariner.offline.downloadListJson
import blue.mariner.mariner.offline.downloadResponse
import blue.mariner.mariner.offline.offlineJsonResponse
import blue.mariner.mariner.offline.offlineTestSession
import blue.mariner.mariner.offline.seedReadyCopy
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadsPendingPurgeTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var context: Context
    private lateinit var database: OfflineDatabase
    private lateinit var root: File
    private lateinit var repository: OfflineDownloadRepository
    private lateinit var scheduler: RecordingScheduler
    private lateinit var sessionGateway: OfflineFakeSessionGateway
    private lateinit var gateway: SessionOfflineDownloadsGateway
    private var now = 1_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, OfflineDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        root = Files.createTempDirectory("downloads-purge").toFile()
        repository = OfflineDownloadRepository(
            database = database,
            fileStore = OfflineFileStore(root, clock = { now }),
            clock = { now }
        )
        scheduler = RecordingScheduler()
        val queue = WorkManagerDownloadQueue(scheduler)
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
    fun `pending purge blocks server sync and new download id resurrection until cleanup`() =
        runTest {
            MockWebServer().use { server ->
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

                val viewModel = DownloadsViewModel(
                    sessionGateway = sessionGateway,
                    downloadsGateway = gateway,
                    contentMapper = DownloadsContentMapper(context),
                    errorMessages = MarinerErrorMessages(context),
                    refreshTicker = DownloadsRefreshTicker { emptyFlow() },
                    invalidations = blue.mariner.mariner.realtime.ViewerInvalidationBus(),
                    context = context
                )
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

    private fun connectTo(server: MockWebServer): Session {
        val base = server.url("/").toString().trimEnd('/')
        val session = offlineTestSession(serverUrl = base)
        sessionGateway.sessionState.value = session
        sessionGateway.client = MarinerApiClient(
            baseUrl = base,
            credentials = AuthCredentialsProvider {
                sessionGateway.sessionState.value?.let { active ->
                    AuthCredentials(active.sessionToken, active.deviceToken)
                }
            }
        )
        return session
    }

    private fun keyFor(session: Session): OfflineAccountKey =
        requireNotNull(OfflineAccountIdentity.from(session))
}
