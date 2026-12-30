package blue.mariner.mariner.offline

import blue.mariner.mariner.core.offline.DownloadWorkRequest
import blue.mariner.mariner.core.offline.DownloadWorkRuntime
import blue.mariner.mariner.core.offline.DownloadWorkRuntimeRegistry
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Provider

/** Installs the process-wide download runtime before any background work runs. */
class OfflineRuntimeInstaller(private val runtimeProvider: Provider<DownloadWorkRuntime>) {
    fun install() {
        DownloadWorkRuntimeRegistry.install(LazyDownloadWorkRuntime(runtimeProvider))
    }
}

private class LazyDownloadWorkRuntime(private val runtimeProvider: Provider<DownloadWorkRuntime>) :
    DownloadWorkRuntime {
    private val delegate: DownloadWorkRuntime by lazy { runtimeProvider.get() }

    override val repository
        get() = delegate.repository

    override val transport
        get() = delegate.transport

    override val sessionOwnership
        get() = delegate.sessionOwnership

    override suspend fun isSessionActive(serverKey: String, accountId: String): Boolean =
        delegate.isSessionActive(serverKey, accountId)

    override fun onCopyReady(request: DownloadWorkRequest) = delegate.onCopyReady(request)
}

/** Hilt entry point used by the Application because fields cannot use lateinit. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface OfflineRuntimeEntryPoint {
    fun offlineRuntimeInstaller(): OfflineRuntimeInstaller

    fun offlinePlaybackSync(): OfflinePlaybackSync
}
