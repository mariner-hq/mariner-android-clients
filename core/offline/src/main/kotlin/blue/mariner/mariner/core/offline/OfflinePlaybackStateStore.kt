package blue.mariner.mariner.core.offline

import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class PlaybackCommit(val state: OfflinePlaybackStateEntity, val needsWork: Boolean)

/** Validation, storage and cleanup of local offline playback resume state. */
internal class OfflinePlaybackStateStore(
    private val database: OfflineDatabase,
    private val fileStore: OfflineFileStore,
    private val mutation: Mutex,
    private val ioDispatcher: CoroutineDispatcher,
    private val clock: () -> Long
) {
    private val downloads = database.downloads()
    private val playbackStates = database.playbackState()
    private val purgeRequests = database.purgeRequests()
    val history = database.playbackHistory()

    suspend fun <T> transaction(block: suspend () -> T): T = withContext(ioDispatcher) {
        mutation.withLock { database.withTransaction(block) }
    }

    suspend fun usable(serverKey: String, accountId: String, itemId: String): Boolean {
        if (purgeRequests.find(serverKey, accountId) != null) return false
        val row = downloads.find(serverKey, accountId, itemId) ?: return false
        if (row.localState != DownloadLocalState.READY ||
            row.deletionRequestedAt != null ||
            row.relativePath.isBlank() ||
            row.expiresAt?.let { it <= clock() } == true
        ) {
            return false
        }
        val file =
            fileStore.resolveCommittedFile(serverKey, accountId, row.relativePath) ?: return false
        return row.finalSizeBytes <= 0 || file.length() == row.finalSizeBytes
    }

    suspend fun save(
        serverKey: String,
        accountId: String,
        itemId: String,
        positionSeconds: Double,
        durationSeconds: Double?,
        completed: Boolean,
        writer: OfflinePlaybackWriter? = null,
        retainLocalOnConflict: Boolean = false,
        isCurrent: () -> Boolean = { true }
    ): PlaybackCommit? = transaction {
        if (!positionSeconds.isFinite() || positionSeconds < 0.0) return@transaction null
        if (durationSeconds != null &&
            (!durationSeconds.isFinite() || durationSeconds < 0.0)
        ) {
            return@transaction null
        }
        if (!usable(serverKey, accountId, itemId)) return@transaction null
        val current = history.find(serverKey, accountId, itemId)
            ?: OfflinePlaybackHistory(serverKey, accountId, itemId)
        val retired = writer != null && current.writer() != writer
        if (retired && (!retainLocalOnConflict || current.writer().copyId != writer?.copyId)) {
            return@transaction null
        }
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
        if (!isCurrent()) return@transaction null
        playbackStates.upsert(state)
        val next = if (retired) current else current.record(state)
        if (!retired) history.upsert(next)
        // Offline ticks replace one queued point. Wake again when a PUT is already
        // frozen or completion overtakes an ordinary point, never once per tick.
        val needsWork = next.queued != null &&
            (current.queued == null || (next.queued.completed && !current.queued.completed))
        PlaybackCommit(state, needsWork)
    }

    suspend fun read(
        serverKey: String,
        accountId: String,
        itemId: String
    ): OfflinePlaybackStateEntity? = withContext(ioDispatcher) {
        mutation.withLock {
            if (!usable(serverKey, accountId, itemId)) return@withLock null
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
