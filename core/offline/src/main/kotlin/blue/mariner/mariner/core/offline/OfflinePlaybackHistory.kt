package blue.mariner.mariner.core.offline

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Upsert
import java.util.UUID

internal data class OfflineCheckpoint(
    val id: String,
    val position: Double,
    val duration: Double,
    val completed: Boolean
)

@Entity(
    tableName = "offline_playback_history",
    primaryKeys = ["serverKey", "accountId", "itemId"]
)
internal data class OfflinePlaybackHistory(
    val serverKey: String,
    val accountId: String,
    val itemId: String,
    val lineage: String = UUID.randomUUID().toString(),
    val revision: Long? = null,
    val remoteCompleted: Boolean = false,
    @Embedded(prefix = "sending_") val sending: OfflineCheckpoint? = null,
    @Embedded(prefix = "queued_") val queued: OfflineCheckpoint? = null
) {
    fun writer() = OfflinePlaybackWriter(serverKey, accountId, itemId, lineage)

    fun record(state: OfflinePlaybackStateEntity): OfflinePlaybackHistory {
        val duration = state.durationSeconds ?: return this
        if (duration > MAX_SECONDS || remoteCompleted) return this
        val latest = queued ?: sending
        // A trailing pause callback cannot turn a finish into ordinary progress.
        if (latest?.completed == true && !state.completed) return this
        // Progress carries no completion flag. Only an explicit finish below the
        // threshold needs an end position; preserve measured samples otherwise.
        val position = if (state.completed &&
            state.positionSeconds <
            duration * OfflinePlaybackStateStore.COMPLETION_THRESHOLD_FRACTION
        ) {
            duration
        } else {
            state.positionSeconds
        }
        if (latest?.position == position &&
            latest.duration == duration &&
            latest.completed == state.completed
        ) {
            return this
        }
        return copy(
            queued = OfflineCheckpoint(
                UUID.randomUUID().toString(),
                position,
                duration,
                state.completed
            )
        )
    }

    companion object {
        private const val MAX_SECONDS = 31_536_000.0
    }
}

@Dao
internal interface OfflinePlaybackHistoryDao {
    @Query(
        "SELECT * FROM offline_playback_history WHERE serverKey = :serverKey " +
            "AND accountId = :accountId AND itemId = :itemId"
    )
    suspend fun find(serverKey: String, accountId: String, itemId: String): OfflinePlaybackHistory?

    @Query(
        "SELECT * FROM offline_playback_history WHERE serverKey = :serverKey " +
            "AND accountId = :accountId AND (queued_id IS NOT NULL OR sending_id IS NOT NULL) " +
            "ORDER BY itemId"
    )
    suspend fun pending(serverKey: String, accountId: String): List<OfflinePlaybackHistory>

    @Upsert
    suspend fun upsert(history: OfflinePlaybackHistory)
}
