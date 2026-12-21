package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Request body for provider subtitle preview and download.
 *
 * The server requires `provider` and `provider_file_id`; the remaining fields
 * are provenance hints and default to unset/false.
 */
@Serializable
data class SubtitleDownloadRequest(
    @SerialName("provider")
    val provider: String,
    @SerialName("provider_file_id")
    val providerFileId: String,
    @SerialName("language")
    val language: String? = null,
    @SerialName("title")
    val title: String? = null,
    @SerialName("release_name")
    val releaseName: String? = null,
    @SerialName("forced")
    val forced: Boolean = false,
    @SerialName("hearing_impaired")
    val hearingImpaired: Boolean = false
)
