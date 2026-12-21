package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One page of structured library entries from `POST /api/v1/browse`. */
@Serializable
data class PaginatedLibraryEntries(
    val items: List<LibraryEntry> = emptyList(),
    val total: Long = 0,
    val offset: Long = 0,
    val limit: Long = 0,
    @SerialName("next_cursor")
    val nextCursor: String? = null
)
