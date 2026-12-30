package blue.mariner.mariner.core.offline

/** Session ownership callback checked by workers before committing or publishing. */
fun interface DownloadSessionOwnership {
    suspend fun isActive(serverKey: String, accountId: String): Boolean
}

/** Runtime dependencies injected by app-mobile for background download work. */
interface DownloadWorkRuntime {
    val repository: OfflineDownloadRepository

    val transport: DownloadFileTransport

    val sessionOwnership: DownloadSessionOwnership

    suspend fun isSessionActive(serverKey: String, accountId: String): Boolean =
        sessionOwnership.isActive(serverKey, accountId)

    fun onCopyReady(request: DownloadWorkRequest) {}
}

/** Process-wide seam installed by app-mobile before WorkManager starts work. */
object DownloadWorkRuntimeRegistry {
    @Volatile
    private var runtime: DownloadWorkRuntime? = null

    fun install(value: DownloadWorkRuntime) {
        runtime = value
    }

    fun clear() {
        runtime = null
    }

    fun current(): DownloadWorkRuntime? = runtime
}
