package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Response body of a newly started HLS session. */
@Serializable
data class HlsSessionResponse(
    @SerialName("session_id")
    val sessionId: String,
    @SerialName("master_playlist_url")
    val masterPlaylistUrl: String,
    @SerialName("active_tiers")
    val activeTiers: List<String> = emptyList(),
    @SerialName("duration_seconds")
    val durationSeconds: Double,
    @SerialName("start_seconds")
    val startSeconds: Double,
    @SerialName("delivered_mode")
    val deliveredMode: String? = null
)
