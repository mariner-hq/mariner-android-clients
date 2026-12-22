package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Request body for `PUT /api/v1/me/profile`.
 *
 * A null or omitted [avatarKey] clears the avatar on the server; `kind` and
 * `max_content_rating` are admin-controlled and cannot be changed here.
 */
@Serializable
data class UpdateProfileRequest(
    @SerialName("display_name")
    val displayName: String,
    @SerialName("avatar_key")
    val avatarKey: String? = null
)
