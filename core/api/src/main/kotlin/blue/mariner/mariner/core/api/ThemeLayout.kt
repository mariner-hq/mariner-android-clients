package blue.mariner.mariner.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Semantic layout roles carried by a resolved theme package.
 *
 * Android parses, validates and exposes every role additively so the contract
 * stays pinned and future server layouts are observable, but it intentionally
 * does not apply these layout roles to screen chrome, navigation, card shape,
 * focus, motion or typography yet. That application is deferred and documented
 * as a platform gap; defaults mirror the server contract and Apple client.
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
