package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A viewer profile as exposed by the server.
 *
 * Constructor order keeps the original M1 fields first so existing positional
 * construction and destructuring remain source compatible; timestamps are
 * additive defaults for pre-M8 payloads that omit them.
 */
@Serializable
data class UserProfile(
    val id: String,
    @SerialName("display_name")
    val displayName: String,
    val kind: String,
    @SerialName("avatar_key")
    val avatarKey: String? = null,
    @SerialName("max_content_rating")
    val maxContentRating: String? = null,
    @SerialName("theme_id")
    val themeId: String? = null,
    @SerialName("created_at")
    val createdAt: Long = 0,
    @SerialName("updated_at")
    val updatedAt: Long = 0
)
