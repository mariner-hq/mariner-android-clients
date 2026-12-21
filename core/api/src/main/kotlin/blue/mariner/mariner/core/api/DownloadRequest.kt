package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Request body for `POST /api/v1/items/{id}/download`.
 *
 * Omitted fields use the server defaults: tier `720p`, codec `H.264`, no
 * subtitle burn-in and SDR output (`hdr = false`).
 */
@Serializable
data class DownloadRequest(
    @SerialName("tier")
    val tier: String? = null,
    @SerialName("video_codec")
    val videoCodec: String? = null,
    @SerialName("subtitle_track_id")
    val subtitleTrackId: String? = null,
    @SerialName("hdr")
    val hdr: Boolean = false
)
