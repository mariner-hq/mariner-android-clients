package blue.mariner.mariner.core.api

import kotlinx.serialization.Serializable

/** Response body of `GET /api/v1/search`. */
@Serializable
data class SearchResponse(
    val items: List<LibraryEntry> = emptyList(),
    val people: List<Person> = emptyList(),
    val suggestion: String? = null,
    val total: Long = 0,
    val offset: Long = 0,
    val limit: Long = 0
)
