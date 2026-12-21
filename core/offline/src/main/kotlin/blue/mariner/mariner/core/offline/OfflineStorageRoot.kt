package blue.mariner.mariner.core.offline

import android.content.Context
import java.io.File

/**
 * App-private offline root. [Context.getNoBackupFilesDir] keeps downloaded
 * media out of automatic backup and device transfer, matching the app
 * manifest backup exclusions.
 */
object OfflineStorageRoot {
    private const val DIRECTORY_NAME = "offline-downloads"

    fun privateRoot(context: Context): File =
        File(context.applicationContext.noBackupFilesDir, DIRECTORY_NAME)
}
