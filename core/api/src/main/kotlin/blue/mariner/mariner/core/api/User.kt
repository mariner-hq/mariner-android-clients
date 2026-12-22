package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A Mariner account as exposed by the server.
 *
 * Constructor order keeps the original M1 fields first so existing positional
 * construction and destructuring remain source compatible; timestamps are
 * additive defaults for pre-M8 payloads that omit them.
 */
@Serializable
data class User(
    val id: String,
    val username: String,
    @SerialName("display_name")
    val displayName: String? = null,
    @SerialName("is_admin")
    val isAdmin: Boolean,
    val profile: UserProfile,
    @SerialName("created_at")
    val createdAt: Long = 0,
    @SerialName("updated_at")
    val updatedAt: Long = 0
)
