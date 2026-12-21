package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One provider subtitle search result returned by the server. */
@Serializable
data class SubtitleCandidateResponse(
    @SerialName("provider")
    val provider: String,
    @SerialName("provider_file_id")
    val providerFileId: String,
    @SerialName("language")
    val language: String? = null,
    @SerialName("format")
    val format: String? = null,
    @SerialName("title")
    val title: String? = null,
    @SerialName("release_name")
    val releaseName: String? = null,
    @SerialName("hearing_impaired")
    val hearingImpaired: Boolean,
    @SerialName("forced")
    val forced: Boolean,
    @SerialName("downloads")
    val downloads: Long? = null,
    @SerialName("fps")
    val fps: Double? = null,
    @SerialName("uploader")
    val uploader: String? = null,
    @SerialName("year")
    val year: Long? = null
)
