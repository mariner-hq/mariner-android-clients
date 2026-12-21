package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A library the signed-in viewer can access. */
@Serializable
data class MediaLibrary(
    val id: String,
    val name: String,
    val type: String,
    @SerialName("item_count")
    val itemCount: Int = 0
)
