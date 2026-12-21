package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One encodable video codec offered for a prepared download. */
@Serializable
data class DownloadCodecResponse(
    @SerialName("video_codec")
    val videoCodec: String,
    @SerialName("container")
    val container: String,
    @SerialName("label")
    val label: String,
    @SerialName("hardware")
    val hardware: Boolean
)
