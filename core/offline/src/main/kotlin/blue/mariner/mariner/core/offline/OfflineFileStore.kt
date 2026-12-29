package blue.mariner.mariner.core.offline

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One staged write that has not yet been atomically committed. */
data class StagedDownloadFile(
    val serverKey: String,
    val accountId: String,
    val itemId: String,
    val downloadId: String,
    val container: String,
    val relativePath: String,
    val stagingFile: File
)

/** One atomically committed local file inside its owning account root. */
data class CommittedDownloadFile(val relativePath: String, val sizeBytes: Long, val file: File)

/**
 * Account-scoped local file store. Staged bytes live beside the final file and
 * become visible only through an atomic rename inside the account directory.
 */
class OfflineFileStore(
    private val root: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val mutation = Mutex()

    suspend fun accountDirectory(serverKey: String, accountId: String): File =
        withContext(ioDispatcher) {
            ensureAccountDirectory(serverKey, accountId)
        }

    suspend fun createStaging(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String,
        container: String
    ): StagedDownloadFile = withContext(ioDispatcher) {
        mutation.withLock {
            val accountDir = ensureAccountDirectory(serverKey, accountId)
            val relativePath = OfflineStoragePaths.relativeDownloadPath(
                itemId,
                downloadId,
                container
            )
            val target = OfflineStoragePaths.resolveRelativePath(accountDir, relativePath)
            val itemDir = OfflineStoragePaths.itemDirectory(accountDir, itemId)
            require(target.parentFile == itemDir) {
                "Target path must stay inside the item directory"
            }
            ensureDirectory(itemDir, accountDir)
            val staging = File(itemDir, ".staging-${UUID.randomUUID()}.tmp").canonicalFile
            require(OfflineStoragePaths.isWithin(accountDir, staging)) {
                "Staging path escaped the account directory"
            }
            if (!staging.createNewFile()) {
                throw IOException("Could not create staging file")
            }
            StagedDownloadFile(
                serverKey = serverKey,
                accountId = accountId,
                itemId = itemId,
                downloadId = downloadId,
                container = container,
                relativePath = relativePath,
                stagingFile = staging
            )
        }
    }

    suspend fun commitStaging(staged: StagedDownloadFile): CommittedDownloadFile =
        withContext(ioDispatcher) {
            mutation.withLock {
                val accountDir = ensureAccountDirectory(staged.serverKey, staged.accountId)
                val expectedRelative = OfflineStoragePaths.relativeDownloadPath(
                    staged.itemId,
                    staged.downloadId,
                    staged.container
                )
                require(staged.relativePath == expectedRelative) {
                    "Staged relative path does not match its request"
                }
                val itemDir = OfflineStoragePaths.itemDirectory(accountDir, staged.itemId)
                val staging = staged.stagingFile.canonicalFile
                require(OfflineStoragePaths.isWithin(itemDir, staging)) {
                    "Staging file escaped the item directory"
                }
                require(staging.name.startsWith(STAGING_PREFIX)) {
                    "Staging file name is not a temporary file"
                }
                require(staging.exists() && staging.isFile) {
                    "Staging file is missing"
                }
                val target = OfflineStoragePaths.resolveRelativePath(accountDir, expectedRelative)
                require(target.parentFile == itemDir) {
                    "Target path must stay inside the item directory"
                }
                ensureDirectory(itemDir, accountDir)
                syncFile(staging)
                val size = staging.length()
                if (!staging.renameTo(target)) {
                    throw IOException("Could not atomically commit staged download")
                }
                CommittedDownloadFile(
                    relativePath = expectedRelative,
                    sizeBytes = size,
                    file = target
                )
            }
        }

    suspend fun writeAtomically(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String,
        container: String,
        write: suspend (File) -> Unit
    ): CommittedDownloadFile {
        val staged = createStaging(serverKey, accountId, itemId, downloadId, container)
        return try {
            write(staged.stagingFile)
            commitStaging(staged)
        } catch (cancellation: CancellationException) {
            abortStaging(staged)
            throw cancellation
        } catch (error: Exception) {
            abortStaging(staged)
            throw error
        }
    }

    suspend fun abortStaging(staged: StagedDownloadFile) {
        withContext(ioDispatcher) {
            mutation.withLock {
                val file = staged.stagingFile
                if (!file.exists()) return@withLock
                val accountDir = OfflineStoragePaths.accountDirectory(
                    root,
                    staged.serverKey,
                    staged.accountId
                )
                val itemDir = OfflineStoragePaths.itemDirectory(accountDir, staged.itemId)
                val canonical = file.canonicalFile
                if (
                    canonical.parentFile == itemDir &&
                    canonical.name.startsWith(STAGING_PREFIX) &&
                    OfflineStoragePaths.isWithin(accountDir, canonical)
                ) {
                    canonical.delete()
                }
            }
        }
    }

    suspend fun deleteCommitted(
        serverKey: String,
        accountId: String,
        relativePath: String
    ): Boolean {
        if (relativePath.isBlank()) return true
        return withContext(ioDispatcher) {
            mutation.withLock {
                val accountDir = OfflineStoragePaths.accountDirectory(root, serverKey, accountId)
                if (!accountDir.exists()) return@withLock true
                val file = try {
                    OfflineStoragePaths.resolveRelativePath(accountDir, relativePath)
                } catch (_: IllegalArgumentException) {
                    return@withLock false
                }
                if (!file.exists()) return@withLock true
                if (!file.isFile) return@withLock false
                val deleted = file.delete()
                if (deleted) {
                    removeEmptyParents(file.parentFile, accountDir)
                }
                deleted
            }
        }
    }

    suspend fun cleanupStaging(
        serverKey: String,
        accountId: String,
        maxAgeMillis: Long? = null
    ): Int = cleanupStaging(serverKey, accountId, maxAgeMillis, emptySet())

    internal suspend fun cleanupStaging(
        serverKey: String,
        accountId: String,
        maxAgeMillis: Long?,
        running: Set<File>
    ): Int = withContext(ioDispatcher) {
        mutation.withLock {
            val accountDir = OfflineStoragePaths.accountDirectory(root, serverKey, accountId)
            if (!accountDir.exists()) return@withLock 0
            val cutoff = maxAgeMillis?.let { clock() - it } ?: Long.MAX_VALUE
            var removed = 0
            val items = accountDir.listFiles() ?: return@withLock 0
            for (item in items) {
                if (!item.isDirectory) continue
                val itemCanonical = item.canonicalFile
                if (!OfflineStoragePaths.isWithin(accountDir, itemCanonical)) continue
                val files = itemCanonical.listFiles() ?: continue
                for (file in files) {
                    if (!file.name.startsWith(STAGING_PREFIX) || !file.isFile) continue
                    val canonical = file.canonicalFile
                    if (!OfflineStoragePaths.isWithin(accountDir, canonical)) continue
                    if (canonical in running) continue
                    if (maxAgeMillis != null && canonical.lastModified() > cutoff) continue
                    if (canonical.delete()) removed += 1
                }
            }
            removed
        }
    }

    suspend fun resolveCommittedFile(
        serverKey: String,
        accountId: String,
        relativePath: String
    ): File? = withContext(ioDispatcher) {
        val accountDir = OfflineStoragePaths.accountDirectory(root, serverKey, accountId)
        if (!accountDir.exists()) return@withContext null
        val file = try {
            OfflineStoragePaths.resolveRelativePath(accountDir, relativePath)
        } catch (_: IllegalArgumentException) {
            return@withContext null
        }
        if (!file.exists() || !file.isFile) return@withContext null
        if (!OfflineStoragePaths.isWithin(accountDir, file)) return@withContext null
        file
    }

    suspend fun readCommittedBytes(
        serverKey: String,
        accountId: String,
        relativePath: String
    ): ByteArray? {
        if (relativePath.isBlank()) return null
        return withContext(ioDispatcher) {
            mutation.withLock {
                val file = resolveCommittedFile(
                    serverKey,
                    accountId,
                    relativePath
                ) ?: return@withLock null
                try {
                    file.readBytes()
                } catch (_: IOException) {
                    null
                }
            }
        }
    }

    private fun ensureAccountDirectory(serverKey: String, accountId: String): File {
        ensureRoot()
        val accountDir = OfflineStoragePaths.accountDirectory(root, serverKey, accountId)
        if (!accountDir.exists()) {
            if (!accountDir.mkdirs() && !accountDir.isDirectory) {
                throw IOException("Could not create offline account directory")
            }
        }
        val canonical = accountDir.canonicalFile
        require(OfflineStoragePaths.isWithin(root.canonicalFile, canonical)) {
            "Account directory escaped the downloads root"
        }
        return canonical
    }

    private fun ensureDirectory(directory: File, parent: File) {
        if (!directory.exists()) {
            if (!directory.mkdirs() && !directory.isDirectory) {
                throw IOException("Could not create offline item directory")
            }
        }
        require(directory.isDirectory && OfflineStoragePaths.isWithin(parent, directory)) {
            "Offline directory escaped its account root"
        }
    }

    private fun ensureRoot() {
        if (!root.exists()) {
            if (!root.mkdirs() && !root.isDirectory) {
                throw IOException("Could not create offline storage root")
            }
        }
    }

    private fun syncFile(file: File) {
        FileOutputStream(file, true).use { stream ->
            stream.fd.sync()
        }
    }

    private fun removeEmptyParents(parent: File?, accountDir: File) {
        var current = parent
        while (current != null && current != accountDir) {
            val canonical = current.canonicalFile
            if (!OfflineStoragePaths.isWithin(accountDir, canonical)) return
            val children = canonical.listFiles()
            if (!children.isNullOrEmpty()) return
            if (!canonical.delete()) return
            current = canonical.parentFile
        }
    }

    private companion object {
        const val STAGING_PREFIX = ".staging-"
    }
}
