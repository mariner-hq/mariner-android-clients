package blue.mariner.mariner.core.offline

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineMigrationTest {
    private val databaseName = "offline-migration-test.db"
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(databaseName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun `version 1 rows survive migrations to version 5 with additive defaults`() = runTest {
        createVersionOneDatabase()

        val database = openMigratedDatabase()
        try {
            val dao = database.downloads()
            val ready = requireNotNull(dao.find("server-a", "account-1", "item-1"))
            assertEquals("server-a", ready.serverKey)
            assertEquals("account-1", ready.accountId)
            assertEquals("item-1", ready.itemId)
            assertEquals("Legacy Movie", ready.title)
            assertEquals("/legacy/path/movie.mp4", ready.filePath)
            assertEquals(1024L, ready.sizeBytes)
            assertEquals("ready", ready.state)
            assertEquals(10L, ready.createdAt)
            assertEquals(20L, ready.updatedAt)
            assertEquals("", ready.downloadId)
            assertEquals("", ready.container)
            assertEquals("", ready.videoCodec)
            assertEquals("", ready.audioCodec)
            assertEquals("", ready.tierName)
            assertEquals(1024L, ready.expectedSizeBytes)
            assertEquals(1024L, ready.finalSizeBytes)
            assertEquals(DownloadServerStatus.READY, ready.serverStatus)
            assertEquals(DownloadLocalState.READY, ready.localState)
            assertEquals("", ready.relativePath)
            assertEquals("", ready.error)
            assertFalse(ready.hdr)
            assertEquals("", ready.deliveredMode)
            assertEquals("", ready.subtitleTrackId)
            assertFalse(ready.remoteCleanupPending)
            assertFalse(ready.isOriginal)
            assertNull(ready.expiresAt)
            assertNull(ready.readyAt)
            assertNull(ready.deletionRequestedAt)

            val failed = requireNotNull(dao.find("server-a", "account-1", "item-2"))
            assertEquals("failed", failed.state)
            assertEquals(DownloadLocalState.FAILED, failed.localState)
            assertEquals(DownloadServerStatus.FAILED, failed.serverStatus)
            assertEquals(2048L, failed.expectedSizeBytes)
            assertEquals(0L, failed.finalSizeBytes)
            assertNull(database.purgeRequests().find("server-a", "account-1"))
            assertNull(
                database.playbackState().find("server-a", "account-1", "item-1")
            )
            assertEquals(5, database.openHelper.readableDatabase.version)
            assertTrue(database.playbackHistory().pending("server-a", "account-1").isEmpty())

            val root = Files.createTempDirectory("offline-migration").toFile()
            try {
                val repository = OfflineDownloadRepository(
                    database = database,
                    fileStore = OfflineFileStore(root)
                )
                val restored = repository.restoreLocalCatalogue("server-a", "account-1")
                assertTrue(restored.ready.isEmpty())
                assertTrue(restored.removedItemIds.contains("item-1"))
                assertNull(dao.find("server-a", "account-1", "item-1"))
                assertEquals(
                    DownloadLocalState.FAILED,
                    dao.find("server-a", "account-1", "item-2")?.localState
                )
            } finally {
                root.deleteRecursively()
            }

            database.downloads().upsert(
                OfflineDownloadEntity(
                    serverKey = "server-a",
                    accountId = "account-1",
                    itemId = "item-3",
                    title = "New",
                    filePath = "",
                    sizeBytes = 3,
                    state = "ready",
                    createdAt = 30,
                    updatedAt = 30,
                    downloadId = "download-3",
                    localState = DownloadLocalState.READY,
                    relativePath = "item-3/media-download-3.mp4"
                )
            )
            assertEquals(
                "download-3",
                dao.find("server-a", "account-1", "item-3")?.downloadId
            )
            database.playbackState().upsert(
                OfflinePlaybackStateEntity(
                    serverKey = "server-a",
                    accountId = "account-1",
                    itemId = "item-3",
                    positionSeconds = 12.0,
                    durationSeconds = 100.0,
                    completed = false,
                    updatedAt = 40
                )
            )
            assertEquals(
                12.0,
                database.playbackState()
                    .find("server-a", "account-1", "item-3")?.positionSeconds
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun `version 2 rows and purge markers survive migration to version 5`() = runTest {
        createVersionTwoDatabase()

        val database = openMigratedDatabase()
        try {
            val row = requireNotNull(
                database.downloads().find("server-a", "account-1", "item-1")
            )
            assertEquals("download-legacy", row.downloadId)
            assertEquals("Title", row.title)
            assertEquals("ready", row.state)
            assertEquals(4L, row.sizeBytes)
            assertEquals(DownloadLocalState.READY, row.localState)
            assertFalse(row.hdr)
            assertEquals("", row.deliveredMode)
            assertEquals("", row.subtitleTrackId)
            assertFalse(row.remoteCleanupPending)
            assertFalse(row.isOriginal)
            assertEquals("item-1/media-download-legacy.mp4", row.relativePath)
            val marker = requireNotNull(
                database.purgeRequests().find("server-a", "account-1")
            )
            assertFalse(marker.remoteCleanupPending)
            assertTrue(marker.localCleanupPending)
            assertEquals(5, database.openHelper.readableDatabase.version)
            assertTrue(database.playbackHistory().pending("server-a", "account-1").isEmpty())
            assertNull(database.playbackState().find("server-a", "account-1", "item-1"))
        } finally {
            database.close()
        }
    }

    private fun createVersionThreeDatabase() {
        createVersionTwoDatabase()
        openLegacyDatabase(3) { sqlite ->
            sqlite.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN hdr INTEGER NOT NULL DEFAULT 0"
            )
            sqlite.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN deliveredMode TEXT NOT NULL DEFAULT ''"
            )
            sqlite.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN subtitleTrackId TEXT NOT NULL DEFAULT ''"
            )
            sqlite.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN remoteCleanupPending INTEGER NOT NULL DEFAULT 0"
            )
            sqlite.execSQL(
                """
                CREATE TABLE offline_playback_state (
                    serverKey TEXT NOT NULL, accountId TEXT NOT NULL, itemId TEXT NOT NULL,
                    positionSeconds REAL NOT NULL DEFAULT 0, durationSeconds REAL,
                    completed INTEGER NOT NULL DEFAULT 0, updatedAt INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY(serverKey, accountId, itemId))
                """.trimIndent()
            )
            sqlite.execSQL(
                "INSERT INTO offline_playback_state VALUES ('server-a','account-1','item-1',99,100,1,25)"
            )
        }
    }

    @Test
    fun `version 4 pending prepared deletion retains its job and cleanup intent`() = runTest {
        createVersionThreeDatabase()
        openLegacyDatabase(4) { sqlite ->
            sqlite.execSQL(
                """
                CREATE TABLE offline_playback_history (
                    serverKey TEXT NOT NULL, accountId TEXT NOT NULL, itemId TEXT NOT NULL,
                    lineage TEXT NOT NULL, revision INTEGER, remoteCompleted INTEGER NOT NULL,
                    sending_id TEXT, sending_position REAL, sending_duration REAL, sending_completed INTEGER,
                    queued_id TEXT, queued_position REAL, queued_duration REAL, queued_completed INTEGER,
                    PRIMARY KEY(serverKey, accountId, itemId))
                """.trimIndent()
            )
            sqlite.execSQL(
                "UPDATE offline_downloads SET remoteCleanupPending = 1, " +
                    "deletionRequestedAt = 50, localState = 'deleting', expiresAt = 100"
            )
        }
        val database = openMigratedDatabase()
        try {
            val row = requireNotNull(database.downloads().find("server-a", "account-1", "item-1"))
            assertFalse(row.isOriginal)
            assertEquals("download-legacy", row.downloadId)
            assertEquals(DownloadLocalState.DELETING, row.localState)
            assertEquals(50L, row.deletionRequestedAt)
            assertEquals(100L, row.expiresAt)
            assertTrue(row.remoteCleanupPending)
        } finally {
            database.close()
        }
    }

    @Test
    fun `version 3 completed resume survives without scheduling a write`() = runTest {
        createVersionThreeDatabase()
        val database = openMigratedDatabase()
        try {
            assertEquals(
                OfflinePlaybackStateEntity(
                    "server-a",
                    "account-1",
                    "item-1",
                    99.0,
                    100.0,
                    true,
                    25
                ),
                database.playbackState().find("server-a", "account-1", "item-1")
            )
            assertNull(database.playbackHistory().find("server-a", "account-1", "item-1"))
        } finally {
            database.close()
        }
    }

    private fun openMigratedDatabase(): OfflineDatabase =
        OfflineDatabase.open(context, databaseName)

    private fun openLegacyDatabase(version: Int, block: (SQLiteDatabase) -> Unit) {
        val file = context.getDatabasePath(databaseName)
        file.parentFile?.mkdirs()
        val sqlite = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS room_master_table " +
                    "(id INTEGER PRIMARY KEY,identity_hash TEXT)"
            )
            block(sqlite)
            sqlite.version = version
        } finally {
            sqlite.close()
        }
    }

    private fun insertMasterHash(sqlite: SQLiteDatabase, hash: String) {
        sqlite.execSQL(
            "INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES(42, '$hash')"
        )
    }

    private fun createVersionOneDatabase() {
        openLegacyDatabase(1) { sqlite ->
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS `offline_downloads` (" +
                    "`serverKey` TEXT NOT NULL, " +
                    "`accountId` TEXT NOT NULL, " +
                    "`itemId` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`filePath` TEXT NOT NULL, " +
                    "`sizeBytes` INTEGER NOT NULL, " +
                    "`state` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`serverKey`, `accountId`, `itemId`))"
            )
            insertMasterHash(sqlite, "fa7b4c99da6834604213c51788d0d91d")
            sqlite.execSQL(
                "INSERT INTO offline_downloads " +
                    "(serverKey, accountId, itemId, title, filePath, sizeBytes, state, " +
                    "createdAt, updatedAt) VALUES " +
                    "('server-a', 'account-1', 'item-1', 'Legacy Movie', " +
                    "'/legacy/path/movie.mp4', 1024, 'ready', 10, 20)"
            )
            sqlite.execSQL(
                "INSERT INTO offline_downloads " +
                    "(serverKey, accountId, itemId, title, filePath, sizeBytes, state, " +
                    "createdAt, updatedAt) VALUES " +
                    "('server-a', 'account-1', 'item-2', 'Failed Movie', " +
                    "'', 2048, 'failed', 30, 40)"
            )
        }
    }

    private fun createVersionTwoDatabase() {
        openLegacyDatabase(2) { sqlite ->
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS `offline_downloads` (" +
                    "`serverKey` TEXT NOT NULL, `accountId` TEXT NOT NULL, " +
                    "`itemId` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                    "`filePath` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, " +
                    "`state` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, " +
                    "`downloadId` TEXT NOT NULL DEFAULT '', " +
                    "`container` TEXT NOT NULL DEFAULT '', " +
                    "`videoCodec` TEXT NOT NULL DEFAULT '', " +
                    "`audioCodec` TEXT NOT NULL DEFAULT '', " +
                    "`tierName` TEXT NOT NULL DEFAULT '', " +
                    "`expectedSizeBytes` INTEGER NOT NULL DEFAULT 0, " +
                    "`finalSizeBytes` INTEGER NOT NULL DEFAULT 0, " +
                    "`serverStatus` TEXT NOT NULL DEFAULT 'ready', " +
                    "`progressDone` INTEGER NOT NULL DEFAULT 0, " +
                    "`progressTotal` INTEGER, `progressPercent` REAL, " +
                    "`progressRate` REAL, " +
                    "`progressUnit` TEXT NOT NULL DEFAULT '', " +
                    "`waitingReason` TEXT NOT NULL DEFAULT '', " +
                    "`error` TEXT NOT NULL DEFAULT '', `expiresAt` INTEGER, " +
                    "`readyAt` INTEGER, " +
                    "`deviceLabel` TEXT NOT NULL DEFAULT '', " +
                    "`relativePath` TEXT NOT NULL DEFAULT '', " +
                    "`localState` TEXT NOT NULL DEFAULT 'ready', " +
                    "`deletionRequestedAt` INTEGER, " +
                    "PRIMARY KEY(`serverKey`, `accountId`, `itemId`))"
            )
            sqlite.execSQL(
                "CREATE INDEX IF NOT EXISTS index_offline_downloads_downloadId " +
                    "ON offline_downloads (serverKey, accountId, downloadId)"
            )
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS offline_purge_requests (" +
                    "serverKey TEXT NOT NULL, accountId TEXT NOT NULL, " +
                    "requestedAt INTEGER NOT NULL, " +
                    "localCleanupPending INTEGER NOT NULL, " +
                    "remoteCleanupPending INTEGER NOT NULL, " +
                    "attempts INTEGER NOT NULL, lastError TEXT NOT NULL, " +
                    "PRIMARY KEY(serverKey, accountId))"
            )
            insertMasterHash(sqlite, "dbef312cfa1a880cc139ab62a1e823f5")
            sqlite.execSQL(
                "INSERT INTO offline_downloads " +
                    "(serverKey, accountId, itemId, title, filePath, sizeBytes, state, " +
                    "createdAt, updatedAt, downloadId, relativePath, localState) VALUES " +
                    "('server-a', 'account-1', 'item-1', 'Title', '', 4, 'ready', " +
                    "10, 20, 'download-legacy', 'item-1/media-download-legacy.mp4', 'ready')"
            )
            sqlite.execSQL(
                "INSERT INTO offline_purge_requests " +
                    "(serverKey, accountId, requestedAt, localCleanupPending, " +
                    "remoteCleanupPending, attempts, lastError) VALUES " +
                    "('server-a', 'account-1', 10, 1, 1, 1, 'remote_cleanup_failed')"
            )
        }
    }
}
