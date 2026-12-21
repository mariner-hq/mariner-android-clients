package blue.mariner.mariner.core.offline

import androidx.room.Dao
import androidx.room.Query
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
    suspend fun delete(serverKey: String, accountId: String, itemId: String): Int

    @Query(
        "DELETE FROM offline_playback_state " +
            "WHERE serverKey = :serverKey AND accountId = :accountId"
    )
    suspend fun clear(serverKey: String, accountId: String): Int
}
