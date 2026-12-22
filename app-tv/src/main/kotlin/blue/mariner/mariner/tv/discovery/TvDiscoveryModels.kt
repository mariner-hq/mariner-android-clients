package blue.mariner.mariner.tv.discovery

/** Which detail destination a TV discovery entry opens. */
enum class TvEntryKind {
    Item,
    Show
}

/** Read-only card/row content for libraries, browse, search and home entries. */
data class TvEntryUi(
    val id: String,
    val kind: TvEntryKind,
    val title: String,
    val subtitle: String? = null,
    val metadata: String? = null,
    val hasArtwork: Boolean = false
)

/** One localized detail metadata label and value. */
data class TvMetadataUi(val label: String, val value: String)

/** One localized cast or crew credit. */
data class TvCreditUi(val id: String, val name: String, val role: String?)

/** One season row in show detail. */
data class TvSeasonUi(val id: String, val title: String, val subtitle: String? = null)

/** One episode row in season detail. */
data class TvEpisodeUi(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val episodeNumber: Long? = null
)

/** One read-only person search result. */
data class TvPersonUi(val id: String, val name: String, val subtitle: String? = null)

/** Immutable item detail content mapped from the server contract. */
data class TvItemDetailUi(
    val id: String,
    val title: String,
    val overview: String? = null,
    val hasArtwork: Boolean = false,
    val metadata: List<TvMetadataUi> = emptyList(),
    val genres: List<String> = emptyList(),
    val cast: List<TvCreditUi> = emptyList(),
    val crew: List<TvCreditUi> = emptyList(),
    val missing: Boolean = false
)

/** Immutable show detail content mapped from the server contract. */
data class TvShowDetailUi(
    val id: String,
    val title: String,
    val overview: String? = null,
    val hasArtwork: Boolean = false,
    val metadata: List<TvMetadataUi> = emptyList(),
    val genres: List<String> = emptyList(),
    val cast: List<TvCreditUi> = emptyList(),
    val crew: List<TvCreditUi> = emptyList(),
    val seasons: List<TvSeasonUi> = emptyList()
)

/** Immutable season detail content mapped from the server contract. */
data class TvSeasonDetailUi(
    val id: String,
    val title: String,
    val overview: String? = null,
    val hasArtwork: Boolean = false,
    val metadata: List<TvMetadataUi> = emptyList(),
    val genres: List<String> = emptyList(),
    val cast: List<TvCreditUi> = emptyList(),
    val crew: List<TvCreditUi> = emptyList()
)

internal val TvEntryUi.dedupeKey: String
    get() = "${kind.name}-$id"

internal fun List<TvEntryUi>.appendDistinctEntries(incoming: List<TvEntryUi>): List<TvEntryUi> {
    val seen = HashSet<String>()
    val result = ArrayList<TvEntryUi>(size + incoming.size)
    for (entry in this + incoming) {
        if (seen.add(entry.dedupeKey)) result += entry
    }
    return result
}
