package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.DownloadOptionsResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.offline.OfflineDeleteOutcome
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.offline.OfflinePurgeOutcome
import blue.mariner.mariner.core.offline.OfflineRestoreResult
import blue.mariner.mariner.core.offline.OfflineRetrySummary
import blue.mariner.mariner.core.session.Session
import java.util.UUID

/** Typed failure for gateway calls: boundary API error or local precondition code. */
sealed interface OfflineDownloadFailure {
    data class Api(val error: MarinerError) : OfflineDownloadFailure

    data class Local(val code: String) : OfflineDownloadFailure
}

object OfflineDownloadLocalErrorCodes {
    const val ACCOUNT_UNAVAILABLE = "account_unavailable"
    const val DOWNLOAD_ID_REQUIRED = "download_id_required"
    const val PURGE_PENDING = "purge_pending"
    const val ACCOUNT_MISMATCH = "account_mismatch"
    const val DOWNLOAD_NOT_FOUND = "download_not_found"
    const val DOWNLOAD_LIST_CHANGED = "download_list_changed"
    const val SERVER_NOT_READY = "server_not_ready"
    const val INVALID_LOCAL_STATE = "invalid_local_state"
}

data class OfflineSyncResult(
    val upserted: Int,
    val enqueued: Int,
    val cancelledWork: Int,
    val removedStale: Int
)

sealed interface OfflineSyncOutcome {
    data class Success(val result: OfflineSyncResult) : OfflineSyncOutcome

    data class Failure(val failure: OfflineDownloadFailure) : OfflineSyncOutcome
}

sealed interface OfflineDownloadOptionsOutcome {
    data class Success(val options: DownloadOptionsResponse) : OfflineDownloadOptionsOutcome

    data class Failure(val failure: OfflineDownloadFailure) : OfflineDownloadOptionsOutcome
}

sealed interface OfflineRequestDownloadOutcome {
    data class Accepted(val download: OfflineDownloadEntity, val workId: UUID?) :
        OfflineRequestDownloadOutcome

    data class Failure(val failure: OfflineDownloadFailure) : OfflineRequestDownloadOutcome
}

sealed interface OfflineDownloadActionOutcome {
    data class Success(val download: OfflineDownloadEntity, val workId: UUID? = null) :
        OfflineDownloadActionOutcome

    data class Failure(val failure: OfflineDownloadFailure) : OfflineDownloadActionOutcome
}

sealed interface OfflineDeleteDownloadOutcome {
    data class Success(val outcome: OfflineDeleteOutcome) : OfflineDeleteDownloadOutcome

    data class Failure(val failure: OfflineDownloadFailure) : OfflineDeleteDownloadOutcome
}

data class OfflineSessionActivationOutcome(
    val restore: OfflineRestoreResult?,
    val retry: OfflineRetrySummary,
    val sync: OfflineSyncOutcome?
)

data class OfflineSessionSignOutOutcome(val purge: OfflinePurgeOutcome?)

/** Session lifecycle hooks the shell can call around restore, sign-in and sign-out. */
interface OfflineSessionHooks {
    suspend fun onRestore(session: Session?): OfflineSessionActivationOutcome

    suspend fun onSignedIn(session: Session): OfflineSessionActivationOutcome

    suspend fun onAccountSwitched(session: Session): OfflineSessionActivationOutcome

    suspend fun onSignOut(session: Session?): OfflineSessionSignOutOutcome

    suspend fun retryPendingMaintenance(session: Session?): OfflineRetrySummary
}
