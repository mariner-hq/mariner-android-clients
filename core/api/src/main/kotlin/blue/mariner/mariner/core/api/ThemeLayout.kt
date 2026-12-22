package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Semantic layout roles carried by a resolved theme package.
 *
 * Android parses and exposes every role additively; layout application on
 * Android is documented as a later integration concern, while the defaults
 * mirror the server contract and Apple client.
 */
@Serializable
data class ThemeLayout(
    val nav: String = "top",
    @SerialName("navSet")
    val navSet: String = "full",
    val targets: String = "standard",
    val density: String = "comfortable",
    val content: String = "wide",
    val hero: String = "cinema",
    val cards: String = "poster",
    val motion: String = "full",
    val chrome: String = "glass",
    val focus: String = "subtle",
    @SerialName("typeScale")
    val typeScale: String = "standard"
)
