package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The probed container, codec and display metadata for one media item. */
@Serializable
data class TechnicalSummaryResponse(
    @SerialName("container")
    val container: String? = null,
    @SerialName("video_codec")
    val videoCodec: String? = null,
    @SerialName("video_profile")
    val videoProfile: String? = null,
    @SerialName("video_pix_fmt")
    val videoPixFmt: String? = null,
    @SerialName("color_transfer")
    val colorTransfer: String? = null,
    @SerialName("color_primaries")
    val colorPrimaries: String? = null,
    @SerialName("color_space")
    val colorSpace: String? = null,
    @SerialName("color_range")
    val colorRange: String? = null,
    @SerialName("mastering_display")
    val masteringDisplay: String? = null,
    @SerialName("max_content_light_level")
    val maxContentLightLevel: Long? = null,
    @SerialName("max_frame_average_light_level")
    val maxFrameAverageLightLevel: Long? = null,
    @SerialName("dolby_vision_profile")
    val dolbyVisionProfile: Long? = null,
    @SerialName("dolby_vision_level")
    val dolbyVisionLevel: Long? = null,
    @SerialName("audio_codec")
    val audioCodec: String? = null,
    @SerialName("audio_channels")
    val audioChannels: Long? = null,
    @SerialName("audio_sample_rate")
    val audioSampleRate: Long? = null,
    @SerialName("resolution_width")
    val resolutionWidth: Long? = null,
    @SerialName("resolution_height")
    val resolutionHeight: Long? = null,
    @SerialName("video_frame_rate")
    val videoFrameRate: Double? = null,
    @SerialName("duration_seconds")
    val durationSeconds: Double? = null,
    @SerialName("created_at")
    val createdAt: Long,
    @SerialName("updated_at")
    val updatedAt: Long
)
