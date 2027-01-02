package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One probed audio stream exposed over the API. */
@Serializable
data class AudioTrackResponse(
    @SerialName("track_index")
    val trackIndex: Long,
    @SerialName("codec")
    val codec: String? = null,
    @SerialName("language")
    val language: String? = null,
    @SerialName("channels")
    val channels: Long? = null,
    val title: String? = null,
    @SerialName("is_default")
    val isDefault: Boolean = false,
    val commentary: Boolean = false,
    @SerialName("visual_impaired")
    val visualImpaired: Boolean = false
)
