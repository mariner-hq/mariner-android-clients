package blue.mariner.mariner.core.offline

import androidx.room.Entity

/** One downloaded or pending local copy owned by a server and signed-in account. */
@Entity(
    tableName = "offline_downloads",
    primaryKeys = ["serverKey", "accountId", "itemId"]
)
data class OfflineDownloadEntity(
    val serverKey: String,
    val accountId: String,
    val itemId: String,
    val title: String,
    val filePath: String,
    val sizeBytes: Long,
    val state: String,
    val createdAt: Long,
    val updatedAt: Long
)
