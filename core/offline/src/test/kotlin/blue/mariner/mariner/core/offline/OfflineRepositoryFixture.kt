package blue.mariner.mariner.core.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Before

internal fun offlineDatabase(): OfflineDatabase = Room.inMemoryDatabaseBuilder(
    ApplicationProvider.getApplicationContext<Context>(),
    OfflineDatabase::class.java
).allowMainThreadQueries().build()

internal abstract class OfflineFilesFixture(protected var now: Long) {
    protected lateinit var root: File
    protected lateinit var fileStore: OfflineFileStore

    @Before
    fun openFiles() {
        root = Files.createTempDirectory("offline-files").toFile()
        fileStore = OfflineFileStore(root, clock = { now })
    }

    @After
    fun closeFiles() {
        root.deleteRecursively()
    }
}

internal abstract class OfflineRepositoryFixture(
    now: Long = 1_000L,
    private val stagingMaxAgeMillis: Long = OfflineDownloadRepository.DEFAULT_STAGING_MAX_AGE_MILLIS
) : OfflineFilesFixture(now) {
    protected lateinit var database: OfflineDatabase
    protected lateinit var repository: OfflineDownloadRepository

    @Before
    fun openRepository() {
        database = offlineDatabase()
        repository = OfflineDownloadRepository(
            database,
            fileStore,
            clock = { now },
            stagingMaxAgeMillis = stagingMaxAgeMillis
        )
    }

    @After
    fun closeRepository() {
        database.close()
    }

    protected suspend fun publishReady(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String,
        bytes: ByteArray,
        expiresAt: Long? = null
    ): OfflineDownloadEntity {
        repository.upsertServerDownload(
            metadata(
                serverKey = serverKey,
                accountId = accountId,
                itemId = itemId,
                downloadId = downloadId,
                serverStatus = DownloadServerStatus.READY,
                expectedSizeBytes = bytes.size.toLong(),
                finalSizeBytes = bytes.size.toLong(),
                expiresAt = expiresAt
            )
        )
        val active = requireNotNull(
            repository.beginDownload(
                serverKey,
                accountId,
                itemId,
                downloadId,
                "mp4"
            )
        )
        active.stagedFile.stagingFile.writeBytes(bytes)
        val committed = requireNotNull(repository.commitStagedDownload(active))
        return requireNotNull(
            repository.publishCommittedDownload(
                serverKey = serverKey,
                accountId = accountId,
                itemId = itemId,
                downloadId = downloadId,
                relativePath = committed.relativePath,
                finalSizeBytes = committed.sizeBytes
            )
        )
    }

    protected fun metadata(
        serverKey: String = "server-a",
        accountId: String = "account-1",
        itemId: String,
        downloadId: String,
        serverStatus: DownloadServerStatus,
        expectedSizeBytes: Long = 0,
        finalSizeBytes: Long = 0,
        progress: DownloadProgress = DownloadProgress(),
        waitingReason: String? = null,
        error: String? = null,
        expiresAt: Long? = null,
        readyAt: Long? = null,
        hdr: Boolean = false,
        deliveredMode: String? = null,
        subtitleTrackId: String? = null
    ) = OfflineDownloadMetadata(
        serverKey = serverKey,
        accountId = accountId,
        itemId = itemId,
        downloadId = downloadId,
        title = "Title $itemId",
        container = "mp4",
        videoCodec = "h264",
        audioCodec = "aac",
        serverStatus = serverStatus,
        tierName = "720p",
        expectedSizeBytes = expectedSizeBytes,
        finalSizeBytes = finalSizeBytes,
        progress = progress,
        waitingReason = waitingReason,
        error = error,
        readyAt = readyAt,
        expiresAt = expiresAt,
        hdr = hdr,
        deliveredMode = deliveredMode,
        subtitleTrackId = subtitleTrackId
    )
}
