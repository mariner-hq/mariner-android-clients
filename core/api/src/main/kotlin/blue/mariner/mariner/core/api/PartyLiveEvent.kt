package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Server payload for the `party.live` room-channel event emitted when Start
 * flips the room Lobby to Live and mints the shared session. Source:
 * mariner-server party `start`.
 */
@Serializable
data class PartyLiveEvent(
    @SerialName("event")
    val event: String,
    @SerialName("transport")
    val transport: PartyTransportDto? = null
)
