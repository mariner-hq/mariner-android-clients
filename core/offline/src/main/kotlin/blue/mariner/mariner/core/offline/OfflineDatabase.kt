package blue.mariner.mariner.core.offline

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [OfflineDownloadEntity::class],
    version = 1,
    exportSchema = true
)
abstract class OfflineDatabase : RoomDatabase() {
    abstract fun downloads(): OfflineDownloadDao
}
