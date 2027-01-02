package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Unavailable items have no snapshot. Only an explicit null state means no history. */
@Serializable
data class PlaybackSnapshotItem(
    @SerialName("media_item_id") val mediaItemId: String,
    val snapshot: PlaybackSyncResponse?
)
