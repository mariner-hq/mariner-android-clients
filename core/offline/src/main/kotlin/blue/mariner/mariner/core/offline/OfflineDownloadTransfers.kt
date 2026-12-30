package blue.mariner.mariner.core.offline

import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A retry can reuse both the download id and final path. Only the current staging
 * instance may change progress, commit, publish or roll back its own transfer. */
internal class OfflineDownloadTransfers(
    private val database: OfflineDatabase,
    private val fileStore: OfflineFileStore,
    private val mutation: Mutex,
    private val ioDispatcher: CoroutineDispatcher,
    private val clock: () -> Long
) {
    private val downloads = database.downloads()
    private val purgeRequests = database.purgeRequests()
    private val playbackStates = database.playbackState()
    private data class Item(val serverKey: String, val accountId: String, val itemId: String)

    private class Attempt(val staged: OfflineStagedDownload, val worker: Boolean)

    private val active = mutableMapOf<Item, Attempt>()
    private val OfflineStagedDownload.item get() = Item(serverKey, accountId, itemId)

    // Called under the repository mutation lock. Only running workers survive
    // restore; abandoned manual staging still follows normal recovery rules.
    fun runningLocked(serverKey: String, accountId: String): List<OfflineStagedDownload> =
        active.values.filter {
            it.worker && it.staged.serverKey == serverKey && it.staged.accountId == accountId
        }.map { it.staged }

    // A row recreated after deletion or purge may reuse every external id.
    fun invalidateLocked(row: OfflineDownloadEntity) {
        active.remove(Item(row.serverKey, row.accountId, row.itemId))
    }

    private suspend fun eligible(item: Item, downloadId: String): OfflineDownloadEntity? {
        if (purgeRequests.find(item.serverKey, item.accountId) != null) return null
        val row = downloads.find(item.serverKey, item.accountId, item.itemId) ?: return null
        return row.takeIf {
            it.downloadId == downloadId &&
                it.deletionRequestedAt == null &&
                it.localState != DownloadLocalState.DELETING &&
                it.localState != DownloadLocalState.EXPIRED &&
                it.serverStatus != DownloadServerStatus.CANCELLED &&
                it.serverStatus != DownloadServerStatus.FAILED
        }
    }

    private suspend fun downloading(staged: OfflineStagedDownload): OfflineDownloadEntity? {
        if (active[staged.item]?.staged !== staged) return null
        return eligible(staged.item, staged.downloadId)?.takeIf {
            it.isTransferring()
        }
    }

    // Metadata refresh can requeue the same READY rendition with WorkManager KEEP.
    private fun OfflineDownloadEntity.isTransferring() =
        localState == DownloadLocalState.DOWNLOADING ||
            (localState == DownloadLocalState.QUEUED && serverStatus == DownloadServerStatus.READY)

    suspend fun begin(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String,
        container: String,
        worker: Boolean = false
    ): OfflineStagedDownload? = withContext(ioDispatcher) {
        mutation.withLock {
            val item = Item(serverKey, accountId, itemId)
            val row = eligible(item, downloadId) ?: return@withLock null
            if (row.isOriginal &&
                row.localState == DownloadLocalState.FAILED &&
                row.error == OfflineDownloadErrorCodes.CANCELLED
            ) {
                return@withLock null
            }
            if (row.localState == DownloadLocalState.READY && row.relativePath.isNotBlank()) {
                return@withLock null
            }
            val effectiveContainer = container.ifBlank { row.container }
            val staged = fileStore.createStaging(
                serverKey = serverKey,
                accountId = accountId,
                itemId = itemId,
                downloadId = downloadId,
                container = effectiveContainer
            )
            val updated = row.copy(
                localState = DownloadLocalState.DOWNLOADING,
                state = DownloadLocalState.DOWNLOADING.wire,
                error = "",
                deletionRequestedAt = null,
                updatedAt = clock()
            )
            try {
                downloads.upsert(updated)
            } catch (error: Exception) {
                fileStore.abortStaging(staged)
                throw error
            }
            OfflineStagedDownload(
                serverKey = serverKey,
                accountId = accountId,
                itemId = itemId,
                downloadId = downloadId,
                container = effectiveContainer,
                stagedFile = staged,
                row = updated
            ).also { active[item] = Attempt(it, worker) }
        }
    }

    suspend fun progress(staged: OfflineStagedDownload, progress: DownloadTransferProgress) =
        withContext(ioDispatcher) {
            mutation.withLock {
                val row = downloading(staged) ?: return@withLock false
                downloads.updateProgress(
                    row.serverKey,
                    row.accountId,
                    row.itemId,
                    progress.doneBytes,
                    progress.totalBytes,
                    progress.percent,
                    progress.rateBytesPerSecond,
                    "bytes",
                    clock()
                ) > 0
            }
        }

    suspend fun commit(staged: OfflineStagedDownload): CommittedDownloadFile? =
        withContext(ioDispatcher) {
            mutation.withLock {
                val row = downloading(staged)
                if (row == null) {
                    fileStore.abortStaging(staged.stagedFile)
                    return@withLock null
                }
                // Record the destination before rename so purge or crash recovery can
                // clean it even if publication never runs. Readers require READY.
                downloads.upsert(row.copy(relativePath = staged.stagedFile.relativePath))
                try {
                    fileStore.commitStaging(staged.stagedFile)
                } catch (error: Exception) {
                    fileStore.abortStaging(staged.stagedFile)
                    throw error
                }
            }
        }

    suspend fun publish(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String,
        relativePath: String,
        finalSizeBytes: Long,
        worker: OfflineStagedDownload? = null
    ): OfflineDownloadEntity? = withContext(ioDispatcher) {
        mutation.withLock {
            val item = Item(serverKey, accountId, itemId)
            val attempt = active[item] ?: return@withLock null
            val staged = attempt.staged
            if (attempt.worker != (worker != null)) return@withLock null
            if (worker != null && staged !== worker) return@withLock null
            if (staged.downloadId != downloadId || staged.stagedFile.relativePath != relativePath) {
                return@withLock null
            }
            val row = downloading(staged) ?: return@withLock null
            if (row.relativePath != relativePath) return@withLock null
            val file = fileStore.resolveCommittedFile(serverKey, accountId, relativePath)
            if (file == null ||
                file.length() != finalSizeBytes ||
                (row.finalSizeBytes > 0 && row.finalSizeBytes != finalSizeBytes)
            ) {
                fileStore.deleteCommitted(serverKey, accountId, relativePath)
                return@withLock null
            }
            val now = clock()
            val updated = row.copy(
                localState = DownloadLocalState.READY,
                state = DownloadLocalState.READY.wire,
                serverStatus = DownloadServerStatus.READY,
                relativePath = relativePath,
                finalSizeBytes = finalSizeBytes,
                sizeBytes = finalSizeBytes,
                filePath = "",
                error = "",
                progressDone = finalSizeBytes,
                progressTotal = finalSizeBytes,
                progressPercent = 100.0,
                progressRate = null,
                progressUnit = "bytes",
                readyAt = row.readyAt ?: now,
                deletionRequestedAt = null,
                updatedAt = now
            )
            downloads.upsert(updated)
            if (worker == null) active.remove(item)
            updated
        }
    }

    suspend fun finish(staged: OfflineStagedDownload, errorCode: String?): Boolean =
        withContext(ioDispatcher) {
            mutation.withLock {
                fileStore.abortStaging(staged.stagedFile)
                if (active[staged.item]?.staged !== staged) return@withLock false
                active.remove(staged.item)
                val row = eligible(staged.item, staged.downloadId) ?: return@withLock false
                if (!row.isTransferring() && row.localState != DownloadLocalState.READY) {
                    return@withLock false
                }
                if (errorCode != null) failLocked(row, errorCode)
                true
            }
        }

    suspend fun fail(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String,
        errorCode: String
    ): OfflineDownloadEntity? = withContext(ioDispatcher) {
        mutation.withLock {
            val item = Item(serverKey, accountId, itemId)
            val row = eligible(item, downloadId) ?: return@withLock null
            if (row.localState == DownloadLocalState.READY) return@withLock null
            active.remove(item)
            failLocked(row, errorCode)
        }
    }

    private suspend fun failLocked(
        row: OfflineDownloadEntity,
        errorCode: String
    ): OfflineDownloadEntity {
        val deleted = fileStore.deleteCommitted(row.serverKey, row.accountId, row.relativePath)
        val updated = row.copy(
            localState = DownloadLocalState.FAILED,
            state = DownloadLocalState.FAILED.wire,
            relativePath = if (deleted) "" else row.relativePath,
            finalSizeBytes = 0,
            sizeBytes = 0,
            filePath = "",
            error = errorCode,
            updatedAt = clock()
        )
        database.withTransaction {
            downloads.upsert(updated)
            playbackStates.delete(row.serverKey, row.accountId, row.itemId)
        }
        return updated
    }
}
