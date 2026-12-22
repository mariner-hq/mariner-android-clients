package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Request body for `POST /api/v1/browse` and `POST /api/v1/browse/favorites`. */
@Serializable
data class BrowseRequest(
    val scope: BrowseScope,
    val sorts: List<String>? = null,
    @SerialName("cursor")
    val cursor: String? = null,
    @SerialName("offset")
    val offset: Long? = null,
    @SerialName("limit")
    val limit: Long? = null,
    val filter: JsonElement? = null
)
