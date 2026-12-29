package blue.mariner.mariner.core.offline

internal fun workRequest(itemId: String, downloadId: String) = DownloadWorkRequest(
    serverKey = "server-a",
    accountId = "account-1",
    itemId = itemId,
    downloadId = downloadId,
    container = "mp4"
)

internal class FakeOwnership(private val responder: suspend (Int) -> Boolean = { true }) :
    DownloadSessionOwnership {
    var calls = 0

    override suspend fun isActive(serverKey: String, accountId: String): Boolean {
        calls += 1
        return responder(calls)
    }
}

internal class FakeRuntime(
    override val repository: OfflineDownloadRepository,
    override val transport: DownloadFileTransport,
    override val sessionOwnership: DownloadSessionOwnership = FakeOwnership()
) : DownloadWorkRuntime
