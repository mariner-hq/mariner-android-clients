package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A person with their credit count and headshot route.
 *
 * Constructor order keeps the original [Person] fields (`id`, `name`,
 * `headshotUrl`, `creditCount`) first so existing positional construction and
 * destructuring remain source compatible. Wire decoding uses the serial names.
 */
@Serializable
data class PersonResponse(
    @SerialName("id")
    val id: String,
    @SerialName("name")
    val name: String,
    @SerialName("headshot_url")
    val headshotUrl: String? = null,
    @SerialName("credit_count")
    val creditCount: Long = 0,
    @SerialName("provider_id")
    val providerId: String? = null,
    @SerialName("created_at")
    val createdAt: Long = 0,
    @SerialName("updated_at")
    val updatedAt: Long = 0
)

/** Source-compatible alias for the person response model. */
typealias Person = PersonResponse
