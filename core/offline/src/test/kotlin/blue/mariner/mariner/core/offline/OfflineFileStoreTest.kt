package blue.mariner.mariner.core.offline

import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class OfflineFileStoreTest : OfflineFilesFixture(1_600_000_000_000L) {
    @Test
    fun `atomic writes commit within account root and clean staging`() = runTest {
        val committed = fileStore.writeAtomically(
            serverKey = "server-a",
            accountId = "account-1",
            itemId = "item-1",
            downloadId = "download-1",
            container = "mp4"
        ) { staging ->
            staging.writeBytes(byteArrayOf(1, 2, 3, 4))
        }

        assertEquals(4L, committed.sizeBytes)
        assertTrue(committed.relativePath.startsWith("item-1/media-download-1.mp4"))
        val accountDir = fileStore.accountDirectory("server-a", "account-1")
        assertTrue(OfflineStoragePaths.isWithin(accountDir, committed.file))
        assertArrayEquals(
            byteArrayOf(1, 2, 3, 4),
            fileStore.readCommittedBytes("server-a", "account-1", committed.relativePath)
        )
        val itemDir = OfflineStoragePaths.itemDirectory(accountDir, "item-1")
        assertEquals(0, itemDir.listFiles().orEmpty().count { it.name.startsWith(".staging-") })
    }

    @Test
    fun `failed atomic write rolls back without replacing committed copy`() = runTest {
        val first = fileStore.writeAtomically(
            serverKey = "server-a",
            accountId = "account-1",
            itemId = "item-1",
            downloadId = "download-1",
            container = "mp4"
        ) { staging -> staging.writeBytes(byteArrayOf(9, 9, 9)) }

        val failure = runCatching {
            fileStore.writeAtomically(
                serverKey = "server-a",
                accountId = "account-1",
                itemId = "item-1",
                downloadId = "download-1",
                container = "mp4"
            ) { staging ->
                staging.writeBytes(byteArrayOf(1, 1))
                throw IOException("interrupted writer")
            }
        }

        assertTrue(failure.isFailure)
        assertArrayEquals(
            byteArrayOf(9, 9, 9),
            fileStore.readCommittedBytes("server-a", "account-1", first.relativePath)
        )
        assertEquals(3L, first.file.length())
        val accountDir = fileStore.accountDirectory("server-a", "account-1")
        val itemDir = OfflineStoragePaths.itemDirectory(accountDir, "item-1")
        assertEquals(0, itemDir.listFiles().orEmpty().count { it.name.startsWith(".staging-") })
    }

    @Test
    fun `staging is not readable until committed`() = runTest {
        val staged = fileStore.createStaging(
            serverKey = "server-a",
            accountId = "account-1",
            itemId = "item-1",
            downloadId = "download-1",
            container = "mkv"
        )
        staged.stagingFile.writeBytes(byteArrayOf(4, 5, 6))

        assertEquals(
            null,
            fileStore.readCommittedBytes("server-a", "account-1", staged.relativePath)
        )

        val committed = fileStore.commitStaging(staged)
        assertArrayEquals(
            byteArrayOf(4, 5, 6),
            fileStore.readCommittedBytes("server-a", "account-1", committed.relativePath)
        )
        assertFalse(staged.stagingFile.exists())
    }

    @Test
    fun `traversal and escaped paths are rejected without deleting outside files`() = runTest {
        val outside = File(root.canonicalFile.parentFile, "outside-${System.nanoTime()}.txt")
        outside.writeText("keep")
        try {
            val accountDir = fileStore.accountDirectory("server-a", "account-1")
            val rejected = runCatching {
                OfflineStoragePaths.resolveRelativePath(accountDir, "../${outside.name}")
            }
            assertTrue(rejected.isFailure)
            assertFalse(fileStore.deleteCommitted("server-a", "account-1", "../${outside.name}"))
            assertTrue(outside.exists())

            val staged = fileStore.createStaging(
                serverKey = "server-a",
                accountId = "account-1",
                itemId = "item-1",
                downloadId = "download-1",
                container = "mp4"
            )
            val tampered = staged.copy(stagingFile = outside)
            assertTrue(runCatching { fileStore.commitStaging(tampered) }.isFailure)
            assertTrue(outside.exists())
            fileStore.abortStaging(tampered)
            assertTrue(outside.exists())
            fileStore.abortStaging(staged)
        } finally {
            outside.delete()
        }
    }

    @Test
    fun `delete is verified and staging cleanup honors age`() = runTest {
        val committed = fileStore.writeAtomically(
            serverKey = "server-a",
            accountId = "account-1",
            itemId = "item-1",
            downloadId = "download-1",
            container = "mp4"
        ) { staging -> staging.writeBytes(byteArrayOf(1)) }

        assertTrue(fileStore.deleteCommitted("server-a", "account-1", committed.relativePath))
        assertFalse(committed.file.exists())
        assertTrue(fileStore.deleteCommitted("server-a", "account-1", committed.relativePath))

        val old = fileStore.createStaging(
            serverKey = "server-a",
            accountId = "account-1",
            itemId = "item-2",
            downloadId = "download-2",
            container = "mp4"
        )
        val fresh = fileStore.createStaging(
            serverKey = "server-a",
            accountId = "account-1",
            itemId = "item-2",
            downloadId = "download-3",
            container = "mp4"
        )
        old.stagingFile.setLastModified(now - 10_000L)
        fresh.stagingFile.setLastModified(now)

        assertEquals(
            1,
            fileStore.cleanupStaging("server-a", "account-1", maxAgeMillis = 5_000L)
        )
        assertFalse(old.stagingFile.exists())
        assertTrue(fresh.stagingFile.exists())
        assertEquals(1, fileStore.cleanupStaging("server-a", "account-1", maxAgeMillis = null))
        assertFalse(fresh.stagingFile.exists())
        assertNotNull(fileStore.accountDirectory("server-a", "account-1"))
    }
}
