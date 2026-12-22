package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Full party detail: lobby state, seats, and, when Live, the transport.
 *
 * Server-verified `state` values are `lobby` and `live`.
 */
@Serializable
data class PartyDetailResponse(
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
    @SerialName("created_by")
    val createdBy: PartyMemberDto,
    @SerialName("seats")
    val seats: List<PartySeatDto>,
    @SerialName("duration_seconds")
    val durationSeconds: Double,
    @SerialName("recent_chat")
    val recentChat: List<PartyChatMessageDto>,
    @SerialName("transport")
    val transport: PartyTransportDto? = null
)
