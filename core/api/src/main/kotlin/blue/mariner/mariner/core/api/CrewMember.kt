package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A crew credit embedded in item, show and season responses. */
@Serializable
data class CrewMember(
    @SerialName("id")
    val id: String,
    @SerialName("person_id")
    val personId: String,
    @SerialName("name")
    val name: String,
    @SerialName("job")
    val job: String,
    @SerialName("headshot_url")
    val headshotUrl: String? = null
)
