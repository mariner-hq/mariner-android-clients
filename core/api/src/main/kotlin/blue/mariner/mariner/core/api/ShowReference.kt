package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The lightweight parent show embedded in a season detail response. */
@Serializable
data class ShowReference(
    @SerialName("id")
    val id: String,
    @SerialName("title")
    val title: String
)
