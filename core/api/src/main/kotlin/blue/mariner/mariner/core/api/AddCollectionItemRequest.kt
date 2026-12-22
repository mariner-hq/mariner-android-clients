package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Request body for adding a collection member. Exactly one of
 * [mediaItemId] or [showId] is required by the server.
 */
@Serializable
data class AddCollectionItemRequest(
    @SerialName("media_item_id")
    val mediaItemId: String? = null,
    @SerialName("show_id")
    val showId: String? = null
)
