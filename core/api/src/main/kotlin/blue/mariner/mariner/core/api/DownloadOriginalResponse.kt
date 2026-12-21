package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The source file offered by the download dialog. */
@Serializable
data class DownloadOriginalResponse(
    @SerialName("filename")
    val filename: String,
    @SerialName("size_bytes")
    val sizeBytes: Long,
    @SerialName("content_type")
    val contentType: String,
    @SerialName("container")
    val container: String? = null,
    @SerialName("video_codec")
    val videoCodec: String? = null,
    @SerialName("audio_codec")
    val audioCodec: String? = null,
    @SerialName("duration_seconds")
    val durationSeconds: Double? = null
)
