package agdesigns.elevatefitness.shared

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toKotlinDayOfWeek
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearsUntil
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Instant

/*
 * Moments are stored and passed around as [Instant]. Days, months and years only exist in a time
 * zone: here it is always the current one of the device.
 */

private val timeZone get() = TimeZone.currentSystemDefault()

fun today(): LocalDate = Clock.System.now().toLocalDate()

fun Instant.toLocalDateTime(): LocalDateTime = toLocalDateTime(timeZone)

fun Instant.toLocalDate(): LocalDate = toLocalDateTime().date

fun Instant.truncatedToSeconds(): Instant = Instant.fromEpochSeconds(epochSeconds)

// the time of the day stays the same, also when the clocks change

fun Instant.plusDays(days: Long): Instant = plus(days, DateTimeUnit.DAY, timeZone)

fun Instant.minusDays(days: Long): Instant = minus(days, DateTimeUnit.DAY, timeZone)

fun Instant.minusWeeks(weeks: Long): Instant = minus(weeks, DateTimeUnit.WEEK, timeZone)

fun Instant.minusMonths(months: Long): Instant = minus(months, DateTimeUnit.MONTH, timeZone)

fun Instant.minusYears(years: Long): Instant = minus(years, DateTimeUnit.YEAR, timeZone)

/** Full days between two moments: 0 if they are less than 24 hours apart, also over midnight. */
fun Instant.daysUntil(other: Instant): Int = daysUntil(other, timeZone)

fun Instant.yearsUntil(other: Instant): Int = yearsUntil(other, timeZone)

fun LocalDate.plusDays(days: Long): LocalDate = plus(days, DateTimeUnit.DAY)

fun LocalDate.minusDays(days: Long): LocalDate = minus(days, DateTimeUnit.DAY)

fun LocalDate.plusWeeks(weeks: Long): LocalDate = plus(weeks, DateTimeUnit.WEEK)

/** The date itself if it is a [day], otherwise the last one before it. */
fun LocalDate.previousOrSame(day: DayOfWeek): LocalDate =
    minusDays((dayOfWeek.isoDayNumber - day.isoDayNumber).mod(7).toLong())

/** The day weeks start from in the region of the user. */
fun firstDayOfWeek(): DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek.toKotlinDayOfWeek()
