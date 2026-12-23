package blue.mariner.mariner.home

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.HomeLibraryRow
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.api.Show
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Maps the server home response into read-only, localized home sections. */
class HomeContentMapper @Inject constructor(@ApplicationContext private val context: Context) {
    fun map(response: HomeResponse): HomeContent {
        val recentlyAdded = response.recentlyAdded.mapNotNull(::libraryRow)
        val covers = recentlyAdded.associate { row ->
            row.libraryId to row.entries.firstNotNullOfOrNull { card ->
                card.posterPath ?: card.backdropPath
            }
        }
        return HomeContent(
            hasLibraries = response.libraries.isNotEmpty(),
            libraries = response.libraries.map { library ->
                library(library, covers[library.id])
            },
            featured = response.featured.mapNotNull(::entryCard),
            continueWatching = response.continueWatching.map(::mediaCard),
            upNext = response.upNext.map(::mediaCard),
            favorites = response.favorites.map(::mediaCard),
            recentlyAdded = recentlyAdded
        )
    }

    private fun library(library: MediaLibrary, coverPath: String?): HomeLibraryUi = HomeLibraryUi(
        id = library.id,
        name = library.name.cleaned() ?: unknownLibrary(),
        type = library.type,
        typeLabel = libraryTypeLabel(library.type),
        itemCount = library.itemCount,
        itemCountLabel = libraryCountLabel(library.type, library.itemCount),
        coverPath = coverPath
    )

    private fun libraryCountLabel(type: String, count: Int): String {
        val normalized = type.trim().lowercase()
        val isTv = normalized == "tv" || normalized == "show" || normalized == "series"
        val labelRes = if (isTv) R.string.browse_showCount else R.string.common_itemCount
        return context.getString(labelRes, count)
    }

    private fun libraryRow(row: HomeLibraryRow): HomeLibraryRowUi? {
        val entries = row.recentlyAdded.mapNotNull(::entryCard)
        if (entries.isEmpty()) return null
        return HomeLibraryRowUi(
            libraryId = row.library.id,
            title = row.library.name.cleaned() ?: unknownTitle(),
            typeLabel = libraryTypeLabel(row.library.type),
            entries = entries
        )
    }

    private fun libraryTypeLabel(type: String): String = when (type.trim().lowercase()) {
        "movie" -> context.getString(R.string.home_libraryTypeMovie)
        "tv", "show", "series" -> context.getString(R.string.home_libraryTypeTv)
        "music", "audio" -> context.getString(R.string.home_libraryTypeMusic)
        else -> context.getString(R.string.home_libraryTypeOther)
    }

    private fun entryCard(entry: LibraryEntry): HomeCard? {
        val kind = entry.kind.trim().lowercase()
        return when (kind) {
            "tv", "show", "series" -> entry.show?.let { show ->
                showCard(show, entry.episodeCount)
            } ?: entry.item?.let(::mediaCard)
            "music", "audio", "track", "song" -> entry.item?.let { item ->
                mediaCard(item, allowParty = false)
            } ?: entry.show?.let { show -> showCard(show, entry.episodeCount) }
            else -> entry.item?.let(::mediaCard) ?: entry.show?.let { show ->
                showCard(show, entry.episodeCount)
            }
        }
    }

    private fun mediaCard(item: MediaItem, allowParty: Boolean = true): HomeCard {
        val title = item.title.cleaned() ?: item.showTitle.cleaned() ?: unknownTitle()
        val showTitle = item.showTitle.cleaned()
        val subtitle = showTitle?.takeIf { it != title } ?: item.year?.toString()
        val eligible = allowParty &&
            item.id.isNotBlank() &&
            item.missingSince == null &&
            item.albumId == null
        return HomeCard(
            id = item.id,
            title = title,
            subtitle = subtitle,
            progress = progress(item.positionSeconds, item.durationSeconds),
            seasonNumber = item.seasonNumber,
            episodeNumber = item.episodeNumber,
            hasArtwork = hasArtwork(item.posterUrl, item.backdropUrl),
            destination = HomeCardDestination.Item,
            canStartParty = eligible,
            posterPath = item.posterUrl.cleaned(),
            backdropPath = item.backdropUrl.cleaned(),
            overview = item.overview.cleaned(),
            durationSeconds = item.durationSeconds?.takeIf { it.isFinite() && it > 0.0 },
            playable = allowParty && eligible,
            positionSeconds = item.positionSeconds?.takeIf { it.isFinite() && it >= 0.0 }
        )
    }

    private fun showCard(show: Show, episodeCount: Int?): HomeCard = HomeCard(
        id = show.id,
        title = show.title.cleaned() ?: unknownTitle(),
        subtitle = show.year?.toString(),
        episodeCount = episodeCount?.takeIf { it > 0 },
        hasArtwork = hasArtwork(show.posterUrl, show.backdropUrl),
        destination = HomeCardDestination.Show,
        canStartParty = false,
        posterPath = show.posterUrl.cleaned(),
        backdropPath = show.backdropUrl.cleaned(),
        overview = show.overview.cleaned(),
        playable = false
    )

    private fun unknownTitle(): String = context.getString(R.string.home_unknownTitle)

    private fun unknownLibrary(): String = context.getString(R.string.common_unknownLibrary)

    private fun String?.cleaned(): String? = this?.trim()?.takeIf(String::isNotEmpty)

    private fun hasArtwork(posterUrl: String?, backdropUrl: String?): Boolean =
        !posterUrl.isNullOrBlank() || !backdropUrl.isNullOrBlank()

    private fun progress(position: Double?, duration: Double?): Float? {
        if (position == null || duration == null) return null
        if (!position.isFinite() || !duration.isFinite() || duration <= 0.0) return null
        if (position < 0.0) return null
        return (position / duration).toFloat().coerceIn(0f, 1f)
    }
}
