package blue.mariner.mariner.core.offline

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Verified local-copy lookups and atomic committed reads. */
internal class OfflineDownloadReader(
    database: OfflineDatabase,
    private val fileStore: OfflineFileStore,
    private val mutation: Mutex,
    private val ioDispatcher: CoroutineDispatcher
) {
    private val downloads = database.downloads()
    private val purgeRequests = database.purgeRequests()
    private val playbackStates = database.playbackState()

    suspend fun lookupLocalCopy(
        serverKey: String,
        accountId: String,
        itemId: String
    ): OfflineLocalCopy? = withContext(ioDispatcher) {
        mutation.withLock {
            if (purgeRequests.find(serverKey, accountId) != null) return@withLock null
            val row = downloads.find(serverKey, accountId, itemId) ?: return@withLock null
            localCopyLocked(row)
        }
    }

    suspend fun lookupLocalCopyByDownloadId(
        serverKey: String,
        accountId: String,
        downloadId: String
    ): OfflineLocalCopy? = withContext(ioDispatcher) {
        mutation.withLock {
            if (purgeRequests.find(serverKey, accountId) != null) return@withLock null
            val row = downloads.findByDownloadId(serverKey, accountId, downloadId)
                ?: return@withLock null
            localCopyLocked(row)
        }
    }

    suspend fun readLocalBytes(serverKey: String, accountId: String, itemId: String): ByteArray? =
        withContext(ioDispatcher) {
            mutation.withLock {
                if (purgeRequests.find(serverKey, accountId) != null) return@withLock null
                val row = downloads.find(serverKey, accountId, itemId) ?: return@withLock null
                if (!isLocallyReady(row)) return@withLock null
                val bytes = fileStore.readCommittedBytes(
                    serverKey,
                    accountId,
                    row.relativePath
                ) ?: return@withLock null
                if (row.finalSizeBytes > 0 && bytes.size.toLong() != row.finalSizeBytes) {
                    return@withLock null
                }
                bytes
            }
        }

    private suspend fun localCopyLocked(row: OfflineDownloadEntity): OfflineLocalCopy? {
        if (!isLocallyReady(row)) return null
        val file = fileStore.resolveCommittedFile(
            row.serverKey,
            row.accountId,
            row.relativePath
        ) ?: return null
        if (row.finalSizeBytes > 0 && file.length() != row.finalSizeBytes) return null
        return OfflineLocalCopy(
            serverKey = row.serverKey,
            accountId = row.accountId,
            itemId = row.itemId,
            downloadId = row.downloadId,
            relativePath = row.relativePath,
            file = file,
            sizeBytes = file.length(),
            expiresAt = row.expiresAt,
            resume = playbackStates.find(row.serverKey, row.accountId, row.itemId),
            isOriginal = row.isOriginal
        )
    }

    private fun isLocallyReady(row: OfflineDownloadEntity): Boolean =
        row.localState == DownloadLocalState.READY &&
            row.deletionRequestedAt == null &&
            row.relativePath.isNotBlank()
}
