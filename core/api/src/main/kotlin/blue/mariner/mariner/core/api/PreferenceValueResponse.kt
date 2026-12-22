package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * One profile preference with its effective value, provenance and registry
 * metadata.
 *
 * Verified server values:
 * - `source`: `default`, `profile`
 * - `kind`: `bool`, `percent`, `int`, `language`, `oneof`
 * - `section`: `interface`, `playback`, `subtitles`, `accessibility`,
 *   `discovery`, `onboarding`
 *
 * [value] stays an untyped [JsonElement] because the registry decides its
 * shape per key. Hidden preferences are readable product state and must not
 * be rendered as settings controls.
 */
@Serializable
data class PreferenceValueResponse(
    @SerialName("key")
    val key: String,
    @SerialName("value")
    val value: JsonElement,
    @SerialName("source")
    val source: String,
    @SerialName("kind")
    val kind: String,
    @SerialName("section")
    val section: String,
    @SerialName("options")
    val options: List<String> = emptyList(),
    @SerialName("min")
    val min: Long? = null,
    @SerialName("max")
    val max: Long? = null,
    @SerialName("hidden")
    val hidden: Boolean
)
