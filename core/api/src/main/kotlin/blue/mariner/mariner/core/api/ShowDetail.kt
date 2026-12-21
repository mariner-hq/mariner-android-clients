package blue.mariner.mariner.core.api

import kotlinx.serialization.Serializable

/** A show with its seasons and aggregated credits. */
@Serializable
data class ShowDetail(
    val show: ShowMetadata,
    val seasons: List<Season> = emptyList(),
    val cast: List<CastMember> = emptyList(),
    val crew: List<CrewMember> = emptyList(),
    val trailers: List<Trailer> = emptyList(),
    val companies: List<Company> = emptyList(),
    val genres: List<Genre> = emptyList()
)
