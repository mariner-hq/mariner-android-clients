package blue.mariner.mariner.di

import android.content.Context
import androidx.work.WorkManager
import blue.mariner.mariner.core.offline.DownloadFileTransport
import blue.mariner.mariner.core.offline.DownloadSessionOwnership
import blue.mariner.mariner.core.offline.DownloadWorkQueue
import blue.mariner.mariner.core.offline.DownloadWorkRuntime
import blue.mariner.mariner.core.offline.OfflineDatabase
import blue.mariner.mariner.core.offline.OfflineDownloadCoordinator
import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.core.offline.OfflineFileStore
import blue.mariner.mariner.core.offline.OfflineRemoteDownloadCleaner
import blue.mariner.mariner.core.offline.OfflineStorageRoot
import blue.mariner.mariner.core.offline.WorkManagerDownloadQueue
import blue.mariner.mariner.core.offline.WorkManagerDownloadScheduler
import blue.mariner.mariner.downloads.CoroutineDownloadsRefreshTicker
import blue.mariner.mariner.downloads.DownloadsClock
import blue.mariner.mariner.downloads.DownloadsRefreshTicker
import blue.mariner.mariner.offline.AppDownloadWorkRuntime
import blue.mariner.mariner.offline.LocalPlaybackAccess
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import blue.mariner.mariner.offline.OfflinePlaybackWork
import blue.mariner.mariner.offline.OfflineRuntimeInstaller
import blue.mariner.mariner.offline.OfflineSessionHooks
import blue.mariner.mariner.offline.OfflineSessionLifecycle
import blue.mariner.mariner.offline.ScopedDownloadFileTransport
import blue.mariner.mariner.offline.SessionDownloadOwnership
import blue.mariner.mariner.offline.SessionLifecycleCoordinator
import blue.mariner.mariner.offline.SessionOfflineDownloadsGateway
import blue.mariner.mariner.offline.SessionRemoteDownloadCleaner
import blue.mariner.mariner.session.SessionGateway
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Provider
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object OfflineModule {
    @Provides
    @Singleton
    fun provideOfflineDatabase(@ApplicationContext context: Context): OfflineDatabase =
        OfflineDatabase.open(context)

    @Provides
    @Singleton
    fun provideOfflineFileStore(@ApplicationContext context: Context): OfflineFileStore =
        OfflineFileStore(OfflineStorageRoot.privateRoot(context))

    @Provides
    @Singleton
    fun provideOfflineDownloadRepository(
        database: OfflineDatabase,
        fileStore: OfflineFileStore
    ): OfflineDownloadRepository = OfflineDownloadRepository(database, fileStore)

    @Provides
    @Singleton
    fun provideWorkManagerDownloadQueue(
        @ApplicationContext context: Context
    ): WorkManagerDownloadQueue = WorkManagerDownloadQueue.fromContext(context)

    @Provides
    @Singleton
    fun provideDownloadWorkQueue(queue: WorkManagerDownloadQueue): DownloadWorkQueue = queue

    @Provides
    @Singleton
    fun providePlaybackWork(@ApplicationContext context: Context): OfflinePlaybackWork =
        OfflinePlaybackWork(WorkManagerDownloadScheduler(WorkManager.getInstance(context)))

    @Provides
    @Singleton
    fun provideOfflineRemoteDownloadCleaner(
        sessionGateway: SessionGateway
    ): OfflineRemoteDownloadCleaner = SessionRemoteDownloadCleaner(sessionGateway)

    @Provides
    @Singleton
    fun provideOfflineDownloadCoordinator(
        repository: OfflineDownloadRepository,
        queue: DownloadWorkQueue,
        remoteCleaner: OfflineRemoteDownloadCleaner
    ): OfflineDownloadCoordinator = OfflineDownloadCoordinator(repository, queue, remoteCleaner)

    @Provides
    @Singleton
    fun provideDownloadFileTransport(sessionGateway: SessionGateway): DownloadFileTransport =
        ScopedDownloadFileTransport(sessionGateway)

    @Provides
    @Singleton
    fun provideDownloadSessionOwnership(sessionGateway: SessionGateway): DownloadSessionOwnership =
        SessionDownloadOwnership(sessionGateway)

    @Provides
    @Singleton
    fun provideDownloadWorkRuntime(
        repository: OfflineDownloadRepository,
        transport: DownloadFileTransport,
        sessionOwnership: DownloadSessionOwnership,
        playbackWork: OfflinePlaybackWork
    ): DownloadWorkRuntime =
        AppDownloadWorkRuntime(repository, transport, sessionOwnership, playbackWork)

    @Provides
    @Singleton
    fun provideOfflineRuntimeInstaller(
        runtimeProvider: Provider<DownloadWorkRuntime>
    ): OfflineRuntimeInstaller = OfflineRuntimeInstaller(runtimeProvider)

    @Provides
    @Singleton
    fun provideOfflineDownloadsGateway(
        sessionGateway: SessionGateway,
        repository: OfflineDownloadRepository,
        coordinator: OfflineDownloadCoordinator,
        queue: DownloadWorkQueue,
        playbackWork: OfflinePlaybackWork
    ): OfflineDownloadsGateway = SessionOfflineDownloadsGateway(
        sessionGateway = sessionGateway,
        repository = repository,
        coordinator = coordinator,
        queue = queue,
        playbackWork = playbackWork
    )

    @Provides
    @Singleton
    fun provideOfflineSessionLifecycle(
        sessionGateway: SessionGateway,
        downloadsGateway: OfflineDownloadsGateway,
        coordinator: OfflineDownloadCoordinator,
        queue: DownloadWorkQueue,
        repository: OfflineDownloadRepository
    ): OfflineSessionLifecycle = OfflineSessionLifecycle(
        sessionGateway = sessionGateway,
        downloadsGateway = downloadsGateway,
        coordinator = coordinator,
        queue = queue,
        repository = repository
    )

    @Provides
    @Singleton
    fun provideOfflineSessionHooks(lifecycle: OfflineSessionLifecycle): OfflineSessionHooks =
        lifecycle

    @Provides
    @Singleton
    fun provideLocalPlaybackAccess(): LocalPlaybackAccess = LocalPlaybackAccess()

    @Provides
    @Singleton
    fun provideDownloadsRefreshTicker(): DownloadsRefreshTicker = CoroutineDownloadsRefreshTicker()

    @Provides
    fun provideDownloadsClock(): DownloadsClock = DownloadsClock(System::currentTimeMillis)

    @Provides
    @Singleton
    fun provideSessionLifecycleCoordinator(
        sessionGateway: SessionGateway,
        hooks: OfflineSessionHooks,
        localPlaybackAccess: LocalPlaybackAccess
    ): SessionLifecycleCoordinator = SessionLifecycleCoordinator(
        sessionGateway = sessionGateway,
        hooks = hooks,
        localPlaybackAccess = localPlaybackAccess
    )
}
