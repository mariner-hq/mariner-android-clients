package blue.mariner.mariner.theme

import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.design.MarinerThemeSnapshot

/**
 * Rating text visibility mirrors Web/Apple: kid profiles never show content
 * rating text and the active resolved theme's `showRatingText` capability can
 * hide it for every other profile.
 */
fun shouldShowRatingText(
    profileKind: String?,
    snapshot: MarinerThemeSnapshot = MarinerThemeRuntime.current
): Boolean {
    if (profileKind?.trim()?.lowercase() == "kid") return false
    return snapshot.capabilities.showRatingText
}
