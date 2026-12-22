package blue.mariner.mariner.discovery

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.Genre
import blue.mariner.mariner.core.api.GenreResponse
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject

/** Maps canonical genre keys to localized labels with a safe title-cased fallback. */
class GenreLabels @Inject constructor(@ApplicationContext private val context: Context) {
    fun label(genre: Genre): String = label(genre.key, genre.name)

    fun label(genre: GenreResponse): String = label(genre.key, genre.name)

    fun label(key: String?, name: String? = null): String {
        val normalizedKey = normalize(key)
        val labelRes = CANONICAL_KEYS[normalizedKey]
        if (labelRes != null) return context.getString(labelRes)
        return fallbackLabel(normalizedKey, key, name)
    }

    private fun normalize(key: String?): String? = key
        ?.trim()
        ?.lowercase(Locale.ROOT)
        ?.replace('-', '_')
        ?.replace(' ', '_')
        ?.replace(Regex("_+"), "_")
        ?.trim('_')
        ?.takeIf { it.isNotEmpty() }

    private fun fallbackLabel(normalizedKey: String?, rawKey: String?, name: String?): String {
        val providerName = name.cleaned()
        if (normalizedKey != null && normalizedKey.startsWith("open_")) {
            val source = providerName ?: return context.getString(R.string.genres_unknown)
            return displayFallback(source)
        }
        providerName?.let { name ->
            if (normalizedKey == null) {
                val words = name.split(Regex("[_\\-\\s]+"))
                    .filter(String::isNotEmpty)
                    .joinToString(" ")
                return displayFallback(words)
            }
            return displayFallback(name)
        }
        val source = rawKey.cleaned()?.let { raw ->
            raw.split(Regex("[_\\-\\s]+")).filter(String::isNotEmpty).joinToString(" ")
        } ?: return context.getString(R.string.genres_unknown)
        return displayFallback(source)
    }

    /** Matches Web `genreLabel`: only all-lowercase labels get title-cased. */
    private fun displayFallback(value: String): String {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return context.getString(R.string.genres_unknown)
        if (trimmed != trimmed.lowercase(Locale.ROOT)) return trimmed
        return trimmed.split(Regex("\\s+"))
            .filter(String::isNotEmpty)
            .joinToString(" ") { word ->
                if (word.lowercase(Locale.ROOT) == "tv") {
                    "TV"
                } else {
                    word.lowercase(Locale.ROOT)
                        .replaceFirstChar { it.titlecase(Locale.ROOT) }
                }
            }
    }

    private fun String?.cleaned(): String? = this?.trim()?.takeIf(String::isNotEmpty)

    private companion object {
        val CANONICAL_KEYS: Map<String, Int> = mapOf(
            "action" to R.string.genres_action,
            "action_adventure" to R.string.genres_actionAdventure,
            "adventure" to R.string.genres_adventure,
            "animation" to R.string.genres_animation,
            "anime" to R.string.genres_anime,
            "biography" to R.string.genres_biography,
            "comedy" to R.string.genres_comedy,
            "crime" to R.string.genres_crime,
            "documentary" to R.string.genres_documentary,
            "drama" to R.string.genres_drama,
            "family" to R.string.genres_family,
            "fantasy" to R.string.genres_fantasy,
            "film_noir" to R.string.genres_filmNoir,
            "history" to R.string.genres_history,
            "horror" to R.string.genres_horror,
            "kids" to R.string.genres_kids,
            "music" to R.string.genres_music,
            "musical" to R.string.genres_musical,
            "mystery" to R.string.genres_mystery,
            "news" to R.string.genres_news,
            "reality" to R.string.genres_reality,
            "romance" to R.string.genres_romance,
            "science_fiction" to R.string.genres_scienceFiction,
            "sci_fi" to R.string.genres_scienceFiction,
            "scifi" to R.string.genres_scienceFiction,
            "sci_fi_fantasy" to R.string.genres_sciFiFantasy,
            "scifi_fantasy" to R.string.genres_sciFiFantasy,
            "soap" to R.string.genres_soap,
            "sport" to R.string.genres_sport,
            "talk" to R.string.genres_talk,
            "thriller" to R.string.genres_thriller,
            "tv_movie" to R.string.genres_tvMovie,
            "war" to R.string.genres_war,
            "war_politics" to R.string.genres_warPolitics,
            "western" to R.string.genres_western,
            "suspense" to R.string.genres_suspense,
            "mini_series" to R.string.genres_miniSeries,
            "children" to R.string.genres_children,
            "game_show" to R.string.genres_gameShow
        )
    }
}
