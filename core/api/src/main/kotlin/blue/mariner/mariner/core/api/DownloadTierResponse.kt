package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One selectable download quality tier. */
@Serializable
data class DownloadTierResponse(
    @SerialName("name")
    val name: String,
    @SerialName("width")
    val width: Long,
    @SerialName("height")
    val height: Long,
    @SerialName("video_bitrate_kbps")
    val videoBitrateKbps: Long
)
