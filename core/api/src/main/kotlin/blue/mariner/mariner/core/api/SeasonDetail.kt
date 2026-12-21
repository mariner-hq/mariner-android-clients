package blue.mariner.mariner.core.api

import kotlinx.serialization.Serializable

/** A season with its parent show and aggregated credits. */
@Serializable
data class SeasonDetail(
    val season: Season,
    val show: ShowReference,
    val cast: List<CastMember> = emptyList(),
    val crew: List<CrewMember> = emptyList(),
    val trailers: List<Trailer> = emptyList(),
    val genres: List<Genre> = emptyList()
)
