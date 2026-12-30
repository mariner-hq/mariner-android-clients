package blue.mariner.mariner.core.offline

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface OfflinePlaybackStateDao {
    @Query(
        "SELECT * FROM offline_playback_state " +
            "WHERE serverKey = :serverKey AND accountId = :accountId AND itemId = :itemId LIMIT 1"
    )
    suspend fun find(
        serverKey: String,
        accountId: String,
        itemId: String
    ): OfflinePlaybackStateEntity?

    @Query(
        "SELECT * FROM offline_playback_state " +
            "WHERE serverKey = :serverKey AND accountId = :accountId AND itemId = :itemId LIMIT 1"
    )
    fun observe(
        serverKey: String,
        accountId: String,
        itemId: String
    ): Flow<OfflinePlaybackStateEntity?>

    @Upsert
    suspend fun upsert(state: OfflinePlaybackStateEntity)

    @Query(
        "DELETE FROM offline_playback_state " +
            "WHERE serverKey = :serverKey AND accountId = :accountId AND itemId = :itemId"
    )
    suspend fun deleteResume(serverKey: String, accountId: String, itemId: String): Int

    @Query(
        "DELETE FROM offline_playback_state " +
            "WHERE serverKey = :serverKey AND accountId = :accountId"
    )
    suspend fun clearResumes(serverKey: String, accountId: String): Int

    @Query(
        "DELETE FROM offline_playback_history " +
            "WHERE serverKey = :serverKey AND accountId = :accountId AND itemId = :itemId"
    )
    suspend fun deleteHistory(serverKey: String, accountId: String, itemId: String)

    @Query(
        "DELETE FROM offline_playback_history WHERE serverKey = :serverKey AND accountId = :accountId"
    )
    suspend fun clearHistory(serverKey: String, accountId: String)

    @Transaction
    suspend fun delete(serverKey: String, accountId: String, itemId: String): Int {
        deleteHistory(serverKey, accountId, itemId)
        return deleteResume(serverKey, accountId, itemId)
    }

    @Transaction
    suspend fun clear(serverKey: String, accountId: String): Int {
        clearHistory(serverKey, accountId)
        return clearResumes(serverKey, accountId)
    }
}
