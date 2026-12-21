package blue.mariner.mariner.core.offline

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface OfflinePurgeDao {
    @Query(
        "SELECT * FROM offline_purge_requests " +
            "WHERE serverKey = :serverKey AND accountId = :accountId LIMIT 1"
    )
    suspend fun find(serverKey: String, accountId: String): OfflinePurgeEntity?

    @Query(
        "SELECT * FROM offline_purge_requests " +
            "WHERE serverKey = :serverKey AND accountId = :accountId LIMIT 1"
    )
    fun observe(serverKey: String, accountId: String): Flow<OfflinePurgeEntity?>

    @Query("SELECT * FROM offline_purge_requests ORDER BY requestedAt ASC")
    suspend fun listAll(): List<OfflinePurgeEntity>

    @Upsert
    suspend fun upsert(request: OfflinePurgeEntity)

    @Delete
    suspend fun delete(request: OfflinePurgeEntity)
}
