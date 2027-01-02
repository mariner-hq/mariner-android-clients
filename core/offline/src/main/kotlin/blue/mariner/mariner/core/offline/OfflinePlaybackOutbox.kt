package blue.mariner.mariner.core.offline

import java.util.UUID

/** Capture at playback start. A changed remote timeline or removed copy retires this writer. */
@ConsistentCopyVisibility
data class OfflinePlaybackWriter internal constructor(
    val serverKey: String,
    val accountId: String,
    val itemId: String,
    internal val lineage: String
) {
    // The initial UUID belongs to the copy and survives remote conflicts only.
    internal val copyId: String get() = lineage.substringBefore(':')
}

/** Frozen progress only. The account ID is the expected authenticated viewer. */
@ConsistentCopyVisibility
data class OfflinePlaybackProgress internal constructor(
    val writer: OfflinePlaybackWriter,
    val mutationId: String,
    val baseRevision: Long,
    val positionSeconds: Double,
    val durationSeconds: Double
)

enum class OfflineProgressResult { APPLIED, DUPLICATE, BELOW_FLOOR, CONFLICT }

/** Callers verify session, viewer, protocol and item before passing in server results. */
class OfflinePlaybackOutbox internal constructor(private val store: OfflinePlaybackStateStore) {
    private val history = store.history

    suspend fun open(serverKey: String, accountId: String, itemId: String): OfflinePlaybackWriter? =
        store.transaction {
            if (!store.usable(serverKey, accountId, itemId)) return@transaction null
            val current = history.find(serverKey, accountId, itemId)
                ?: OfflinePlaybackHistory(serverKey, accountId, itemId).also { history.upsert(it) }
            current.writer()
        }

    suspend fun save(
        writer: OfflinePlaybackWriter,
        positionSeconds: Double,
        durationSeconds: Double?,
        completed: Boolean = false
    ): OfflinePlaybackStateEntity? = store.save(
        writer.serverKey,
        writer.accountId,
        writer.itemId,
        positionSeconds,
        durationSeconds,
        completed,
        writer
    )?.state

    /** A conflict retires uploads, while that same copy may still record its local resume. */
    suspend fun saveFromPlayer(
        writer: OfflinePlaybackWriter,
        positionSeconds: Double,
        durationSeconds: Double?,
        completed: Boolean,
        completionEvaluated: Boolean = false,
        isCurrent: () -> Boolean,
        schedule: () -> Unit
    ): Boolean {
        val commit = store.save(
            writer.serverKey,
            writer.accountId,
            writer.itemId,
            positionSeconds,
            durationSeconds,
            completed,
            writer,
            retainLocalOnConflict = true,
            completionEvaluated = completionEvaluated,
            isCurrent = isCurrent
        ) ?: return false
        if (commit.needsWork && isCurrent()) schedule()
        return true
    }

    suspend fun pending(serverKey: String, accountId: String): List<OfflinePlaybackWriter> =
        store.transaction {
            history.pending(serverKey, accountId)
                .filter { store.usable(serverKey, accountId, it.itemId) }
                .map { it.writer() }
        }

    /**
     * Seed before playback or discover before sending. Unknown can match only revision zero.
     * A GET cannot resolve a potentially committed request. Retry that exact request instead.
     * A changed timeline returns a new writer for future playback, never for a running player.
     */
    suspend fun discover(
        writer: OfflinePlaybackWriter,
        revision: Long,
        completed: Boolean,
        isCurrent: () -> Boolean = { true }
    ): OfflinePlaybackWriter? = store.transaction {
        val current = current(writer) ?: return@transaction null
        if (!isCurrent()) return@transaction null
        val base = current.revision ?: 0L
        if (revision < base || current.sending != null || (revision == 0L && completed)) {
            return@transaction null
        }
        val next = if (revision != base || completed != current.remoteCompleted) {
            current.retire(revision, completed)
        } else {
            current.copy(revision = revision)
        }
        history.upsert(next)
        next.writer()
    }

    /** Null for unknown baselines, retired writers and empty queues. */
    suspend fun freeze(writer: OfflinePlaybackWriter): OfflinePlaybackProgress? =
        store.transaction {
            val current = current(writer) ?: return@transaction null
            if (current.revision == null || current.remoteCompleted) return@transaction null
            if (current.sending != null) return@transaction current.progress()
            val queued = current.queued ?: return@transaction null
            val next = current.copy(sending = queued, queued = null)
            history.upsert(next)
            next.progress()
        }

    /** Only the matching receipt can advance the queued sample to our own next revision. */
    suspend fun acknowledge(
        progress: OfflinePlaybackProgress,
        result: OfflineProgressResult,
        revision: Long,
        completed: Boolean,
        isCurrent: () -> Boolean = { true }
    ): Boolean = store.transaction {
        val current = current(progress.writer) ?: return@transaction false
        if (!isCurrent()) return@transaction false
        if (current.progress() != progress ||
            revision < progress.baseRevision
        ) {
            return@transaction false
        }
        val next = when (result) {
            OfflineProgressResult.CONFLICT -> current.retire(revision, completed)
            OfflineProgressResult.BELOW_FLOOR -> {
                if (revision != progress.baseRevision || completed) return@transaction false
                current.copy(sending = null)
            }
            OfflineProgressResult.APPLIED, OfflineProgressResult.DUPLICATE -> {
                if (revision - progress.baseRevision != 1L) return@transaction false
                if (current.queued == null) store.reconcileCompletion(progress, completed)
                current.copy(
                    sending = null,
                    queued = current.queued.takeUnless { completed },
                    revision = revision,
                    remoteCompleted = completed
                )
            }
        }
        history.upsert(next)
        true
    }

    private suspend fun current(writer: OfflinePlaybackWriter): OfflinePlaybackHistory? =
        with(writer) {
            if (!store.usable(serverKey, accountId, itemId)) return null
            history.find(serverKey, accountId, itemId)?.takeIf { it.writer() == writer }
        }

    private fun OfflinePlaybackHistory.retire(revision: Long, completed: Boolean) = copy(
        lineage = "${writer().copyId}:${UUID.randomUUID()}",
        revision = revision,
        remoteCompleted = completed,
        queued = null,
        sending = null
    )

    private fun OfflinePlaybackHistory.progress(): OfflinePlaybackProgress? {
        val point = sending ?: return null
        return OfflinePlaybackProgress(
            writer(),
            point.id,
            revision ?: return null,
            point.position,
            point.duration
        )
    }
}
