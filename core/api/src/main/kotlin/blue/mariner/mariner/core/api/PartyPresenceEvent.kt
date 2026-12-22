package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Server payload for the viewer-scoped `party.created` and `party.ended`
 * presence hints on `GET /api/v1/events`. It carries party id and state only,
 * never item id or transport. Source: mariner-server party `presence_payload`.
 */
@Serializable
data class PartyPresenceEvent(
    @SerialName("event")
    val event: String,
    @SerialName("party_id")
    val partyId: String,
    @SerialName("state")
    val state: String
)
