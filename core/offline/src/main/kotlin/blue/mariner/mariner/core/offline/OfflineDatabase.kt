package blue.mariner.mariner.core.offline

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        OfflineDownloadEntity::class,
        OfflinePurgeEntity::class
    ],
    version = 2,
    exportSchema = true
)
@TypeConverters(OfflineConverters::class)
abstract class OfflineDatabase : RoomDatabase() {
    abstract fun downloads(): OfflineDownloadDao

    abstract fun purgeRequests(): OfflinePurgeDao

    companion object {
        const val DATABASE_NAME = "offline.db"

        fun open(context: Context, name: String = DATABASE_NAME): OfflineDatabase =
            Room.databaseBuilder(context.applicationContext, OfflineDatabase::class.java, name)
                .addMigrations(OfflineMigrations.MIGRATION_1_2)
                .build()
    }
}
