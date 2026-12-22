package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * A smart playlist with the saved filter tree passed through verbatim.
 * [sorts] is the server's comma-separated token string, or null for the
 * engine default (title ascending).
 */
@Serializable
data class SmartPlaylistResponse(
    @SerialName("id")
    val id: String,
    @SerialName("name")
    val name: String,
    @SerialName("rules")
    val rules: JsonElement? = null,
    @SerialName("sorts")
    val sorts: String? = null,
    @SerialName("created_at")
    val createdAt: Long,
    @SerialName("updated_at")
    val updatedAt: Long
)
