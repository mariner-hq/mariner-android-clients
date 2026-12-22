package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Server payload for the `party.chat` room-channel event. Source:
 * mariner-server party `chat_payload`.
 */
@Serializable
data class PartyChatEvent(
    @SerialName("event")
    val event: String,
    @SerialName("message")
    val message: PartyChatMessageDto
)
