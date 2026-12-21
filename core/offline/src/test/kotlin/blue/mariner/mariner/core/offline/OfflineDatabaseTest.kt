package blue.mariner.mariner.core.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineDatabaseTest {
    private lateinit var database: OfflineDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, OfflineDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `upsert stores and deletes a downloaded item`() = runTest {
        val dao = database.downloads()
        val entity = download(accountId = "account-1")

        dao.upsert(entity)
        assertEquals(entity, dao.find("account-1", "item-1"))

        dao.delete(entity)
        assertNull(dao.find("account-1", "item-1"))
    }

    @Test
    fun `downloads are isolated per account`() = runTest {
        val dao = database.downloads()
        dao.upsert(download(accountId = "account-1"))
        dao.upsert(download(accountId = "account-2"))

        assertEquals("account-1", dao.find("account-1", "item-1")?.accountId)
        assertEquals("account-2", dao.find("account-2", "item-1")?.accountId)

        dao.clear("account-1")
        assertNull(dao.find("account-1", "item-1"))
        assertEquals("account-2", dao.find("account-2", "item-1")?.accountId)
    }

    private fun download(accountId: String) = OfflineDownloadEntity(
        accountId = accountId,
        itemId = "item-1",
        title = "Example",
        filePath = "/data/user/0/example/account-1/file.mp4",
        sizeBytes = 1024,
        state = "ready",
        createdAt = 1,
        updatedAt = 1
    )
}
