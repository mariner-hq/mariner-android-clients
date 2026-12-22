package blue.mariner.mariner.account

import android.content.Context
import blue.mariner.mariner.R
import java.text.DateFormat
import java.text.DateFormatSymbols
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

/** Guarded localized number, duration, month and date formatting for account rows. */
internal class AccountFormatting(private val context: Context) {
    private val locale: Locale = context.resources.configuration.locales
        .takeIf { it.size() > 0 }
        ?.get(0)
        ?: Locale.getDefault()

    fun integer(value: Long): String {
        val safe = value.coerceAtLeast(0L)
        return try {
            NumberFormat.getIntegerInstance(locale).format(safe)
        } catch (_: IllegalArgumentException) {
            safe.toString()
        }
    }

    fun hours(seconds: Long): String {
        val safeSeconds = seconds.coerceAtLeast(0L)
        val hours = safeSeconds / SECONDS_PER_HOUR
        val formatted = if (!hours.isFinite() || hours < 0.0) {
            "0"
        } else {
            try {
                val format = NumberFormat.getNumberInstance(locale)
                format.maximumFractionDigits = if (hours >= 10.0) 0 else 1
                format.minimumFractionDigits = 0
                format.format(hours)
            } catch (_: IllegalArgumentException) {
                "0"
            }
        }
        return context.getString(R.string.account_hoursFormat, formatted)
    }

    fun dateTime(epochSeconds: Long): String? {
        val millis = epochMillis(epochSeconds) ?: return null
        return try {
            DateFormat.getDateTimeInstance(
                DateFormat.MEDIUM,
                DateFormat.SHORT,
                locale
            ).format(Date(millis))
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun dateTimeOrUnknown(epochSeconds: Long): String =
        dateTime(epochSeconds) ?: context.getString(R.string.account_unknownTime)

    fun month(monthKey: String): MonthLabel? {
        val parts = monthKey.trim().split("-")
        if (parts.size != 2) return null
        val year = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        if (year !in 1..9999 || month !in 1..12) return null
        return try {
            val symbols = DateFormatSymbols(locale)
            val shortNames = symbols.getShortMonths()
            val fullNames = symbols.getMonths()
            val monthText = shortNames.getOrNull(month - 1)
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?: parts[1]
            val fullMonth = fullNames.getOrNull(month - 1)
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?: monthText
            MonthLabel(short = monthText, full = "$fullMonth $year")
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun initials(displayName: String): String {
        val words = displayName.trim().split(WHITESPACE).filter(String::isNotEmpty)
        if (words.isEmpty()) return ""
        val first = firstCodePoint(words.first())
        val last = if (words.size > 1) firstCodePoint(words.last()) else ""
        return (first + last).uppercase(locale)
    }

    fun isActiveNow(lastSeenAt: Long, nowMillis: Long): Boolean {
        val lastSeenMillis = epochMillis(lastSeenAt) ?: return false
        val delta = nowMillis - lastSeenMillis
        return delta >= 0L && delta < ACTIVE_NOW_WINDOW_MILLIS
    }

    fun epochMillis(epochSeconds: Long): Long? {
        if (epochSeconds <= 0L || epochSeconds > MAX_EPOCH_SECONDS) return null
        return epochSeconds * MILLIS_PER_SECOND
    }

    private fun firstCodePoint(value: String): String = try {
        String(Character.toChars(value.codePointAt(0)))
    } catch (_: IllegalArgumentException) {
        ""
    }

    data class MonthLabel(val short: String, val full: String)

    private companion object {
        const val SECONDS_PER_HOUR = 3600.0
        const val MILLIS_PER_SECOND = 1000L
        const val ACTIVE_NOW_WINDOW_MILLIS = 90_000L
        const val MAX_EPOCH_SECONDS = 253_402_300_799L
        val WHITESPACE = Regex("\\s+")
    }
}
