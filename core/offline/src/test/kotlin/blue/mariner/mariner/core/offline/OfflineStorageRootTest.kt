package blue.mariner.mariner.core.offline

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineStorageRootTest {
    @Test
    fun `private root lives under app no-backup storage`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = OfflineStorageRoot.privateRoot(context)

        assertEquals("offline-downloads", root.name)
        val noBackup = context.noBackupFilesDir.canonicalFile
        assertTrue(OfflineStoragePaths.isWithin(noBackup, root.canonicalFile))
        assertTrue(root.parentFile?.canonicalFile == noBackup)
        assertEquals(File(noBackup, "offline-downloads").canonicalFile, root.canonicalFile)
    }
}
