package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Full media item detail returned by `GET /api/v1/items/{id}`. */
@Serializable
data class ItemDetail(
    @SerialName("id")
    val id: String,
    @SerialName("library_id")
    val libraryId: String,
    @SerialName("title")
    val title: String? = null,
    @SerialName("year")
    val year: Long? = null,
    @SerialName("runtime")
    val runtime: Long? = null,
    @SerialName("overview")
    val overview: String? = null,
    @SerialName("poster_url")
    val posterUrl: String? = null,
    @SerialName("backdrop_url")
    val backdropUrl: String? = null,
    @SerialName("art_chain_resolved")
    val artChainResolved: Boolean = false,
    @SerialName("needs_review")
    val needsReview: Boolean = false,
    @SerialName("release_date")
    val releaseDate: String? = null,
    @SerialName("vote_average")
    val voteAverage: Double? = null,
    @SerialName("vote_count")
    val voteCount: Long? = null,
    @SerialName("content_rating")
    val contentRating: String? = null,
    @SerialName("tagline")
    val tagline: String? = null,
    @SerialName("status")
    val status: String? = null,
    @SerialName("original_language")
    val originalLanguage: String? = null,
    @SerialName("original_country")
    val originalCountry: String? = null,
    @SerialName("budget")
    val budget: Long? = null,
    @SerialName("revenue")
    val revenue: Long? = null,
    @SerialName("mariner_score")
    val marinerScore: Double? = null,
    @SerialName("mariner_popularity")
    val marinerPopularity: Double? = null,
    @SerialName("trailers")
    val trailers: List<Trailer> = emptyList(),
    @SerialName("companies")
    val companies: List<Company> = emptyList(),
    @SerialName("season_id")
    val seasonId: String? = null,
    @SerialName("episode_number")
    val episodeNumber: Long? = null,
    @SerialName("album_id")
    val albumId: String? = null,
    @SerialName("track_number")
    val trackNumber: Long? = null,
    @SerialName("has_overrides")
    val hasOverrides: Boolean = false,
    @SerialName("genres")
    val genres: List<Genre> = emptyList(),
    @SerialName("cast")
    val cast: List<CastMember> = emptyList(),
    @SerialName("crew")
    val crew: List<CrewMember> = emptyList(),
    @SerialName("favorited")
    val favorited: Boolean = false,
    @SerialName("missing_since")
    val missingSince: Long? = null,
    val watched: WatchedDetailResponse? = null
)
