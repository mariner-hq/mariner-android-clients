package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Project only timeline metadata. Event payloads can contain private server details. */
@Serializable
data class ActivityFeedEntryDto(
    val id: String,
    @SerialName("event_name")
    val eventName: String,
    @SerialName("created_at")
    val createdAt: Long
) {
    override fun toString(): String = "ActivityFeedEntryDto(redacted)"
}
