package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Probed technical data and the last probe verdict for one media item. */
@Serializable
data class TechnicalInfoResponse(
    @SerialName("summary")
    val summary: TechnicalSummaryResponse? = null,
    @SerialName("probe_state")
    val probeState: String,
    @SerialName("source_hdr")
    val sourceHdr: Boolean = false,
    @SerialName("high_bit_depth")
    val highBitDepth: Boolean = false,
    @SerialName("hdr_output_available")
    val hdrOutputAvailable: Boolean = false,
    @SerialName("hdr_output_codec")
    val hdrOutputCodec: String? = null,
    @SerialName("probe_error")
    val probeError: String? = null,
    @SerialName("probe_attempts")
    val probeAttempts: Long = 0,
    @SerialName("audio_tracks")
    val audioTracks: List<AudioTrackResponse> = emptyList(),
    @SerialName("subtitle_tracks")
    val subtitleTracks: List<SubtitleTrackResponse> = emptyList(),
    @SerialName("preferred_audio_index")
    val preferredAudioIndex: Long? = null,
    @SerialName("hls_audio_selection")
    val hlsAudioSelection: Boolean = false
)
