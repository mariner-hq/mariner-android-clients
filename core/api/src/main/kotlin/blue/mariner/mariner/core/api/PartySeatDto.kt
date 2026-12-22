package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One seat (one user) in a party's seat stack.
 *
 * `connected` is true while at least one of the user's party-SSE connections
 * is live.
 */
@Serializable
data class PartySeatDto(
    @SerialName("user_id")
    val userId: String,
    @SerialName("display_name")
    val displayName: String,
    @SerialName("ready")
    val ready: Boolean,
    @SerialName("connected")
    val connected: Boolean,
    @SerialName("avatar_key")
    val avatarKey: String? = null
)
