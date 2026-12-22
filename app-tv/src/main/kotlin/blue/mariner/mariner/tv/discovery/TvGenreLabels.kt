package blue.mariner.mariner.tv.discovery

import android.content.Context
import blue.mariner.mariner.core.api.Genre
import blue.mariner.mariner.tv.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject

/** Maps canonical server genre keys to localized TV labels with a safe fallback. */
class TvGenreLabels @Inject constructor(@ApplicationContext private val context: Context) {
    fun label(genre: Genre): String = label(genre.key, genre.name)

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
            val source = providerName ?: return context.getString(R.string.tvGenres_unknown)
            return displayFallback(source)
        }
        providerName?.let { value ->
            if (normalizedKey == null) {
                val words = value.split(Regex("[_\\-\\s]+"))
                    .filter(String::isNotEmpty)
                    .joinToString(" ")
                return displayFallback(words)
            }
            return displayFallback(value)
        }
        val source = rawKey.cleaned()?.let { raw ->
            raw.split(Regex("[_\\-\\s]+")).filter(String::isNotEmpty).joinToString(" ")
        } ?: return context.getString(R.string.tvGenres_unknown)
        return displayFallback(source)
    }

    private fun displayFallback(value: String): String {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return context.getString(R.string.tvGenres_unknown)
        if (trimmed != trimmed.lowercase(Locale.ROOT)) return trimmed
        return trimmed.split(Regex("\\s+"))
            .filter(String::isNotEmpty)
            .joinToString(" ") { word ->
                if (word.lowercase(Locale.ROOT) == "tv") {
                    "TV"
                } else {
                    word.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
                }
            }
    }

    private fun String?.cleaned(): String? = this?.trim()?.takeIf(String::isNotEmpty)

    private companion object {
        val CANONICAL_KEYS: Map<String?, Int> = mapOf(
            "action" to R.string.tvGenres_action,
            "action_adventure" to R.string.tvGenres_actionAdventure,
            "adventure" to R.string.tvGenres_adventure,
            "animation" to R.string.tvGenres_animation,
            "anime" to R.string.tvGenres_anime,
            "biography" to R.string.tvGenres_biography,
            "comedy" to R.string.tvGenres_comedy,
            "crime" to R.string.tvGenres_crime,
            "documentary" to R.string.tvGenres_documentary,
            "drama" to R.string.tvGenres_drama,
            "family" to R.string.tvGenres_family,
            "fantasy" to R.string.tvGenres_fantasy,
            "film_noir" to R.string.tvGenres_filmNoir,
            "history" to R.string.tvGenres_history,
            "horror" to R.string.tvGenres_horror,
            "kids" to R.string.tvGenres_kids,
            "music" to R.string.tvGenres_music,
            "musical" to R.string.tvGenres_musical,
            "mystery" to R.string.tvGenres_mystery,
            "news" to R.string.tvGenres_news,
            "reality" to R.string.tvGenres_reality,
            "romance" to R.string.tvGenres_romance,
            "science_fiction" to R.string.tvGenres_scienceFiction,
            "sci_fi" to R.string.tvGenres_scienceFiction,
            "scifi" to R.string.tvGenres_scienceFiction,
            "sci_fi_fantasy" to R.string.tvGenres_sciFiFantasy,
            "scifi_fantasy" to R.string.tvGenres_sciFiFantasy,
            "soap" to R.string.tvGenres_soap,
            "sport" to R.string.tvGenres_sport,
            "talk" to R.string.tvGenres_talk,
            "thriller" to R.string.tvGenres_thriller,
            "tv_movie" to R.string.tvGenres_tvMovie,
            "war" to R.string.tvGenres_war,
            "war_politics" to R.string.tvGenres_warPolitics,
            "western" to R.string.tvGenres_western,
            "suspense" to R.string.tvGenres_suspense,
            "mini_series" to R.string.tvGenres_miniSeries,
            "children" to R.string.tvGenres_children,
            "game_show" to R.string.tvGenres_gameShow
        )
    }
}
