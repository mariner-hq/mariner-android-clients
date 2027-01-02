package blue.mariner.mariner.tv.discovery

import blue.mariner.mariner.core.design.DistinctPages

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
    val hasArtwork: Boolean = false,
    val posterPath: String? = null,
    val backdropPath: String? = null
) {
    val artworkPath: String?
        get() = posterPath?.trim()?.takeIf(String::isNotEmpty)
            ?: backdropPath?.trim()?.takeIf(String::isNotEmpty)
}

/** One localized detail metadata label and value. */
data class TvMetadataUi(val label: String, val value: String)

/** One localized cast or crew credit with an optional verified headshot path. */
data class TvCreditUi(
    val id: String,
    val name: String,
    val role: String?,
    val headshotPath: String? = null,
    val personId: String? = null
)

/** One season row in show detail with its verified poster/backdrop artwork. */
data class TvSeasonUi(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val overview: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null
) {
    val artworkPath: String?
        get() = posterPath?.trim()?.takeIf(String::isNotEmpty)
            ?: backdropPath?.trim()?.takeIf(String::isNotEmpty)
}

/** One episode row in season detail. */
data class TvEpisodeUi(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val episodeNumber: Long? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val missing: Boolean = false
) {
    val artworkPath: String?
        get() = backdropPath?.trim()?.takeIf(String::isNotEmpty)
            ?: posterPath?.trim()?.takeIf(String::isNotEmpty)
}

/** A person summary shared by Search and the filmography header. */
data class TvPersonUi(
    val id: String,
    val name: String,
    val subtitle: String? = null,
    val headshotPath: String? = null
)

/** Immutable item detail content mapped from the server contract. */
data class TvItemDetailUi(
    val id: String,
    val title: String,
    val overview: String? = null,
    val hasArtwork: Boolean = false,
    val metadata: List<TvMetadataUi> = emptyList(),
    val heroMetadata: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val cast: List<TvCreditUi> = emptyList(),
    val crew: List<TvCreditUi> = emptyList(),
    val missing: Boolean = false,
    val episodeNumber: Long? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val watched: TvWatchedState? = null
)

/** Immutable show detail content mapped from the server contract. */
data class TvShowDetailUi(
    val id: String,
    val title: String,
    val overview: String? = null,
    val hasArtwork: Boolean = false,
    val metadata: List<TvMetadataUi> = emptyList(),
    val heroMetadata: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val cast: List<TvCreditUi> = emptyList(),
    val crew: List<TvCreditUi> = emptyList(),
    val seasons: List<TvSeasonUi> = emptyList(),
    val posterPath: String? = null,
    val backdropPath: String? = null
)

/** Immutable season detail content mapped from the server contract. */
data class TvSeasonDetailUi(
    val id: String,
    val title: String,
    val overview: String? = null,
    val showTitle: String? = null,
    val hasArtwork: Boolean = false,
    val metadata: List<TvMetadataUi> = emptyList(),
    val heroMetadata: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val cast: List<TvCreditUi> = emptyList(),
    val crew: List<TvCreditUi> = emptyList(),
    val posterPath: String? = null,
    val backdropPath: String? = null
)

internal val TvEntryUi.dedupeKey: String
    get() = "${kind.name}-$id"

private val entryPages = DistinctPages(TvEntryUi::dedupeKey)

internal fun List<TvEntryUi>.firstDistinctEntries(): List<TvEntryUi> =
    entryPages.append(emptyList(), this)

internal fun List<TvEntryUi>.appendDistinctEntries(incoming: List<TvEntryUi>): List<TvEntryUi> =
    entryPages.append(this, incoming)
