package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A Mariner account as exposed by the server. */
@Serializable
data class User(
    val id: String,
    val username: String,
    @SerialName("display_name")
    val displayName: String? = null,
    @SerialName("is_admin")
    val isAdmin: Boolean,
    val profile: UserProfile
)
