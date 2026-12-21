package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The viewer's saved resume state for one media item. */
@Serializable
data class PlaybackStateResponse(
    @SerialName("media_item_id")
    val mediaItemId: String,
    @SerialName("position_seconds")
    val positionSeconds: Double,
    @SerialName("duration_seconds")
    val durationSeconds: Double,
    @SerialName("completed")
    val completed: Boolean,
    @SerialName("updated_at")
    val updatedAt: Long
)
