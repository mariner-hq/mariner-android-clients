package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A viewer-owned collection with its item count and optional probe result. */
@Serializable
data class CollectionResponse(
    @SerialName("id")
    val id: String,
    @SerialName("name")
    val name: String,
    @SerialName("item_count")
    val itemCount: Long,
    @SerialName("contains_target")
    val containsTarget: Boolean? = null,
    @SerialName("created_at")
    val createdAt: Long,
    @SerialName("updated_at")
    val updatedAt: Long
)
