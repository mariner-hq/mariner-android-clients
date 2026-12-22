package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Server payload for the `party.ended` room-channel and viewer presence event.
 *
 * The server currently emits `stream_failed` from the party room channel. The
 * web client also treats a 404 detail refetch after a room disappears as
 * `item_completed`; both values are plain strings here.
 */
@Serializable
data class PartyEndedEvent(
    @SerialName("event")
    val event: String,
    @SerialName("reason")
    val reason: String
)
