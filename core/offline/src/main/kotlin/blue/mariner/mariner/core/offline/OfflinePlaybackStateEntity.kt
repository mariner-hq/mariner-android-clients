package blue.mariner.mariner.core.offline

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * Local playback resume state for one account-scoped offline item. The key
 * matches the single-copy-per-item download row; cleanup paths remove it with
 * the local copy.
 */
@Entity(
    tableName = "offline_playback_state",
    primaryKeys = ["serverKey", "accountId", "itemId"]
)
data class OfflinePlaybackStateEntity(
    val serverKey: String,
    val accountId: String,
    val itemId: String,
    @ColumnInfo(defaultValue = "0")
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double? = null,
    @ColumnInfo(defaultValue = "0")
    val completed: Boolean = false,
    @ColumnInfo(defaultValue = "0")
    val updatedAt: Long = 0L
)
