package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Full show metadata returned by `GET /api/v1/shows/{id}`. */
@Serializable
data class ShowMetadata(
    @SerialName("id")
    val id: String,
    @SerialName("library_id")
    val libraryId: String,
    @SerialName("title")
    val title: String,
    @SerialName("overview")
    val overview: String? = null,
    @SerialName("year")
    val year: Long? = null,
    @SerialName("poster_url")
    val posterUrl: String? = null,
    @SerialName("backdrop_url")
    val backdropUrl: String? = null,
    @SerialName("needs_review")
    val needsReview: Boolean = false,
    @SerialName("content_rating")
    val contentRating: String? = null,
    @SerialName("status")
    val status: String? = null,
    @SerialName("original_language")
    val originalLanguage: String? = null,
    @SerialName("original_country")
    val originalCountry: String? = null,
    @SerialName("original_network")
    val originalNetwork: String? = null,
    @SerialName("score")
    val score: Double? = null,
    @SerialName("mariner_score")
    val marinerScore: Double? = null,
    @SerialName("mariner_popularity")
    val marinerPopularity: Double? = null,
    @SerialName("first_aired")
    val firstAired: Long? = null,
    @SerialName("last_aired")
    val lastAired: Long? = null,
    @SerialName("next_aired")
    val nextAired: Long? = null,
    @SerialName("average_runtime")
    val averageRuntime: Long? = null
)
