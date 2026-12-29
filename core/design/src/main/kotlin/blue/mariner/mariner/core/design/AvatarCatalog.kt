package blue.mariner.mariner.core.design

import java.util.Locale

/**
 * Built-in avatar art catalog matching the server shipped WebP manifest used
 * by Web and Apple. Unknown keys normalize to null and render initials.
 */
object AvatarCatalog {
    val portraitKeys: List<String> = listOf("38", "39")

    val crewKeys: List<String> = listOf(
        "1", "1-1", "1-2",
        "2", "2-1", "2-2",
        "3", "3-1", "3-2",
        "4", "4-1", "4-2",
        "5", "5-1", "5-2",
        "6", "6-1", "6-2",
        "7", "7-1", "7-2",
        "8", "8-1", "8-2",
        "9", "9-1", "9-2",
        "10", "10-1", "10-2",
        "11", "11-1",
        "12", "12-1", "12-2",
        "13", "13-1", "13-2",
        "14", "14-1", "14-2",
        "15", "15-1", "15-2",
        "16", "16-1",
        "17", "17-1",
        "18", "18-1",
        "19", "19-1",
        "20", "20-1",
        "21", "21-1",
        "22", "22-1",
        "23", "23-1",
        "24", "24-1",
        "25", "25-1",
        "26", "26-1",
        "27", "27-1",
        "28", "28-1",
        "29", "29-1",
        "30", "30-1",
        "31",
        "32", "33", "34", "35", "36", "37"
    )

    val keys: List<String> = portraitKeys + crewKeys

    fun normalizedKey(key: String?): String? {
        val trimmed = key?.trim()?.takeIf(String::isNotEmpty) ?: return null
        return trimmed.takeIf { keys.contains(it) }
    }

    fun pathFor(key: String?): String? = normalizedKey(key)?.let { "/avatars/$it.webp" }

    fun optionIndex(key: String?): Int = normalizedKey(key)?.let(keys::indexOf) ?: -1

    fun initialsFor(displayName: String, locale: Locale = Locale.getDefault()): String {
        val words = displayName.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        if (words.isEmpty()) return ""
        val first = firstCodePoint(words.first())
        val last = if (words.size > 1) firstCodePoint(words.last()) else ""
        return (first + last).uppercase(locale)
    }

    private fun firstCodePoint(value: String): String = try {
        String(Character.toChars(value.codePointAt(0)))
    } catch (_: IllegalArgumentException) {
        ""
    }
}
