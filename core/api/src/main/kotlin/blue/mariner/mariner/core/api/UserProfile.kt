package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A viewer profile as exposed by the server. */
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
    val themeId: String? = null
)
