package blue.mariner.mariner.core.api

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Bounded `Retry-After` parser.
 *
 * Accepts delta-seconds and the IMF-fixdate HTTP-date form. Negative values,
 * malformed dates and absurd delays are rejected or clamped so a hostile
 * header cannot overflow arithmetic or suspend reconnection indefinitely.
 */
internal const val MAX_RETRY_AFTER_SECONDS: Int = 3_600

internal fun parseRetryAfterSeconds(
    value: String?,
    nowMillis: Long = System.currentTimeMillis()
): Int? {
    val trimmed = value?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    if (trimmed.all { it in '0'..'9' }) {
        val seconds = parseBoundedDigits(trimmed) ?: return null
        return seconds.coerceAtMost(MAX_RETRY_AFTER_SECONDS.toLong()).toInt()
    }
    val dateMillis = parseHttpDateMillis(trimmed) ?: return null
    val deltaMillis = dateMillis - nowMillis
    if (deltaMillis <= 0L) return 0
    val deltaSeconds = deltaMillis / 1_000L
    return deltaSeconds.coerceAtMost(MAX_RETRY_AFTER_SECONDS.toLong()).toInt()
}

internal fun parseRetryAfterMillis(
    value: String?,
    nowMillis: Long = System.currentTimeMillis()
): Long? {
    val seconds = parseRetryAfterSeconds(value, nowMillis) ?: return null
    return seconds.toLong() * 1_000L
}

private fun parseBoundedDigits(digits: String): Long? {
    var total = 0L
    for (char in digits) {
        val digit = char - '0'
        if (total > (Long.MAX_VALUE - digit) / 10L) return Long.MAX_VALUE
        total = total * 10L + digit
    }
    return total
}

private fun parseHttpDateMillis(value: String): Long? {
    val formats = listOf(
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "EEEE, dd-MMM-yy HH:mm:ss zzz",
        "EEE MMM d HH:mm:ss yyyy"
    )
    for (pattern in formats) {
        val format = SimpleDateFormat(pattern, Locale.US).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("GMT")
        }
        val position = ParsePosition(0)
        val parsed: Date = format.parse(value, position) ?: continue
        if (position.index != value.length) continue
        return parsed.time
    }
    return null
}
