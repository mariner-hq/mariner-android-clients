package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Request body for `POST /api/v1/browse`. */
@Serializable
data class BrowseRequest(
    val scope: BrowseScope,
    val sorts: List<String>? = null,
    @SerialName("cursor")
    val cursor: String? = null,
    @SerialName("offset")
    val offset: Long? = null,
    @SerialName("limit")
    val limit: Long? = null
)
