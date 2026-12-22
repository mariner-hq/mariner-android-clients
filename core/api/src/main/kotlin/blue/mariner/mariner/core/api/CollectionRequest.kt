package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Request body for creating or renaming a collection. */
@Serializable
data class CollectionRequest(
    @SerialName("name")
    val name: String
)
