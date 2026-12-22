package blue.mariner.mariner.tv.home

import android.content.Context
import blue.mariner.mariner.core.api.HomeLibraryRow
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvEntryUi
import blue.mariner.mariner.tv.gateway.TvServerIds
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.math.roundToInt

/** Maps the server home feed into localized TV rows and focusable cards. */
class TvHomeMapper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val discoveryMapper: TvDiscoveryMapper
) {
    fun map(response: HomeResponse): TvHomeContentUi {
        val rows = buildList {
            row(
                key = "featured",
                title = context.getString(R.string.tvHome_featured),
                cards = response.featured.mapNotNull(::featuredCard)
            )?.let(::add)
            row(
                key = "continue",
                title = context.getString(R.string.tvHome_continueWatching),
                cards = response.continueWatching.mapNotNull(::mediaCard)
            )?.let(::add)
            row(
                key = "up-next",
                title = context.getString(R.string.tvHome_upNext),
                cards = response.upNext.mapNotNull(::mediaCard)
            )?.let(::add)
            row(
                key = "favorites",
                title = context.getString(R.string.tvHome_favorites),
                cards = response.favorites.mapNotNull(::mediaCard)
            )?.let(::add)
            response.recentlyAdded.forEachIndexed { index, libraryRow ->
                recentlyAddedRow(libraryRow, index)?.let(::add)
            }
        }
        return TvHomeContentUi(
            rows = rows,
            hasLibraries = response.libraries.isNotEmpty()
        )
    }

    private fun row(key: String, title: String, cards: List<TvHomeCardUi>): TvHomeRowUi? {
        if (cards.isEmpty()) return null
        return TvHomeRowUi(key = key, title = title, cards = cards)
    }

    private fun recentlyAddedRow(libraryRow: HomeLibraryRow, index: Int): TvHomeRowUi? {
        val cards = libraryRow.recentlyAdded.mapNotNull(::featuredCard)
        if (cards.isEmpty()) return null
        return TvHomeRowUi(
            key = "recent-${libraryRow.library.id}-$index",
            title = discoveryMapper.libraryTitle(libraryRow.library.name),
            eyebrow = context.getString(R.string.tvHome_recentlyAdded),
            cards = cards
        )
    }

    private fun featuredCard(entry: LibraryEntry): TvHomeCardUi? {
        val mapped = discoveryMapper.libraryEntry(entry) ?: return null
        return mapped.toCard()
    }

    private fun TvEntryUi.toCard(): TvHomeCardUi = TvHomeCardUi(
        id = id,
        title = title,
        kind = kind,
        subtitle = listOfNotNull(subtitle, metadata)
            .joinToString(context.getString(R.string.tvCommon_listSeparator))
            .takeIf { it.isNotEmpty() },
        hasArtwork = hasArtwork,
        posterPath = posterPath,
        backdropPath = backdropPath
    )

    private fun mediaCard(item: MediaItem): TvHomeCardUi? {
        if (!TvServerIds.isValid(item.id)) return null
        val title = item.title.cleaned() ?: item.showTitle.cleaned()
            ?: context.getString(R.string.tvCommon_untitled)
        val showTitle = item.showTitle.cleaned()
        val subtitle = showTitle?.takeIf { it != title } ?: item.year?.toString()
        val progress = progress(item.positionSeconds, item.durationSeconds)
        val separator = context.getString(R.string.tvCommon_listSeparator)
        val metadataParts = buildList {
            val episodeLabel = when {
                item.seasonNumber != null && item.episodeNumber != null -> context.getString(
                    R.string.tvHome_seasonEpisode,
                    item.seasonNumber,
                    item.episodeNumber
                )
                item.episodeNumber != null -> context.getString(
                    R.string.tvHome_episode,
                    item.episodeNumber
                )
                item.seasonNumber != null -> context.getString(
                    R.string.tvHome_season,
                    item.seasonNumber
                )
                else -> null
            }
            episodeLabel?.let(::add)
            progress?.let {
                add(context.getString(R.string.tvHome_progress, (it * 100f).roundToInt()))
            }
        }
        return TvHomeCardUi(
            id = item.id,
            title = title,
            kind = TvEntryKind.Item,
            subtitle = subtitle,
            metadata = metadataParts.takeIf { it.isNotEmpty() }?.joinToString(separator),
            progress = progress,
            hasArtwork = !item.posterUrl.isNullOrBlank() || !item.backdropUrl.isNullOrBlank(),
            posterPath = item.posterUrl.path(),
            backdropPath = item.backdropUrl.path()
        )
    }

    private fun progress(position: Double?, duration: Double?): Float? {
        if (position == null || duration == null) return null
        if (!position.isFinite() || !duration.isFinite() || duration <= 0.0) return null
        if (position < 0.0) return null
        return (position / duration).toFloat().coerceIn(0f, 1f)
    }

    private fun String?.cleaned(): String? = this?.trim()?.takeIf(String::isNotEmpty)

    private fun String?.path(): String? = cleaned()
}
