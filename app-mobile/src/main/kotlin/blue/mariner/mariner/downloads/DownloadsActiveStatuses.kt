package blue.mariner.mariner.downloads

import blue.mariner.mariner.core.offline.DownloadServerStatus

/** Server and mapped statuses that keep the Downloads preparation polling active. */
internal object DownloadsActiveStatuses {
    val serverStatuses: Set<DownloadServerStatus> = setOf(
        DownloadServerStatus.QUEUED,
        DownloadServerStatus.WAITING,
        DownloadServerStatus.PREPARING
    )

    val preparationStatuses: Set<DownloadStatus> = setOf(
        DownloadStatus.Queued,
        DownloadStatus.Waiting,
        DownloadStatus.Preparing
    )
}
