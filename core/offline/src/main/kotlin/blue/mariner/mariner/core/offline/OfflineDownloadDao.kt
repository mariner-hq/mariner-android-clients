package blue.mariner.mariner.core.offline

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface OfflineDownloadDao {
    @Query(
        "SELECT * FROM offline_downloads WHERE accountId = :accountId " +
            "ORDER BY createdAt DESC"
    )
    fun observeAll(accountId: String): Flow<List<OfflineDownloadEntity>>

    @Query(
        "SELECT * FROM offline_downloads " +
            "WHERE accountId = :accountId AND itemId = :itemId LIMIT 1"
    )
    suspend fun find(accountId: String, itemId: String): OfflineDownloadEntity?

    @Upsert
    suspend fun upsert(download: OfflineDownloadEntity)

    @Delete
    suspend fun delete(download: OfflineDownloadEntity)

    @Query("DELETE FROM offline_downloads WHERE accountId = :accountId")
    suspend fun clear(accountId: String)
}
