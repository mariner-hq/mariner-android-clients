package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Download options for one media item: source file, quality ladder and codecs.
 *
 * `hdr_available` defaults to `false` for pre-0.4.0 payloads that predate the
 * HDR capability field.
 */
@Serializable
data class DownloadOptionsResponse(
    @SerialName("tiers")
    val tiers: List<DownloadTierResponse> = emptyList(),
    @SerialName("original")
    val original: DownloadOriginalResponse? = null,
    @SerialName("codecs")
    val codecs: List<DownloadCodecResponse> = emptyList(),
    @SerialName("hdr_available")
    val hdrAvailable: Boolean = false
)
