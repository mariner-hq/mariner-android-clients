package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Request body for `PUT /api/v1/me/preferences/{key}`. */
@Serializable
data class UpdatePreferenceRequest(
    @SerialName("value")
    val value: JsonElement
)
