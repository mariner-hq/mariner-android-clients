package blue.mariner.mariner.core.offline

import androidx.room.Entity

/**
 * Durable account purge intent. The marker survives failures so an interrupted
 * purge can be retried without restoring deleted copies.
 */
@Entity(
    tableName = "offline_purge_requests",
    primaryKeys = ["serverKey", "accountId"]
)
data class OfflinePurgeEntity(
    val serverKey: String,
    val accountId: String,
    val requestedAt: Long,
    val localCleanupPending: Boolean = true,
    val remoteCleanupPending: Boolean = false,
    val attempts: Int = 0,
    val lastError: String = ""
)
