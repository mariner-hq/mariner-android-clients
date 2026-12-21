package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One page of media item summaries, such as a season's episodes. */
@Serializable
data class PaginatedMediaItems(
    val items: List<MediaItem> = emptyList(),
    val total: Long = 0,
    val offset: Long = 0,
    val limit: Long = 0,
    @SerialName("next_cursor")
    val nextCursor: String? = null
)
