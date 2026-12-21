package blue.mariner.mariner.home

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.HomeLibraryRow
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.Show
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Maps the server home response into read-only, localized home sections. */
class HomeContentMapper @Inject constructor(@ApplicationContext private val context: Context) {
    fun map(response: HomeResponse): HomeContent = HomeContent(
        hasLibraries = response.libraries.isNotEmpty(),
        featured = response.featured.mapNotNull(::entryCard),
        continueWatching = response.continueWatching.map(::mediaCard),
        upNext = response.upNext.map(::mediaCard),
        favorites = response.favorites.map(::mediaCard),
        recentlyAdded = response.recentlyAdded.mapNotNull(::libraryRow)
    )

    private fun libraryRow(row: HomeLibraryRow): HomeLibraryRowUi? {
        val entries = row.recentlyAdded.mapNotNull(::entryCard)
        if (entries.isEmpty()) return null
        return HomeLibraryRowUi(
            libraryId = row.library.id,
            title = row.library.name,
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

    private fun entryCard(entry: LibraryEntry): HomeCard? = when (entry.kind.trim().lowercase()) {
        "tv", "show", "series" -> entry.show?.let(::showCard) ?: entry.item?.let(::mediaCard)
        else -> entry.item?.let(::mediaCard) ?: entry.show?.let(::showCard)
    }

    private fun mediaCard(item: MediaItem): HomeCard {
        val title = item.title?.trim()?.takeIf(String::isNotEmpty)
            ?: item.showTitle?.trim()?.takeIf(String::isNotEmpty)
            ?: item.id
        val showTitle = item.showTitle?.trim()?.takeIf(String::isNotEmpty)
        val subtitle = showTitle?.takeIf { it != title } ?: item.year?.toString()
        return HomeCard(
            id = item.id,
            title = title,
            subtitle = subtitle,
            progress = progress(item.positionSeconds, item.durationSeconds),
            seasonNumber = item.seasonNumber,
            episodeNumber = item.episodeNumber
        )
    }

    private fun showCard(show: Show): HomeCard = HomeCard(
        id = show.id,
        title = show.title,
        subtitle = show.year?.toString()
    )

    private fun progress(position: Double?, duration: Double?): Float? {
        if (position == null || duration == null) return null
        if (!position.isFinite() || !duration.isFinite() || duration <= 0.0) return null
        if (position < 0.0) return null
        return (position / duration).toFloat().coerceIn(0f, 1f)
    }
}
