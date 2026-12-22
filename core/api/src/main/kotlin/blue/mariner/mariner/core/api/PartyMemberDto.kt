package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A party participant as shown in seat lists and transport events. */
@Serializable
data class PartyMemberDto(
    @SerialName("user_id")
    val userId: String,
    @SerialName("display_name")
    val displayName: String,
    @SerialName("avatar_key")
    val avatarKey: String? = null
)
