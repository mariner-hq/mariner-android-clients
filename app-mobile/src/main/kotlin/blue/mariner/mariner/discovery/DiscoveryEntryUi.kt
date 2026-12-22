package blue.mariner.mariner.discovery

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

internal fun List<DiscoveryEntryUi>.firstDistinctEntries(): List<DiscoveryEntryUi> {
    val seen = HashSet<String>()
    return filter { seen.add(it.dedupeKey) }
}

internal fun List<DiscoveryEntryUi>.appendDistinctEntries(
    incoming: List<DiscoveryEntryUi>
): List<DiscoveryEntryUi> {
    val seen = HashSet<String>()
    val result = ArrayList<DiscoveryEntryUi>(size + incoming.size)
    for (entry in this) {
        if (seen.add(entry.dedupeKey)) result += entry
    }
    for (entry in incoming) {
        if (seen.add(entry.dedupeKey)) result += entry
    }
    return result
}
