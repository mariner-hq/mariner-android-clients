package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A structured, type-tagged library entry mirroring the server's
 * `LibraryItemResponse` union. `movie` and `music` carry [item]; `tv` carries
 * [show] and [episodeCount].
 */
@Serializable
data class LibraryEntry(
    val kind: String,
    val item: MediaItem? = null,
    val show: Show? = null,
    @SerialName("episode_count")
    val episodeCount: Int? = null
)
