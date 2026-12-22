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
        val labelRes = CANONICAL_KEYS[normalize(key)]
        if (labelRes != null) return context.getString(labelRes)
        return fallbackTitleCase(key, name)
    }

    private fun normalize(key: String?): String? = key
        ?.trim()
        ?.lowercase(Locale.ROOT)
        ?.replace('-', '_')
        ?.replace(' ', '_')
        ?.replace(Regex("_+"), "_")
        ?.trim('_')
        ?.takeIf { it.isNotEmpty() }

    private fun fallbackTitleCase(key: String?, name: String?): String {
        val source = key.cleaned() ?: name.cleaned()
            ?: return context.getString(R.string.genres_unknown)
        val locale = uiLocale()
        val words = source.split(Regex("[_\\-\\s]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (words.isEmpty()) return context.getString(R.string.genres_unknown)
        return words.joinToString(" ") { word ->
            val lower = word.lowercase(locale)
            lower.replaceFirstChar { it.titlecase(locale) }
        }
    }

    private fun uiLocale(): Locale {
        val locales = context.resources.configuration.locales
        return if (locales.size() > 0) locales[0] else Locale.getDefault()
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
            "western" to R.string.genres_western
        )
    }
}
