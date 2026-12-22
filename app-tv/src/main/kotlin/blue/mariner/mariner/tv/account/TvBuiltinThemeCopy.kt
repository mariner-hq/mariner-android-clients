package blue.mariner.mariner.tv.account

import android.content.Context
import blue.mariner.mariner.core.api.ThemeSummaryResponse
import blue.mariner.mariner.tv.R

/** Localized copy for one built-in theme, or null for uploads and unknown ids. */
internal data class BuiltinThemeCopy(val name: String, val description: String)

internal fun builtinThemeCopy(context: Context, summary: ThemeSummaryResponse): BuiltinThemeCopy? {
    if (!summary.source.trim().equals("builtin", ignoreCase = true)) return null
    val nameRes = when (summary.id.trim()) {
        "mariner-dark" -> R.string.builtinThemes_marinerDarkName
        "mariner-light" -> R.string.builtinThemes_marinerLightName
        "kid" -> R.string.builtinThemes_kidName
        "high-contrast" -> R.string.builtinThemes_highContrastName
        "turtle" -> R.string.builtinThemes_turtleName
        "midnight-cinema" -> R.string.builtinThemes_midnightCinemaName
        "vaporwave" -> R.string.builtinThemes_vaporwaveName
        "forest" -> R.string.builtinThemes_forestName
        "paper" -> R.string.builtinThemes_paperName
        else -> return null
    }
    val descriptionRes = when (summary.id.trim()) {
        "mariner-dark" -> R.string.builtinThemes_marinerDarkDescription
        "mariner-light" -> R.string.builtinThemes_marinerLightDescription
        "kid" -> R.string.builtinThemes_kidDescription
        "high-contrast" -> R.string.builtinThemes_highContrastDescription
        "turtle" -> R.string.builtinThemes_turtleDescription
        "midnight-cinema" -> R.string.builtinThemes_midnightCinemaDescription
        "vaporwave" -> R.string.builtinThemes_vaporwaveDescription
        "forest" -> R.string.builtinThemes_forestDescription
        "paper" -> R.string.builtinThemes_paperDescription
        else -> return null
    }
    return BuiltinThemeCopy(
        name = context.getString(nameRes),
        description = context.getString(descriptionRes)
    )
}

internal fun themeOptionCopy(
    context: Context,
    summary: ThemeSummaryResponse
): Pair<String, String?> {
    builtinThemeCopy(context, summary)?.let { copy ->
        return copy.name to copy.description
    }
    return summary.name.trim() to summary.description?.trim()?.takeIf(String::isNotEmpty)
}
