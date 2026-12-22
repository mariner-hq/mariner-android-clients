package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * All markers for one media item plus the season analysis state.
 *
 * Verified `analysis_status` values are `absent`, `pending`, `completed` and
 * `failed`; the server reports `completed` for movies.
 */
@Serializable
data class MarkersResponse(
    @SerialName("markers")
    val markers: List<MarkerDto>,
    @SerialName("analysis_status")
    val analysisStatus: String
)
