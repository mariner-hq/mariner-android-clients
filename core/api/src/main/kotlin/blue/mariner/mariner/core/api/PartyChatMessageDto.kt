package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One room-chat entry: a text message or a reaction emoji. Shared by the
 * `party.chat` SSE payload and the detail's `recent_chat` backfill.
 *
 * `id` is the room's monotonic message counter (the single order source).
 * Server-verified `kind` values are `text` and `reaction`.
 */
@Serializable
data class PartyChatMessageDto(
    @SerialName("id")
    val id: Long,
    @SerialName("kind")
    val kind: String,
    @SerialName("user_id")
    val userId: String,
    @SerialName("display_name")
    val displayName: String,
    @SerialName("body")
    val body: String,
    @SerialName("avatar_key")
    val avatarKey: String? = null
)
