package blue.mariner.mariner.core.api

import kotlinx.serialization.Serializable

/** A theme package after `extends` resolution, embedded in the boot script. */
@Serializable
data class ResolvedTheme(
    val schema: Int = 1,
    val id: String,
    val name: String,
    val description: String? = null,
    val tokens: Map<String, String> = emptyMap(),
    val layout: ThemeLayout = ThemeLayout(),
    val capabilities: ThemeCapabilities = ThemeCapabilities()
)
