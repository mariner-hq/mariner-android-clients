package blue.mariner.mariner.core.offline

import java.io.File

/** Stable local error codes stored with failed downloads (never tokens or raw prose). */
object OfflineDownloadErrorCodes {
    const val DOWNLOAD_FAILED = "download_failed"
    const val CANCELLED = "cancelled"
    const val INTERRUPTED = "interrupted"
    const val SESSION_INACTIVE = "session_inactive"
    const val SIZE_MISMATCH = "size_mismatch"
    const val LOCAL_DELETE_FAILED = "local_delete_failed"
    const val REMOTE_CLEANUP_FAILED = "remote_cleanup_failed"
    const val SERVER_FAILED = "server_failed"
}

/** A verified, ready-to-read local copy inside its owning account root. */
data class OfflineLocalCopy(
    val serverKey: String,
    val accountId: String,
    val itemId: String,
    val downloadId: String,
    val relativePath: String,
    val file: File,
    val sizeBytes: Long,
    val expiresAt: Long?,
    val resume: OfflinePlaybackStateEntity? = null,
    val writer: OfflinePlaybackWriter? = null,
    val isOriginal: Boolean = false
)

/** A download operation with its existing row and uncommitted staging file. */
data class OfflineStagedDownload(
    val serverKey: String,
    val accountId: String,
    val itemId: String,
    val downloadId: String,
    val container: String,
    val stagedFile: StagedDownloadFile,
    val row: OfflineDownloadEntity
)

/** Result of a local delete request. */
data class OfflineDeleteOutcome(val deleted: Boolean, val pending: Boolean)

/** Result of an account purge attempt; a pending purge keeps its durable marker. */
data class OfflinePurgeOutcome(
    val complete: Boolean,
    val localCleanupPending: Boolean = false,
    val remoteCleanupPending: Boolean = false
)

/** Result of restoring the local catalogue on launch without network. */
data class OfflineRestoreResult(
    val ready: List<OfflineDownloadEntity>,
    val removedItemIds: List<String>,
    val pendingDeletionItemIds: List<String>,
    val pendingPurge: Boolean
)

/** Remaining durable cleanup work after a retry pass. */
data class OfflineRetrySummary(val pendingPurges: Int, val pendingItems: Int)

/**
 * Best-effort remote cancel/delete callback used only for explicit
 * user-initiated item deletion. Sign-out and expiry purges are local-only per
 * ADR-010 and never invoke this callback.
 */
fun interface OfflineRemoteDownloadCleaner {
    suspend fun cleanup(
        serverKey: String,
        accountId: String,
        downloads: List<OfflineDownloadEntity>
    ): Boolean
}
