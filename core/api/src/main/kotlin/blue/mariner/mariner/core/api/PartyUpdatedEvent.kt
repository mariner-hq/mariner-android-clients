package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Server payload for the `party.updated` room-channel event (seats, state or
 * transport changes). Source: mariner-server party `updated_payload`.
 */
@Serializable
data class PartyUpdatedEvent(
    @SerialName("event")
    val event: String,
    @SerialName("state")
    val state: String,
    @SerialName("seats")
    val seats: List<PartySeatDto>,
    @SerialName("transport")
    val transport: PartyTransportDto? = null
)
