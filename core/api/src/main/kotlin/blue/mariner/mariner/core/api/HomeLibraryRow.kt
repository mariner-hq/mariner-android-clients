package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One library's "recently added" home row. */
@Serializable
data class HomeLibraryRow(
    val library: MediaLibrary,
    @SerialName("recently_added")
    val recentlyAdded: List<LibraryEntry> = emptyList()
)
