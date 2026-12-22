package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Presentation capabilities resolved by the server for the active profile. */
@Serializable
data class ThemeCapabilities(
    @SerialName("showRatingText")
    val showRatingText: Boolean = true
)
