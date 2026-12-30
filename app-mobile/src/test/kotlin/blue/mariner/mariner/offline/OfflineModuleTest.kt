package blue.mariner.mariner.offline

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.offline.DownloadWorkRuntimeRegistry
import blue.mariner.mariner.core.offline.OfflineDatabase
import blue.mariner.mariner.core.offline.OfflineStoragePaths
import blue.mariner.mariner.core.offline.OfflineStorageRoot
import blue.mariner.mariner.core.offline.WorkManagerDownloadQueue
import blue.mariner.mariner.di.OfflineModule
import javax.inject.Provider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineModuleTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        context.deleteDatabase(OfflineDatabase.DATABASE_NAME)
        OfflineStorageRoot.privateRoot(context).deleteRecursively()
    }

    @Test
    fun `application installs the offline work runtime on create`() {
        assertNotNull(DownloadWorkRuntimeRegistry.current())
    }

    @Test
    fun `offline module wires database repository transport runtime gateway and hooks`() =
        runBlocking {
            val previous = DownloadWorkRuntimeRegistry.current()
            try {
                val database = OfflineModule.provideOfflineDatabase(context)
                try {
                    val fileStore = OfflineModule.provideOfflineFileStore(context)
                    val directory = fileStore.accountDirectory("server-a", "account-1")
                    assertTrue(
                        OfflineStoragePaths.isWithin(
                            OfflineStorageRoot.privateRoot(context),
                            directory
                        )
                    )
                    val repository = OfflineModule.provideOfflineDownloadRepository(
                        database,
                        fileStore
                    )
                    val sessionGateway = OfflineFakeSessionGateway(offlineTestSession())
                    val scheduler = RecordingScheduler()
                    val queue: blue.mariner.mariner.core.offline.DownloadWorkQueue =
                        WorkManagerDownloadQueue(scheduler)
                    val cleaner = OfflineModule.provideOfflineRemoteDownloadCleaner(
                        sessionGateway
                    )
                    val coordinator = OfflineModule.provideOfflineDownloadCoordinator(
                        repository,
                        queue,
                        cleaner
                    )
                    val transport = OfflineModule.provideDownloadFileTransport(sessionGateway)
                    val ownership = OfflineModule.provideDownloadSessionOwnership(sessionGateway)
                    val runtime = OfflineModule.provideDownloadWorkRuntime(
                        repository,
                        transport,
                        ownership,
                        OfflinePlaybackWork(scheduler)
                    )
                    val installer = OfflineModule.provideOfflineRuntimeInstaller(
                        Provider { runtime }
                    )
                    assertNotNull(installer)
                    DownloadWorkRuntimeRegistry.clear()
                    installer.install()
                    val installed = requireNotNull(DownloadWorkRuntimeRegistry.current())
                    assertSame(repository, installed.repository)
                    assertSame(transport, installed.transport)
                    assertSame(ownership, installed.sessionOwnership)
                    val gateway = OfflineModule.provideOfflineDownloadsGateway(
                        sessionGateway,
                        repository,
                        coordinator,
                        queue,
                        OfflinePlaybackWork(scheduler)
                    )
                    val lifecycle = OfflineModule.provideOfflineSessionLifecycle(
                        sessionGateway,
                        gateway,
                        coordinator,
                        queue,
                        repository
                    )
                    val hooks = OfflineModule.provideOfflineSessionHooks(lifecycle)
                    assertNotNull(gateway)
                    assertSame(lifecycle, hooks)
                } finally {
                    database.close()
                }
            } finally {
                if (previous == null) {
                    DownloadWorkRuntimeRegistry.clear()
                } else {
                    DownloadWorkRuntimeRegistry.install(previous)
                }
            }
        }

    @Test
    fun `clearing registry leaves no installed runtime`() {
        val previous = DownloadWorkRuntimeRegistry.current()
        try {
            DownloadWorkRuntimeRegistry.clear()
            assertNull(DownloadWorkRuntimeRegistry.current())
        } finally {
            previous?.let(DownloadWorkRuntimeRegistry::install)
        }
    }
}
