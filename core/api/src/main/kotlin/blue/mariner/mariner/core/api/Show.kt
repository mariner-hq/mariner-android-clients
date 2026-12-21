package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A show card summary used by home rows and featured cards. */
@Serializable
data class Show(
    val id: String,
    val title: String,
    val year: Int? = null,
    val overview: String? = null,
    @SerialName("poster_url")
    val posterUrl: String? = null,
    @SerialName("backdrop_url")
    val backdropUrl: String? = null
)
