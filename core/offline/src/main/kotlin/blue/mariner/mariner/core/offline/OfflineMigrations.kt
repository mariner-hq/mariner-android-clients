package blue.mariner.mariner.core.offline

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Forward migrations preserving every existing v1 offline row. */
object OfflineMigrations {
    val MIGRATION_4_5: Migration = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN isOriginal INTEGER NOT NULL DEFAULT 0"
            )
        }
    }

    // Legacy resume points have no evidence of an unacknowledged mutation.
    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE offline_playback_history (
                    serverKey TEXT NOT NULL, accountId TEXT NOT NULL, itemId TEXT NOT NULL,
                    lineage TEXT NOT NULL, revision INTEGER, remoteCompleted INTEGER NOT NULL,
                    sending_id TEXT, sending_position REAL, sending_duration REAL, sending_completed INTEGER,
                    queued_id TEXT, queued_position REAL, queued_duration REAL, queued_completed INTEGER,
                    PRIMARY KEY(serverKey, accountId, itemId))
                """.trimIndent()
            )
        }
    }

    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN downloadId TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN container TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN videoCodec TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN audioCodec TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN tierName TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN expectedSizeBytes INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN finalSizeBytes INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN serverStatus TEXT NOT NULL DEFAULT 'ready'"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN progressDone INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN progressTotal INTEGER"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN progressPercent REAL"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN progressRate REAL"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN progressUnit TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN waitingReason TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN error TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN expiresAt INTEGER"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN readyAt INTEGER"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN deviceLabel TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN relativePath TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN localState TEXT NOT NULL DEFAULT 'ready'"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN deletionRequestedAt INTEGER"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_offline_downloads_downloadId " +
                    "ON offline_downloads (serverKey, accountId, downloadId)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS offline_purge_requests (" +
                    "serverKey TEXT NOT NULL, " +
                    "accountId TEXT NOT NULL, " +
                    "requestedAt INTEGER NOT NULL, " +
                    "localCleanupPending INTEGER NOT NULL, " +
                    "remoteCleanupPending INTEGER NOT NULL, " +
                    "attempts INTEGER NOT NULL, " +
                    "lastError TEXT NOT NULL, " +
                    "PRIMARY KEY(serverKey, accountId))"
            )
            db.execSQL(
                "UPDATE offline_downloads SET " +
                    "localState = CASE WHEN state IN " +
                    "('queued', 'downloading', 'ready', 'failed', 'expired', 'deleting') " +
                    "THEN state ELSE 'ready' END, " +
                    "serverStatus = CASE WHEN state IN " +
                    "('queued', 'waiting', 'preparing', 'ready', 'failed', 'cancelled') " +
                    "THEN state ELSE 'ready' END, " +
                    "expectedSizeBytes = sizeBytes, " +
                    "finalSizeBytes = CASE WHEN state = 'ready' THEN sizeBytes ELSE 0 END"
            )
        }
    }

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN hdr INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN deliveredMode TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN subtitleTrackId TEXT NOT NULL DEFAULT ''"
            )
            db.execSQL(
                "ALTER TABLE offline_downloads ADD COLUMN " +
                    "remoteCleanupPending INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "UPDATE offline_purge_requests SET remoteCleanupPending = 0"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS offline_playback_state (" +
                    "serverKey TEXT NOT NULL, " +
                    "accountId TEXT NOT NULL, " +
                    "itemId TEXT NOT NULL, " +
                    "positionSeconds REAL NOT NULL DEFAULT 0, " +
                    "durationSeconds REAL, " +
                    "completed INTEGER NOT NULL DEFAULT 0, " +
                    "updatedAt INTEGER NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(serverKey, accountId, itemId))"
            )
        }
    }
}
