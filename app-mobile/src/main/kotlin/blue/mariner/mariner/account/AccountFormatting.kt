package blue.mariner.mariner.account

import android.content.Context
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.ULocale
import blue.mariner.mariner.R
import java.text.DateFormat
import java.text.DateFormatSymbols
import java.text.NumberFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Guarded localized number, duration, relative time, month and date formatting. */
internal class AccountFormatting(private val context: Context) {
    private fun currentLocale(): Locale = context.resources.configuration.locales
        .takeIf { it.size() > 0 }
        ?.get(0)
        ?: Locale.getDefault()

    fun integer(value: Long): String {
        val safe = value.coerceAtLeast(0L)
        return try {
            NumberFormat.getIntegerInstance(currentLocale()).format(safe)
        } catch (_: IllegalArgumentException) {
            safe.toString()
        }
    }

    fun duration(seconds: Long): String {
        val safeSeconds = seconds.coerceAtLeast(0L)
        if (safeSeconds == 0L) {
            return context.getString(R.string.account_hoursFormat, "0")
        }
        if (safeSeconds < SECONDS_PER_MINUTE_INT) {
            return context.getString(R.string.account_secondsFormat, integer(safeSeconds))
        }
        if (safeSeconds < SECONDS_PER_HOUR_INT) {
            val minutes = safeSeconds / SECONDS_PER_MINUTE_INT
            val remainingSeconds = safeSeconds % SECONDS_PER_MINUTE_INT
            return if (remainingSeconds == 0L) {
                context.getString(R.string.account_minutesFormat, integer(minutes))
            } else {
                context.getString(
                    R.string.account_minutesSecondsFormat,
                    integer(minutes),
                    integer(remainingSeconds)
                )
            }
        }
        val hours = safeSeconds / SECONDS_PER_HOUR
        val formatted = if (!hours.isFinite() || hours < 0.0) {
            "0"
        } else {
            try {
                val format = NumberFormat.getNumberInstance(currentLocale())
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
                currentLocale()
            ).format(Date(millis))
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun dateTimeOrUnknown(epochSeconds: Long): String =
        dateTime(epochSeconds) ?: context.getString(R.string.account_unknownTime)

    fun relativeTime(epochSeconds: Long, nowMillis: Long): String? {
        val lastSeenMillis = epochMillis(epochSeconds) ?: return null
        val deltaMillis = lastSeenMillis - nowMillis
        val magnitudeMillis = abs(deltaMillis)
        val seconds = magnitudeMillis / MILLIS_PER_SECOND
        val direction = if (deltaMillis <= 0L) {
            RelativeDateTimeFormatter.Direction.LAST
        } else {
            RelativeDateTimeFormatter.Direction.NEXT
        }
        val unit: RelativeDateTimeFormatter.RelativeUnit
        val value: Double
        when {
            seconds < SECONDS_PER_MINUTE -> {
                unit = RelativeDateTimeFormatter.RelativeUnit.SECONDS
                value = wholeAtLeastOne(seconds)
            }
            seconds < SECONDS_PER_HOUR -> {
                unit = RelativeDateTimeFormatter.RelativeUnit.MINUTES
                value = wholeAtLeastOne(seconds / SECONDS_PER_MINUTE)
            }
            seconds < SECONDS_PER_DAY -> {
                unit = RelativeDateTimeFormatter.RelativeUnit.HOURS
                value = wholeAtLeastOne(seconds / SECONDS_PER_HOUR)
            }
            seconds < SECONDS_PER_WEEK -> {
                unit = RelativeDateTimeFormatter.RelativeUnit.DAYS
                value = wholeAtLeastOne(seconds / SECONDS_PER_DAY)
            }
            seconds < SECONDS_PER_MONTH -> {
                unit = RelativeDateTimeFormatter.RelativeUnit.WEEKS
                value = wholeAtLeastOne(seconds / SECONDS_PER_WEEK)
            }
            seconds < SECONDS_PER_YEAR -> {
                unit = RelativeDateTimeFormatter.RelativeUnit.MONTHS
                value = wholeAtLeastOne(seconds / SECONDS_PER_MONTH)
            }
            else -> {
                unit = RelativeDateTimeFormatter.RelativeUnit.YEARS
                value = wholeAtLeastOne(seconds / SECONDS_PER_YEAR)
            }
        }
        return try {
            val formatter = RelativeDateTimeFormatter.getInstance(
                ULocale.forLocale(currentLocale())
            )
            formatter.format(value, direction, unit)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun month(monthKey: String): MonthLabel? {
        val parts = monthKey.trim().split("-")
        if (parts.size != 2) return null
        val year = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        if (year !in 1..9999 || month !in 1..12) return null
        return try {
            val symbols = DateFormatSymbols(currentLocale())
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
        return (first + last).uppercase(currentLocale())
    }

    fun titleCase(value: String): String = value.replaceFirstChar { char ->
        if (char.isLowerCase()) char.titlecase(currentLocale()) else char.toString()
    }

    fun isActiveNow(lastSeenAt: Long, nowMillis: Long): Boolean {
        val lastSeenMillis = epochMillis(lastSeenAt) ?: return false
        val delta = nowMillis - lastSeenMillis
        return delta >= 0L && delta < ACTIVE_NOW_WINDOW_MILLIS
    }

    fun epochMillis(epochSeconds: Long): Long? {
        if (epochSeconds <= 0L || epochSeconds > MAX_EPOCH_SECONDS) return null
        return epochSeconds * MILLIS_PER_SECOND_LONG
    }

    private fun wholeAtLeastOne(value: Double): Double = value.toLong().coerceAtLeast(1L).toDouble()

    private fun firstCodePoint(value: String): String = try {
        String(Character.toChars(value.codePointAt(0)))
    } catch (_: IllegalArgumentException) {
        ""
    }

    data class MonthLabel(val short: String, val full: String)

    private companion object {
        const val SECONDS_PER_MINUTE_INT = 60L
        const val SECONDS_PER_HOUR_INT = 3600L
        const val SECONDS_PER_MINUTE = 60.0
        const val SECONDS_PER_HOUR = 3600.0
        const val SECONDS_PER_DAY = 86_400.0
        const val SECONDS_PER_WEEK = 604_800.0
        const val SECONDS_PER_MONTH = 2_592_000.0
        const val SECONDS_PER_YEAR = 31_536_000.0
        const val MILLIS_PER_SECOND = 1000.0
        const val MILLIS_PER_SECOND_LONG = 1000L
        const val ACTIVE_NOW_WINDOW_MILLIS = 90_000L
        const val MAX_EPOCH_SECONDS = 253_402_300_799L
        val WHITESPACE = Regex("\\s+")
    }
}
