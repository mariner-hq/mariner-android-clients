package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One media marker returned by the server.
 *
 * Verified `kind` values are `chapter`, `intro` and `credits`; verified
 * `source` values are `embedded`, `detection` and `manual` in player
 * precedence order (manual > detection > embedded).
 */
@Serializable
data class MarkerDto(
    @SerialName("id")
    val id: String,
    @SerialName("kind")
    val kind: String,
    @SerialName("start_seconds")
    val startSeconds: Double,
    @SerialName("end_seconds")
    val endSeconds: Double? = null,
    @SerialName("title")
    val title: String? = null,
    @SerialName("source")
    val source: String,
    @SerialName("confidence")
    val confidence: Double? = null
)
