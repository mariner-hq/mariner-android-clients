package blue.mariner.mariner.core.offline

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
    fun `version 1 rows survive migration with additive defaults`() = runTest {
        createVersionOneDatabase()

        val database = Room.databaseBuilder(context, OfflineDatabase::class.java, databaseName)
            .addMigrations(OfflineMigrations.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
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
            assertNull(ready.expiresAt)
            assertNull(ready.readyAt)
            assertNull(ready.deletionRequestedAt)

            val failed = requireNotNull(dao.find("server-a", "account-1", "item-2"))
            assertEquals("failed", failed.state)
            assertEquals(DownloadLocalState.FAILED, failed.localState)
            assertEquals(DownloadServerStatus.FAILED, failed.serverStatus)
            assertEquals(2048L, failed.expectedSizeBytes)
            assertEquals(0L, failed.finalSizeBytes)
            assertFalse(failed.localState == DownloadLocalState.READY)
            assertNull(database.purgeRequests().find("server-a", "account-1"))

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
            assertTrue(database.openHelper.readableDatabase.version >= 2)
        } finally {
            database.close()
        }
    }

    private fun createVersionOneDatabase() {
        val file = context.getDatabasePath(databaseName)
        file.parentFile?.mkdirs()
        val sqlite = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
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
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS room_master_table " +
                    "(id INTEGER PRIMARY KEY,identity_hash TEXT)"
            )
            sqlite.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id, identity_hash) " +
                    "VALUES(42, 'fa7b4c99da6834604213c51788d0d91d')"
            )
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
            sqlite.version = 1
        } finally {
            sqlite.close()
        }
    }
}
