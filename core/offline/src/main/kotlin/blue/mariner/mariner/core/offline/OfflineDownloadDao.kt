package blue.mariner.mariner.core.offline

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface OfflineDownloadDao {
    @Query(
        "SELECT * FROM offline_downloads " +
            "WHERE serverKey = :serverKey AND accountId = :accountId " +
            "ORDER BY createdAt DESC"
    )
    fun observeAll(serverKey: String, accountId: String): Flow<List<OfflineDownloadEntity>>

    @Query(
        "SELECT * FROM offline_downloads " +
            "WHERE serverKey = :serverKey AND accountId = :accountId " +
            "ORDER BY createdAt DESC"
    )
    suspend fun listAll(serverKey: String, accountId: String): List<OfflineDownloadEntity>

    @Query(
        "SELECT * FROM offline_downloads " +
            "WHERE serverKey = :serverKey AND accountId = :accountId AND itemId = :itemId LIMIT 1"
    )
    suspend fun find(serverKey: String, accountId: String, itemId: String): OfflineDownloadEntity?

    @Query(
        "SELECT * FROM offline_downloads " +
            "WHERE serverKey = :serverKey AND accountId = :accountId " +
            "AND downloadId = :downloadId ORDER BY createdAt DESC LIMIT 1"
    )
    suspend fun findByDownloadId(
        serverKey: String,
        accountId: String,
        downloadId: String
    ): OfflineDownloadEntity?

    @Query(
        "UPDATE offline_downloads SET progressDone = :done, progressTotal = :total, " +
            "progressPercent = :percent, progressRate = :rate, progressUnit = :unit, " +
            "updatedAt = :updatedAt " +
            "WHERE serverKey = :serverKey AND accountId = :accountId AND itemId = :itemId"
    )
    suspend fun updateProgress(
        serverKey: String,
        accountId: String,
        itemId: String,
        done: Long,
        total: Long?,
        percent: Double?,
        rate: Double?,
        unit: String,
        updatedAt: Long
    ): Int

    @Query(
        "UPDATE offline_downloads SET localState = 'deleting', " +
            "deletionRequestedAt = :requestedAt, updatedAt = :requestedAt " +
            "WHERE serverKey = :serverKey AND accountId = :accountId"
    )
    suspend fun markAccountDeleting(serverKey: String, accountId: String, requestedAt: Long): Int

    @Query(
        "SELECT * FROM offline_downloads " +
            "WHERE localState = 'deleting' OR deletionRequestedAt IS NOT NULL"
    )
    suspend fun listPendingDeletions(): List<OfflineDownloadEntity>

    @Upsert
    suspend fun upsert(download: OfflineDownloadEntity)

    @Delete
    suspend fun delete(download: OfflineDownloadEntity)

    @Query("DELETE FROM offline_downloads WHERE serverKey = :serverKey AND accountId = :accountId")
    suspend fun clear(serverKey: String, accountId: String)
}
