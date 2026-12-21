package blue.mariner.mariner.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.offline.DownloadFileTransport
import blue.mariner.mariner.core.offline.DownloadSessionOwnership
import blue.mariner.mariner.core.offline.DownloadWorkRuntime
import blue.mariner.mariner.core.offline.DownloadWorkRuntimeRegistry
import blue.mariner.mariner.core.offline.OfflineDatabase
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.core.offline.OfflineFileStore
import blue.mariner.mariner.core.offline.OfflineStoragePaths
import java.io.File
import java.nio.file.Files
import javax.inject.Provider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineAccountIdentityTest {
    private lateinit var database: OfflineDatabase
    private lateinit var root: File
    private lateinit var repository: OfflineDownloadRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, OfflineDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        root = Files.createTempDirectory("offline-identity").toFile()
        repository = OfflineDownloadRepository(database, OfflineFileStore(root))
    }

    @After
    fun tearDown() {
        database.close()
        root.deleteRecursively()
    }

    @Test
    fun `server key hashes normalized server url and account id uses user id`() {
        val first = OfflineAccountIdentity.serverKey("https://Media.Example.com/mariner/")
        val second = OfflineAccountIdentity.serverKey("https://media.example.com/mariner")
        assertEquals(first, second)
        assertEquals(OfflineStoragePaths.hashedKey("https://media.example.com/mariner"), first)

        val session = offlineTestSession(
            serverUrl = "https://media.example.com/mariner",
            userId = "user-1"
        )
        val key = requireNotNull(OfflineAccountIdentity.from(session))
        assertEquals(first, key.serverKey)
        assertEquals("user-1", key.accountId)
        assertTrue(OfflineAccountIdentity.matches(session, key.serverKey, key.accountId))
        assertFalse(
            OfflineAccountIdentity.matches(
                session.copy(userId = "user-2"),
                key.serverKey,
                key.accountId
            )
        )
        assertFalse(
            OfflineAccountIdentity.matches(
                session.copy(serverUrl = "https://other.example.com/mariner"),
                key.serverKey,
                key.accountId
            )
        )
        assertFalse(OfflineAccountIdentity.matches(null, key.serverKey, key.accountId))
        assertNull(OfflineAccountIdentity.from(session.copy(userId = " ")))
        assertNull(OfflineAccountIdentity.serverKey("ftp://media.example.com"))
    }

    @Test
    fun `session ownership validates active account and server identity`() = runTest {
        val session = offlineTestSession(userId = "user-1")
        val key = requireNotNull(OfflineAccountIdentity.from(session))
        val gateway = OfflineFakeSessionGateway(session)
        val ownership = SessionDownloadOwnership(gateway)

        assertTrue(ownership.isActive(key.serverKey, key.accountId))
        assertFalse(ownership.isActive(key.serverKey, "user-2"))
        assertFalse(ownership.isActive("other-server", key.accountId))

        gateway.sessionState.value = session.copy(userId = "user-2")
        assertFalse(ownership.isActive(key.serverKey, key.accountId))
        gateway.sessionState.value = null
        assertFalse(ownership.isActive(key.serverKey, key.accountId))
    }

    @Test
    fun `runtime installer registers a lazy runtime before work executes`() = runTest {
        val previous = DownloadWorkRuntimeRegistry.current()
        try {
            DownloadWorkRuntimeRegistry.clear()
            var created = 0
            val transport = DownloadFileTransport { _, _, _ -> 0L }
            val ownership = DownloadSessionOwnership { _, _ -> true }
            val runtime = AppDownloadWorkRuntime(repository, transport, ownership)
            val provider = Provider<DownloadWorkRuntime> {
                created += 1
                runtime
            }

            OfflineRuntimeInstaller(provider).install()

            val installed = requireNotNull(DownloadWorkRuntimeRegistry.current())
            assertEquals(0, created)
            assertNotNull(installed.repository)
            assertEquals(1, created)
            assertSame(repository, installed.repository)
            assertSame(transport, installed.transport)
            assertSame(ownership, installed.sessionOwnership)
            assertTrue(installed.isSessionActive("server-a", "account-1"))
            assertEquals(1, created)
        } finally {
            restoreRegistry(previous)
        }
    }

    @Test
    fun `runtime installer installs without touching delegate until accessed`() {
        val previous = DownloadWorkRuntimeRegistry.current()
        try {
            DownloadWorkRuntimeRegistry.clear()
            var created = 0
            val provider = Provider<DownloadWorkRuntime> {
                created += 1
                AppDownloadWorkRuntime(
                    repository,
                    DownloadFileTransport { _, _, _ -> 0L },
                    DownloadSessionOwnership { _, _ -> true }
                )
            }
            OfflineRuntimeInstaller(provider).install()
            assertEquals(0, created)
            assertNotNull(DownloadWorkRuntimeRegistry.current())
            assertEquals(0, created)
        } finally {
            restoreRegistry(previous)
        }
    }

    private fun restoreRegistry(previous: DownloadWorkRuntime?) {
        if (previous == null) {
            DownloadWorkRuntimeRegistry.clear()
        } else {
            DownloadWorkRuntimeRegistry.install(previous)
        }
    }
}
