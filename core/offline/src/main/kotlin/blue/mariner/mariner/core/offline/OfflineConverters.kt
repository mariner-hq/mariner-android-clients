package blue.mariner.mariner.core.offline

import androidx.room.TypeConverter

/** Room converters keeping persisted enum values readable and additive. */
class OfflineConverters {
    @TypeConverter
    fun localStateToWire(value: DownloadLocalState): String = value.wire

    @TypeConverter
    fun localStateFromWire(value: String): DownloadLocalState = DownloadLocalState.fromWire(value)

    @TypeConverter
    fun serverStatusToWire(value: DownloadServerStatus): String = value.wire

    @TypeConverter
    fun serverStatusFromWire(value: String): DownloadServerStatus =
        DownloadServerStatus.fromWire(value)
}
