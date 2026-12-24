package blue.mariner.mariner.discovery

import blue.mariner.mariner.core.design.DistinctPages

/** Which detail screen a discovery entry opens. */
enum class DiscoveryEntryKind {
    Item,
    Show
}

/** Read-only card content for a library, browse or search entry. */
data class DiscoveryEntryUi(
    val id: String,
    val kind: DiscoveryEntryKind,
    val title: String,
    val subtitle: String? = null,
    val metadata: String? = null,
    val hasArtwork: Boolean = false,
    val posterPath: String? = null,
    val backdropPath: String? = null
) {
    val artworkPath: String?
        get() = posterPath?.trim()?.takeIf(String::isNotEmpty)
            ?: backdropPath?.trim()?.takeIf(String::isNotEmpty)
}

internal val DiscoveryEntryUi.dedupeKey: String
    get() = "${kind.name}-$id"

private val entryPages = DistinctPages(DiscoveryEntryUi::dedupeKey)

internal fun List<DiscoveryEntryUi>.firstDistinctEntries(): List<DiscoveryEntryUi> =
    entryPages.append(emptyList(), this)

internal fun List<DiscoveryEntryUi>.appendDistinctEntries(
    incoming: List<DiscoveryEntryUi>
): List<DiscoveryEntryUi> = entryPages.append(this, incoming)
