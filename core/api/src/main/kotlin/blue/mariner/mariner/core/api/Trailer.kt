package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A trailer or video link attached to an item, show or season. */
@Serializable
data class Trailer(
    @SerialName("name")
    val name: String? = null,
    @SerialName("url")
    val url: String? = null,
    @SerialName("site")
    val site: String? = null,
    @SerialName("kind")
    val kind: String? = null,
    @SerialName("is_official")
    val isOfficial: Boolean = false
)
