package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One probed embedded subtitle stream exposed over the API. */
@Serializable
data class SubtitleTrackResponse(
    @SerialName("track_index")
    val trackIndex: Long,
    @SerialName("format")
    val format: String,
    @SerialName("language")
    val language: String? = null,
    @SerialName("title")
    val title: String? = null,
    @SerialName("forced")
    val forced: Boolean,
    @SerialName("is_default")
    val isDefault: Boolean,
    @SerialName("hearing_impaired")
    val hearingImpaired: Boolean
)
