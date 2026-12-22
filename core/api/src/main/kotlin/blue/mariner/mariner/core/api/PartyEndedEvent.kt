package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Server payload for the `party.ended` room-channel event.
 *
 * The room channel requires both `event` and `reason`; the server currently
 * emits `stream_failed`. The web client also treats a 404 detail refetch after
 * a room disappears as `item_completed`, a client label. Viewer presence uses
 * [PartyPresenceEvent] (`event`, `party_id`, `state`) instead, which carries no
 * reason, so this type is not a viewer-frame payload.
 */
@Serializable
data class PartyEndedEvent(
    @SerialName("event")
    val event: String,
    @SerialName("reason")
    val reason: String
)
