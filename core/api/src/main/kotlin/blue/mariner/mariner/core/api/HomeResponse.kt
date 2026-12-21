package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The complete home feed returned by `GET /api/v1/home`. */
@Serializable
data class HomeResponse(
    val libraries: List<MediaLibrary> = emptyList(),
    val featured: List<LibraryEntry> = emptyList(),
    @SerialName("continue_watching")
    val continueWatching: List<MediaItem> = emptyList(),
    @SerialName("up_next")
    val upNext: List<MediaItem> = emptyList(),
    val favorites: List<MediaItem> = emptyList(),
    @SerialName("recently_added")
    val recentlyAdded: List<HomeLibraryRow> = emptyList()
)
