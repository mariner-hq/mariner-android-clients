package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A playback item summary used by home cards and item listings. */
@Serializable
data class MediaItem(
    val id: String,
    val title: String? = null,
    val year: Int? = null,
    val overview: String? = null,
    @SerialName("poster_url")
    val posterUrl: String? = null,
    @SerialName("backdrop_url")
    val backdropUrl: String? = null,
    @SerialName("position_seconds")
    val positionSeconds: Double? = null,
    @SerialName("duration_seconds")
    val durationSeconds: Double? = null,
    @SerialName("episode_number")
    val episodeNumber: Int? = null,
    @SerialName("season_number")
    val seasonNumber: Int? = null,
    @SerialName("show_title")
    val showTitle: String? = null,
    val favorited: Boolean = false,
    @SerialName("album_id")
    val albumId: String? = null,
    @SerialName("missing_since")
    val missingSince: Long? = null
)
