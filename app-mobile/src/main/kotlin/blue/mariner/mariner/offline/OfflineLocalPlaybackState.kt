package blue.mariner.mariner.offline

import blue.mariner.mariner.core.offline.OfflinePlaybackStateEntity

/** App-facing local resume state for one verified account-scoped offline copy. */
data class OfflineLocalPlaybackState(
    val itemId: String,
    val positionSeconds: Double,
    val durationSeconds: Double?,
    val completed: Boolean,
    val updatedAt: Long
)

internal fun OfflinePlaybackStateEntity.toLocalPlaybackState(): OfflineLocalPlaybackState =
    OfflineLocalPlaybackState(
        itemId = itemId,
        positionSeconds = positionSeconds,
        durationSeconds = durationSeconds,
        completed = completed,
        updatedAt = updatedAt
    )
