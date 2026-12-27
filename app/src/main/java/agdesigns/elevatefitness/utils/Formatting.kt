package agdesigns.elevatefitness.utils

import android.icu.text.CompactDecimalFormat
import android.text.format.DateFormat
import android.text.format.DateUtils
import agdesigns.elevatefitness.shared.toLocalDateTime
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toJavaDayOfWeek
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalDateTime
import kotlinx.datetime.toJavaMonth
import kotlinx.datetime.toJavaYearMonth
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.TemporalAccessor
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Instant

/*
 * Dates and numbers as shown to the user, in their language. All the formatting that depends on the
 * platform is here, kotlinx-datetime does not know the names of months and days in other languages.
 */

// creating a formatter is slow, and charts and lists format on every frame
private val formatters = ConcurrentHashMap<Pair<String, Locale>, DateTimeFormatter>()

private fun TemporalAccessor.format(pattern: String, locale: Locale = Locale.getDefault()): String =
    formatters.getOrPut(pattern to locale) { DateTimeFormatter.ofPattern(pattern, locale) }.format(this)

private fun LocalDate.format(pattern: String, locale: Locale = Locale.getDefault()): String =
    toJavaLocalDate().format(pattern, locale)

private fun YearMonth.format(pattern: String): String = toJavaYearMonth().format(pattern)

/** E.g., "30 Aug" */
fun LocalDate.formatDayMonth(): String = format("d MMM")

/** E.g., "Aug 30" */
fun LocalDate.formatMonthDay(): String = format("MMM dd")

/** E.g., "30 Aug 2025" */
fun LocalDate.formatDayMonthYear(): String = format("d MMM yyyy")

/** E.g., "30 Aug (2025)" */
fun LocalDate.formatDayMonthAndYear(): String = format("d MMM (yyyy)")

/** E.g., "30 Aug (25)" */
fun LocalDate.formatDayMonthAndShortYear(): String = format("d MMM (yy)")

/** E.g., "Aug" */
fun YearMonth.formatMonth(): String = format("MMM")

/** E.g., "Aug 2025" */
fun YearMonth.formatMonthYear(): String = format("MMM yyyy")

/** E.g., "Sun" */
fun LocalDate.formatWeekday(): String = format("EEE")

/** E.g., "Sun 30" */
fun LocalDate.formatWeekdayAndDay(locale: Locale = Locale.getDefault()): String = format("EEE d", locale)

/** E.g., "Sat, Aug 30, 18:05" */
fun Instant.formatDateAndTime(): String = toLocalDateTime().toJavaLocalDateTime().format("EEE, MMM d, HH:mm")

/** The usual date of the language, e.g., "Aug 30, 2025" */
fun LocalDate.formatDate(): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(toJavaLocalDate())

/** The usual time of the language, e.g., "6:05 PM" */
fun Instant.formatTime(locale: Locale = Locale.getDefault()): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(toLocalDateTime().toJavaLocalDateTime())

/** E.g., "August 2025" */
fun LocalDate.formatFullMonthYear(): String {
    val locale = Locale.getDefault()
    return format(DateFormat.getBestDateTimePattern(locale, "MMMMyyyy"), locale)
}

/** E.g., "August", also in languages that write months differently on their own */
fun YearMonth.formatFullMonth(): String = format("LLLL").replaceFirstChar { it.titlecase() }

/** E.g., "Aug", also in languages that write months differently on their own */
fun Month.shortName(locale: Locale = Locale.getDefault()): String =
    toJavaMonth().getDisplayName(TextStyle.SHORT_STANDALONE, locale)

/** E.g., "A", also in languages that write months differently on their own */
fun Month.initial(locale: Locale = Locale.getDefault()): String =
    toJavaMonth().getDisplayName(TextStyle.NARROW_STANDALONE, locale)

/** E.g., "S" */
fun DayOfWeek.initial(locale: Locale = Locale.getDefault()): String =
    toJavaDayOfWeek().getDisplayName(TextStyle.NARROW, locale)

/** E.g., "1:02:03" or "02:03" */
fun formatDuration(seconds: Long): String = DateUtils.formatElapsedTime(seconds)

/** With thousands separators and only the decimals that are needed, e.g., "1,234.5" */
fun formatNumber(value: Number, maxDecimals: Int = 1): String =
    NumberFormat.getNumberInstance().apply { maximumFractionDigits = maxDecimals }.format(value)

/** Always with the same [decimals], e.g., "80.0" */
fun formatDecimals(value: Number, decimals: Int): String = "%.${decimals}f".format(value.toDouble())

/** Up to one decimal and no thousands separators, e.g., "80" or "82.5" */
fun formatShortDecimal(value: Number): String =
    formatDecimals(value, 1).removeSuffix(".0").removeSuffix(",0")

/** E.g., "310K" */
fun formatCompactNumber(value: Number): String =
    CompactDecimalFormat.getInstance(Locale.getDefault(), CompactDecimalFormat.CompactStyle.SHORT).format(value)

/** [fraction] is between 0 and 1, e.g., "45%" */
fun formatPercent(fraction: Double): String = NumberFormat.getPercentInstance().format(fraction)
