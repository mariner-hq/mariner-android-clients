package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A cast credit embedded in item, show and season responses. */
@Serializable
data class CastMember(
    @SerialName("id")
    val id: String,
    @SerialName("person_id")
    val personId: String,
    @SerialName("name")
    val name: String,
    @SerialName("character_name")
    val characterName: String? = null,
    @SerialName("headshot_url")
    val headshotUrl: String? = null,
    @SerialName("billing_order")
    val billingOrder: Long? = null
)
