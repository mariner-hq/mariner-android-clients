package blue.mariner.mariner.core.offline

/** Result of executing one download work request. */
sealed interface DownloadWorkOutcome {
    data class Completed(val download: OfflineDownloadEntity) : DownloadWorkOutcome

    data class Retry(val errorCode: String) : DownloadWorkOutcome

    data class Failed(val errorCode: String) : DownloadWorkOutcome

    data class StaleSession(val errorCode: String = OfflineDownloadErrorCodes.SESSION_INACTIVE) :
        DownloadWorkOutcome
}
