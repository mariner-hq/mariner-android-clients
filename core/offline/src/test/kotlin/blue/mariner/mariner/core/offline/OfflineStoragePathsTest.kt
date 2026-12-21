package blue.mariner.mariner.core.offline

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineStoragePathsTest {
    @Test
    fun `account directories are isolated by server and account`() {
        val root = Files.createTempDirectory("offline-root").toFile()
        try {
            val first = OfflineStoragePaths.accountDirectory(root, "https://a.example", "account-1")
            val second = OfflineStoragePaths.accountDirectory(
                root,
                "https://b.example",
                "account-1"
            )
            val third = OfflineStoragePaths.accountDirectory(root, "https://a.example", "account-2")

            assertNotEquals(first, second)
            assertNotEquals(first, third)
            assertTrue(first.name.startsWith("v2-"))
            assertTrue(OfflineStoragePaths.isWithin(root, first))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `item names are sanitized and cannot escape their account directory`() {
        val root = Files.createTempDirectory("offline-root").toFile()
        try {
            val account = OfflineStoragePaths.accountDirectory(
                root,
                "https://a.example",
                "account-1"
            )
            val traversal = OfflineStoragePaths.itemDirectory(account, "../../secret")
            val dotted = OfflineStoragePaths.itemDirectory(account, "..")
            val normal = OfflineStoragePaths.itemDirectory(account, "item-1")

            assertTrue(OfflineStoragePaths.isWithin(account, traversal))
            assertTrue(OfflineStoragePaths.isWithin(account, dotted))
            assertEquals("item-1", normal.name)
            assertFalse(traversal.canonicalPath.contains(".."))
            assertNotEquals(account.canonicalFile, traversal.canonicalFile)
            assertEquals("item", OfflineStoragePaths.safeComponent(".."))
            assertEquals("a_b", OfflineStoragePaths.safeComponent("a/b"))
            assertTrue(OfflineStoragePaths.storageName("../../../x").startsWith("id_"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `paths staying outside a root are rejected`() {
        val root = Files.createTempDirectory("offline-root").toFile()
        try {
            val sibling = File(root.canonicalFile.parentFile, "other-root")
            assertFalse(OfflineStoragePaths.isWithin(root, sibling))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `download paths derive safe file names and reject traversal`() {
        val root = Files.createTempDirectory("offline-root").toFile()
        try {
            val account = OfflineStoragePaths.accountDirectory(root, "server-a", "account-1")
            val relative = OfflineStoragePaths.relativeDownloadPath(
                itemId = "item-1",
                downloadId = "../../download id",
                container = "../../MP4?x"
            )

            assertTrue(relative.startsWith("item-1/media-"))
            assertTrue(relative.endsWith(".mp4x"))
            assertFalse(relative.contains(".."))
            val resolved = OfflineStoragePaths.resolveRelativePath(account, relative)
            assertTrue(OfflineStoragePaths.isWithin(account, resolved))

            for (bad in listOf("../escape", "a/../../b", "/abs", "a\\b", "", ".", "a/./b")) {
                val rejected = runCatching {
                    OfflineStoragePaths.resolveRelativePath(account, bad)
                }.isFailure
                assertTrue("expected rejection for '$bad'", rejected)
            }
            assertEquals("bin", OfflineStoragePaths.safeExtension("   "))
            assertEquals("mkv", OfflineStoragePaths.safeExtension(".MKV"))
            assertNotEquals(
                OfflineStoragePaths.hashedKey("server-a"),
                OfflineStoragePaths.hashedKey("server-b")
            )
        } finally {
            root.deleteRecursively()
        }
    }
}
