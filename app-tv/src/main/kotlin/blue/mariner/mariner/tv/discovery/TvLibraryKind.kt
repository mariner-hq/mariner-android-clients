package blue.mariner.mariner.tv.discovery

import androidx.annotation.StringRes
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.tv.R

/** Category labels, counts and navigation glyphs share the same server type aliases. */
internal enum class TvLibraryKind(@StringRes val label: Int, val icon: MarinerIcon) {
    Movies(R.string.tvHome_libraryTypeMovie, MarinerIcon.Movies),
    Shows(R.string.tvHome_libraryTypeTv, MarinerIcon.Television),
    Music(R.string.tvHome_libraryTypeMusic, MarinerIcon.Music),
    Other(R.string.tvHome_libraryTypeOther, MarinerIcon.Library);

    companion object {
        fun from(type: String): TvLibraryKind = when (type.trim().lowercase()) {
            "movie" -> Movies
            "tv", "show", "series" -> Shows
            "music", "audio" -> Music
            else -> Other
        }
    }
}
