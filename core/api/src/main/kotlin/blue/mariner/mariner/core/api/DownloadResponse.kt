package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One download record with its artifact metadata and live preparation state.
 *
 * Verified server values:
 * - `status`: `queued`, `waiting`, `preparing`, `ready`, `failed`, `cancelled`
 * - `delivered_mode`: `sdr`, `sdr_tone_mapped`, `hdr10`, `hlg`, `sdr10`
 * - `waiting_reason`: `playback_active` when parked behind playback
 *
 * `expires_at == null` means the copy never expires (`downloads.ttl_seconds = 0`).
 * `hdr` and `delivered_mode` default for pre-0.4.0 payloads that predate the
 * HDR fields (`delivered_mode` matches the server migration default `sdr`).
 */
@Serializable
data class DownloadResponse(
    @SerialName("id")
    val id: String,
    @SerialName("user_id")
    val userId: String,
    @SerialName("media_item_id")
    val mediaItemId: String,
    @SerialName("title")
    val title: String,
    @SerialName("device_label")
    val deviceLabel: String? = null,
    @SerialName("status")
    val status: String,
    @SerialName("job_id")
    val jobId: String? = null,
    @SerialName("progress")
    val progress: DownloadProgressResponse? = null,
    @SerialName("waiting_reason")
    val waitingReason: String? = null,
    @SerialName("tier_name")
    val tierName: String,
    @SerialName("container")
    val container: String,
    @SerialName("video_codec")
    val videoCodec: String,
    @SerialName("audio_codec")
    val audioCodec: String,
    @SerialName("subtitle_track_id")
    val subtitleTrackId: String? = null,
    @SerialName("hdr")
    val hdr: Boolean = false,
    @SerialName("delivered_mode")
    val deliveredMode: String = "sdr",
    @SerialName("file_size")
    val fileSize: Long? = null,
    @SerialName("estimated_bytes")
    val estimatedBytes: Long,
    @SerialName("created_at")
    val createdAt: Long,
    @SerialName("ready_at")
    val readyAt: Long? = null,
    @SerialName("expires_at")
    val expiresAt: Long? = null,
    @SerialName("error")
    val error: String? = null
)
