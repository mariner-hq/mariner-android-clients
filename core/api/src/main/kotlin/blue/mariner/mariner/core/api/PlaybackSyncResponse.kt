package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PlaybackSyncResponse(
    val version: Int,
    @SerialName("viewer_id") val viewerId: String,
    val revision: Long,
    val state: PlaybackStateResponse?,
    val outcome: String,
    @SerialName("transport_read_only") val transportReadOnly: Boolean,
    @SerialName("launch_id") val launchId: String? = null
)
