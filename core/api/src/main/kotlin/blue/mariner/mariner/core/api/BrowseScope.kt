package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The universe a browse request lists. */
@Serializable
data class BrowseScope(
    val kind: String,
    @SerialName("id")
    val id: String? = null
)
