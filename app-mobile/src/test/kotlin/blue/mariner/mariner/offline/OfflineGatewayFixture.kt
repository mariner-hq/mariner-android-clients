package blue.mariner.mariner.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.AuthCredentials
import blue.mariner.mariner.core.api.AuthCredentialsProvider
import blue.mariner.mariner.core.api.MarinerApiClient
import blue.mariner.mariner.core.offline.OfflineDatabase
import blue.mariner.mariner.core.offline.OfflineDownloadCoordinator
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.core.offline.OfflineFileStore
import blue.mariner.mariner.core.offline.WorkManagerDownloadQueue
import blue.mariner.mariner.core.session.Session
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer

/** Each case owns a fresh database and file store until all its child operations finish. */
internal fun gatewayTest(block: suspend OfflineGatewayFixture.() -> Unit) {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val root = Files.createTempDirectory("offline-gateway").toFile()
    try {
        val database = Room.inMemoryDatabaseBuilder(context, OfflineDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking { OfflineGatewayFixture(this, database, root).block() }
        } finally {
            database.close()
        }
    } finally {
        check(root.deleteRecursively())
    }
}

internal class OfflineGatewayFixture(scope: CoroutineScope, database: OfflineDatabase, root: File) :
    CoroutineScope by scope {
    var now = 1_000_000L
    val repository = OfflineDownloadRepository(
        database = database,
        fileStore = OfflineFileStore(root, clock = { now }),
        clock = { now }
    )
    val scheduler = RecordingScheduler()
    val queue = WorkManagerDownloadQueue(scheduler)
    val sessionGateway = OfflineFakeSessionGateway(null)
    private val coordinator = OfflineDownloadCoordinator(
        repository,
        queue,
        SessionRemoteDownloadCleaner(sessionGateway)
    )
    val gateway = SessionOfflineDownloadsGateway(
        sessionGateway = sessionGateway,
        repository = repository,
        coordinator = coordinator,
        queue = queue,
        clock = { now }
    )
    val lifecycle = OfflineSessionLifecycle(sessionGateway, gateway, coordinator, queue, repository)

    fun connectTo(server: MockWebServer, userId: String = "user-1"): Session {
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

    fun keyFor(session: Session): OfflineAccountKey =
        requireNotNull(OfflineAccountIdentity.from(session))
}
