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
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Maps the server home feed into localized TV hero, rows and focusable cards. */
class TvHomeMapper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val discoveryMapper: TvDiscoveryMapper
) {
    fun map(response: HomeResponse): TvHomeContentUi {
        val spotlight = selectSpotlight(response)
        val rows = buildList {
            row(
                key = "featured",
                title = context.getString(R.string.tvHome_featured),
                cards = response.featured.mapNotNull(::featuredCard)
                    .withoutPromoted(spotlight, TvHomeSpotlightSource.Featured)
            )?.let(::add)
            row(
                key = "continue",
                title = context.getString(R.string.tvHome_continueWatching),
                cards = response.continueWatching.mapNotNull(::mediaCard)
                    .withoutPromoted(spotlight, TvHomeSpotlightSource.ContinueWatching)
            )?.let(::add)
            row(
                key = "up-next",
                title = context.getString(R.string.tvHome_upNext),
                cards = response.upNext.mapNotNull(::mediaCard)
                    .withoutPromoted(spotlight, TvHomeSpotlightSource.UpNext)
            )?.let(::add)
            row(
                key = "favorites",
                title = context.getString(R.string.tvHome_favorites),
                cards = response.favorites.mapNotNull(::mediaCard)
            )?.let(::add)
            response.recentlyAdded.forEach { libraryRow ->
                recentlyAddedRow(libraryRow)?.let(::add)
            }
        }
        return TvHomeContentUi(
            spotlight = spotlight,
            rows = rows,
            hasLibraries = response.libraries.isNotEmpty()
        )
    }

    private fun selectSpotlight(response: HomeResponse): TvHomeSpotlightUi? {
        response.continueWatching.firstOrNull { item ->
            isPlayable(item) && isResumable(item.positionSeconds, item.durationSeconds)
        }?.let { item ->
            return mediaSpotlight(item, TvHomeSpotlightSource.ContinueWatching)
        }
        response.upNext.firstOrNull(::isPlayable)?.let { item ->
            return mediaSpotlight(item, TvHomeSpotlightSource.UpNext)
        }
        response.featured.firstNotNullOfOrNull(::featuredSpotlight)?.let { spotlight ->
            return spotlight
        }
        return null
    }

    private fun mediaSpotlight(item: MediaItem, source: TvHomeSpotlightSource): TvHomeSpotlightUi {
        val title = item.title.cleaned() ?: item.showTitle.cleaned()
            ?: context.getString(R.string.tvCommon_untitled)
        val showTitle = item.showTitle.cleaned()
        val subtitle = showTitle?.takeIf { it != title } ?: item.year?.toString()
        val episodeLabel = episodeLabel(item)
        val fraction = progress(item.positionSeconds, item.durationSeconds)
        return TvHomeSpotlightUi(
            id = item.id,
            title = title,
            kind = TvEntryKind.Item,
            source = source,
            metadata = metadataLine(subtitle, episodeLabel),
            progress = fraction,
            remainingMinutes = remainingMinutes(item.positionSeconds, item.durationSeconds),
            playable = true,
            hasArtwork = hasArtwork(item.posterUrl, item.backdropUrl),
            posterPath = item.posterUrl.path(),
            backdropPath = item.backdropUrl.path()
        )
    }

    private fun featuredSpotlight(entry: LibraryEntry): TvHomeSpotlightUi? {
        val mapped = discoveryMapper.libraryEntry(entry) ?: return null
        return when (mapped.kind) {
            TvEntryKind.Show -> TvHomeSpotlightUi(
                id = mapped.id,
                title = mapped.title,
                kind = mapped.kind,
                source = TvHomeSpotlightSource.Featured,
                metadata = metadataLine(mapped.subtitle, mapped.metadata),
                playable = false,
                hasArtwork = mapped.hasArtwork,
                posterPath = mapped.posterPath,
                backdropPath = mapped.backdropPath
            )
            TvEntryKind.Item -> {
                val item = entry.item ?: return null
                if (!isPlayable(item)) return null
                val subtitle = item.showTitle.cleaned()?.takeIf { it != mapped.title }
                    ?: item.year?.toString()
                val fraction = progress(item.positionSeconds, item.durationSeconds)
                TvHomeSpotlightUi(
                    id = mapped.id,
                    title = mapped.title,
                    kind = mapped.kind,
                    source = TvHomeSpotlightSource.Featured,
                    metadata = metadataLine(subtitle, episodeLabel(item)),
                    progress = fraction,
                    remainingMinutes = remainingMinutes(item.positionSeconds, item.durationSeconds),
                    playable = true,
                    hasArtwork = mapped.hasArtwork,
                    posterPath = mapped.posterPath,
                    backdropPath = mapped.backdropPath
                )
            }
        }
    }

    private fun row(key: String, title: String, cards: List<TvHomeCardUi>): TvHomeRowUi? {
        if (cards.isEmpty()) return null
        return TvHomeRowUi(key = key, title = title, cards = cards)
    }

    private fun List<TvHomeCardUi>.withoutPromoted(
        spotlight: TvHomeSpotlightUi?,
        source: TvHomeSpotlightSource
    ): List<TvHomeCardUi> {
        val promoted = spotlight?.takeIf { it.source == source } ?: return this
        return filterNot { it.id == promoted.id }
    }

    private fun recentlyAddedRow(libraryRow: HomeLibraryRow): TvHomeRowUi? {
        val cards = libraryRow.recentlyAdded.mapNotNull(::featuredCard)
        if (cards.isEmpty()) return null
        return TvHomeRowUi(
            key = "recent-${libraryRow.library.id}",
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
        val fraction = progress(item.positionSeconds, item.durationSeconds)
        val metadataParts = buildList {
            episodeLabel(item)?.let(::add)
            fraction?.let {
                add(context.getString(R.string.tvHome_progress, (it * 100f).roundToInt()))
            }
        }
        return TvHomeCardUi(
            id = item.id,
            title = title,
            kind = TvEntryKind.Item,
            subtitle = subtitle,
            metadata = metadataParts.takeIf { it.isNotEmpty() }?.joinToString(
                context.getString(R.string.tvCommon_listSeparator)
            ),
            progress = fraction,
            hasArtwork = hasArtwork(item.posterUrl, item.backdropUrl),
            posterPath = item.posterUrl.path(),
            backdropPath = item.backdropUrl.path()
        )
    }

    private fun episodeLabel(item: MediaItem): String? = when {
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

    private fun metadataLine(first: String?, second: String?): String? = listOfNotNull(
        first,
        second
    ).filter { it.isNotBlank() }
        .distinct()
        .takeIf { it.isNotEmpty() }
        ?.joinToString(context.getString(R.string.tvCommon_listSeparator))

    private fun isPlayable(item: MediaItem): Boolean = TvServerIds.isValid(item.id) &&
        item.missingSince == null &&
        item.albumId == null

    private fun isResumable(positionSeconds: Double?, durationSeconds: Double?): Boolean {
        val position = positionSeconds?.takeIf { it.isFinite() && it >= 0.0 } ?: return false
        val duration = durationSeconds?.takeIf { it.isFinite() && it > 0.0 } ?: return false
        return position > 0.0 && position < duration
    }

    private fun remainingMinutes(positionSeconds: Double?, durationSeconds: Double?): Int? {
        val position = positionSeconds?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
        val duration = durationSeconds?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val remainingSeconds = duration - position.coerceIn(0.0, duration)
        if (remainingSeconds <= 0.0) return null
        return ceil(remainingSeconds / 60.0).toInt().coerceAtLeast(1)
    }

    private fun progress(position: Double?, duration: Double?): Float? {
        if (position == null || duration == null) return null
        if (!position.isFinite() || !duration.isFinite() || duration <= 0.0) return null
        if (position < 0.0) return null
        return (position / duration).toFloat().coerceIn(0f, 1f)
    }

    private fun hasArtwork(posterUrl: String?, backdropUrl: String?): Boolean =
        !posterUrl.isNullOrBlank() || !backdropUrl.isNullOrBlank()

    private fun String?.cleaned(): String? = this?.trim()?.takeIf(String::isNotEmpty)

    private fun String?.path(): String? = cleaned()
}
