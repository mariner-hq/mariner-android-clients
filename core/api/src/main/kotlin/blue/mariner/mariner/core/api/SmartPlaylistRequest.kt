package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Request body for creating or replacing a smart playlist. */
@Serializable
data class SmartPlaylistRequest(
    @SerialName("name")
    val name: String,
    @SerialName("rules")
    val rules: JsonElement? = null,
    @SerialName("sorts")
    val sorts: List<String> = emptyList()
)
