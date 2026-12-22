package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Request body for `POST /api/v1/parties`. */
@Serializable
data class CreatePartyRequest(
    @SerialName("item_id")
    val itemId: String
)
