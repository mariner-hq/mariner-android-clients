package blue.mariner.mariner.core.offline

import java.util.UUID

/** Queue boundary for offline download work, suitable for app-mobile callers. */
interface DownloadWorkQueue {
    fun enqueue(request: DownloadWorkRequest): UUID

    fun retry(request: DownloadWorkRequest): UUID

    fun cancel(serverKey: String, accountId: String, itemId: String, downloadId: String)

    fun cancelAccount(serverKey: String, accountId: String)

    fun pruneFinishedWork()
}
