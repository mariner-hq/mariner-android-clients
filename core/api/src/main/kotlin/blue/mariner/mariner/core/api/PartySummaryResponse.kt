package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One row of the visible party list.
 *
 * `seat_count` counts connected seats only. Server-verified `state` values are
 * `lobby` and `live`.
 */
@Serializable
data class PartySummaryResponse(
    @SerialName("id")
    val id: String,
    @SerialName("item_id")
    val itemId: String,
    @SerialName("item_title")
    val itemTitle: String,
    @SerialName("poster_url")
    val posterUrl: String,
    @SerialName("state")
    val state: String,
    @SerialName("seat_count")
    val seatCount: Int,
    @SerialName("created_by_name")
    val createdByName: String,
    @SerialName("created_by_avatar_key")
    val createdByAvatarKey: String? = null
)
