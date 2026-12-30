package blue.mariner.mariner.core.offline

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * One downloaded or pending local copy owned by a server and signed-in account.
 * Existing v1 columns keep their names and meaning; v2 and v3 fields are
 * additive. The item key stays single-copy-per-item in M4: a different server
 * downloadId never overwrites a committed READY local copy during sync.
 */
@Entity(
    tableName = "offline_downloads",
    primaryKeys = ["serverKey", "accountId", "itemId"],
    indices = [
        Index(
            value = ["serverKey", "accountId", "downloadId"],
            name = "index_offline_downloads_downloadId"
        )
    ]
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
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "''")
    val downloadId: String = "",
    @ColumnInfo(defaultValue = "''")
    val container: String = "",
    @ColumnInfo(defaultValue = "''")
    val videoCodec: String = "",
    @ColumnInfo(defaultValue = "''")
    val audioCodec: String = "",
    @ColumnInfo(defaultValue = "''")
    val tierName: String = "",
    @ColumnInfo(defaultValue = "0")
    val expectedSizeBytes: Long = 0,
    @ColumnInfo(defaultValue = "0")
    val finalSizeBytes: Long = 0,
    @ColumnInfo(defaultValue = "'ready'")
    val serverStatus: DownloadServerStatus = DownloadServerStatus.READY,
    @ColumnInfo(defaultValue = "0")
    val progressDone: Long = 0,
    val progressTotal: Long? = null,
    val progressPercent: Double? = null,
    val progressRate: Double? = null,
    @ColumnInfo(defaultValue = "''")
    val progressUnit: String = "",
    @ColumnInfo(defaultValue = "''")
    val waitingReason: String = "",
    @ColumnInfo(defaultValue = "''")
    val error: String = "",
    val expiresAt: Long? = null,
    val readyAt: Long? = null,
    @ColumnInfo(defaultValue = "''")
    val deviceLabel: String = "",
    @ColumnInfo(defaultValue = "''")
    val relativePath: String = "",
    @ColumnInfo(defaultValue = "'ready'")
    val localState: DownloadLocalState = DownloadLocalState.READY,
    val deletionRequestedAt: Long? = null,
    @ColumnInfo(defaultValue = "0")
    val hdr: Boolean = false,
    @ColumnInfo(defaultValue = "''")
    val deliveredMode: String = "",
    @ColumnInfo(defaultValue = "''")
    val subtitleTrackId: String = "",
    @ColumnInfo(defaultValue = "0")
    val remoteCleanupPending: Boolean = false,
    @ColumnInfo(defaultValue = "0")
    val isOriginal: Boolean = false
)
