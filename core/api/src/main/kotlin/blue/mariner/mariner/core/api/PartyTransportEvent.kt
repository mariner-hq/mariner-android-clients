package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Server payload for the `party.transport` room-channel event (play, pause,
 * seek, re-mint or live heartbeat). Source: mariner-server party
 * `transport_payload`.
 */
@Serializable
data class PartyTransportEvent(
    @SerialName("event")
    val event: String,
    @SerialName("transport")
    val transport: PartyTransportDto? = null
)
