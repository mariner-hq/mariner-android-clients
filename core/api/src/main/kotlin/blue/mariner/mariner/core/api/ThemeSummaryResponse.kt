package blue.mariner.mariner.core.api

import kotlinx.serialization.Serializable

/** One catalog entry from `GET /api/v1/themes`. */
@Serializable
data class ThemeSummaryResponse(
    val id: String,
    val name: String,
    val description: String? = null,
    val source: String,
    val active: Boolean
)
