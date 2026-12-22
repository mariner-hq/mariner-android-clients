package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Result of setting or resetting one preference. */
@Serializable
data class PreferenceAppliedResponse(
    @SerialName("key")
    val key: String,
    @SerialName("value")
    val value: JsonElement,
    @SerialName("source")
    val source: String,
    @SerialName("applied")
    val applied: Boolean
)
