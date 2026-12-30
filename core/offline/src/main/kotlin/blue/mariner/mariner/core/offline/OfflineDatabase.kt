package blue.mariner.mariner.core.offline

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        OfflineDownloadEntity::class,
        OfflinePurgeEntity::class,
        OfflinePlaybackStateEntity::class,
        OfflinePlaybackHistory::class
    ],
    version = 5,
    exportSchema = true
)
@TypeConverters(OfflineConverters::class)
abstract class OfflineDatabase : RoomDatabase() {
    abstract fun downloads(): OfflineDownloadDao

    abstract fun purgeRequests(): OfflinePurgeDao

    abstract fun playbackState(): OfflinePlaybackStateDao

    internal abstract fun playbackHistory(): OfflinePlaybackHistoryDao

    companion object {
        const val DATABASE_NAME = "offline.db"

        fun open(context: Context, name: String = DATABASE_NAME): OfflineDatabase =
            Room.databaseBuilder(context.applicationContext, OfflineDatabase::class.java, name)
                .addMigrations(
                    OfflineMigrations.MIGRATION_1_2,
                    OfflineMigrations.MIGRATION_2_3,
                    OfflineMigrations.MIGRATION_3_4,
                    OfflineMigrations.MIGRATION_4_5
                )
                .build()
    }
}
