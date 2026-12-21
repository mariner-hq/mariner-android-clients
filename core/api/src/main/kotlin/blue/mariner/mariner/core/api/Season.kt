package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A TV season as exposed by show and season detail responses. */
@Serializable
data class Season(
    @SerialName("id")
    val id: String,
    @SerialName("show_id")
    val showId: String,
    @SerialName("season_number")
    val seasonNumber: Long,
    @SerialName("name")
    val name: String? = null,
    @SerialName("overview")
    val overview: String? = null,
    @SerialName("year")
    val year: Long? = null,
    @SerialName("air_date")
    val airDate: Long? = null,
    @SerialName("poster_url")
    val posterUrl: String? = null,
    @SerialName("backdrop_url")
    val backdropUrl: String? = null,
    @SerialName("needs_review")
    val needsReview: Boolean = false
)
