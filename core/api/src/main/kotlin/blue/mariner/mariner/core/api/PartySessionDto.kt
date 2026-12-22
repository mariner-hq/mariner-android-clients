package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The shared HLS session a Live party streams from (players attach to it).
 *
 * `session_start_seconds` is the media-time window anchor: media time 0 equals
 * this content position. `subtitle_track_id` is the embedded bitmap subtitle
 * track burned into the shared stream, or null when none is selected.
 */
@Serializable
data class PartySessionDto(
    @SerialName("session_id")
    val sessionId: String,
    @SerialName("session_start_seconds")
    val sessionStartSeconds: Double,
    @SerialName("tier_names")
    val tierNames: List<String>,
    @SerialName("subtitle_track_id")
    val subtitleTrackId: String? = null
)
