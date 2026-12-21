package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A person search result with the viewer's credit count. */
@Serializable
data class Person(
    @SerialName("id")
    val id: String,
    @SerialName("name")
    val name: String,
    @SerialName("headshot_url")
    val headshotUrl: String? = null,
    @SerialName("credit_count")
    val creditCount: Long = 0
)
