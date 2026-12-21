package blue.mariner.mariner.core.offline

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Validation, storage and cleanup of local offline playback resume state. */
internal class OfflinePlaybackStateStore(
    database: OfflineDatabase,
    private val fileStore: OfflineFileStore,
    private val mutation: Mutex,
    private val ioDispatcher: CoroutineDispatcher,
    private val clock: () -> Long
) {
    private val downloads = database.downloads()
    private val playbackStates = database.playbackState()
    private val purgeRequests = database.purgeRequests()

    suspend fun save(
        serverKey: String,
        accountId: String,
        itemId: String,
        positionSeconds: Double,
        durationSeconds: Double?,
        completed: Boolean
    ): OfflinePlaybackStateEntity? = withContext(ioDispatcher) {
        mutation.withLock {
            if (purgeRequests.find(serverKey, accountId) != null) return@withLock null
            if (!positionSeconds.isFinite() || positionSeconds < 0.0) return@withLock null
            if (durationSeconds != null &&
                (!durationSeconds.isFinite() || durationSeconds < 0.0)
            ) {
                return@withLock null
            }
            val row = downloads.find(serverKey, accountId, itemId) ?: return@withLock null
            if (row.localState != DownloadLocalState.READY ||
                row.deletionRequestedAt != null ||
                row.relativePath.isBlank()
            ) {
                return@withLock null
            }
            if (row.expiresAt?.let { it <= clock() } == true) return@withLock null
            val positiveDuration = durationSeconds?.takeIf { it > 0.0 }
            val clampedPosition = if (positiveDuration != null) {
                positionSeconds.coerceAtMost(positiveDuration)
            } else {
                positionSeconds
            }
            val computedCompleted = completed ||
                (
                    positiveDuration != null &&
                        clampedPosition >= positiveDuration * COMPLETION_THRESHOLD_FRACTION
                    )
            val state = OfflinePlaybackStateEntity(
                serverKey = serverKey,
                accountId = accountId,
                itemId = itemId,
                positionSeconds = clampedPosition,
                durationSeconds = positiveDuration,
                completed = computedCompleted,
                updatedAt = clock()
            )
            playbackStates.upsert(state)
            state
        }
    }

    suspend fun read(
        serverKey: String,
        accountId: String,
        itemId: String
    ): OfflinePlaybackStateEntity? = withContext(ioDispatcher) {
        mutation.withLock {
            if (purgeRequests.find(serverKey, accountId) != null) return@withLock null
            val row = downloads.find(serverKey, accountId, itemId) ?: return@withLock null
            if (row.localState != DownloadLocalState.READY ||
                row.deletionRequestedAt != null ||
                row.relativePath.isBlank()
            ) {
                return@withLock null
            }
            val now = clock()
            if (row.expiresAt?.let { it <= now } == true) return@withLock null
            val file = fileStore.resolveCommittedFile(
                serverKey,
                accountId,
                row.relativePath
            ) ?: return@withLock null
            if (row.finalSizeBytes > 0 && file.length() != row.finalSizeBytes) {
                return@withLock null
            }
            playbackStates.find(serverKey, accountId, itemId)
        }
    }

    suspend fun clear(serverKey: String, accountId: String, itemId: String): Boolean =
        withContext(ioDispatcher) {
            mutation.withLock {
                playbackStates.delete(serverKey, accountId, itemId) > 0
            }
        }

    suspend fun clearAccount(serverKey: String, accountId: String): Int =
        withContext(ioDispatcher) {
            mutation.withLock {
                playbackStates.clear(serverKey, accountId)
            }
        }

    companion object {
        const val COMPLETION_THRESHOLD_FRACTION: Double = 0.95
    }
}
