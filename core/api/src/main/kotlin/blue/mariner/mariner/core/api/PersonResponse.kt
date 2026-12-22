package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A person with their credit count and headshot route. */
@Serializable
data class PersonResponse(
    @SerialName("id")
    val id: String,
    @SerialName("name")
    val name: String,
    @SerialName("provider_id")
    val providerId: String? = null,
    @SerialName("headshot_url")
    val headshotUrl: String? = null,
    @SerialName("credit_count")
    val creditCount: Long = 0,
    @SerialName("created_at")
    val createdAt: Long = 0,
    @SerialName("updated_at")
    val updatedAt: Long = 0
)

/** Source-compatible alias for the person response model. */
typealias Person = PersonResponse
