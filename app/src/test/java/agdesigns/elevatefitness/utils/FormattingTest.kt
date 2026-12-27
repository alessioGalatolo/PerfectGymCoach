package agdesigns.elevatefitness.utils

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Locale
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.YearMonth
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** What is not tested here goes through Android classes (durations, compact numbers, full month and year). */
class FormattingTest {
    private lateinit var previousLocale: Locale
    private val date = LocalDate(2025, 8, 3)
    private val dateTime = LocalDateTime(2025, 8, 3, 18, 5).toInstant(TimeZone.currentSystemDefault())

    @Before
    fun setUp() {
        previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun tearDown() = Locale.setDefault(previousLocale)

    @Test
    fun datesInEnglish() {
        assertEquals("3 Aug", date.formatDayMonth())
        assertEquals("Aug 03", date.formatMonthDay())
        assertEquals("3 Aug 2025", date.formatDayMonthYear())
        assertEquals("3 Aug (2025)", date.formatDayMonthAndYear())
        assertEquals("3 Aug (25)", date.formatDayMonthAndShortYear())
        assertEquals("Aug", YearMonth(2025, 8).formatMonth())
        assertEquals("Aug 2025", YearMonth(2025, 8).formatMonthYear())
        assertEquals("August", YearMonth(2025, 8).formatFullMonth())
        assertEquals("Sun", date.formatWeekday())
        assertEquals("Sun 3", date.formatWeekdayAndDay())
        assertEquals("Sun, Aug 3, 18:05", dateTime.formatDateAndTime())
        assertEquals("Aug 3, 2025", date.formatDate())
        // newer versions of the locale data have a narrow no-break space
        assertEquals("6:05 PM", dateTime.formatTime().replace('\u202f', ' '))
        assertEquals("Aug", Month.AUGUST.shortName())
        assertEquals("A", Month.AUGUST.initial())
        assertEquals("S", DayOfWeek.SUNDAY.initial())
    }

    @Test
    fun datesFollowTheLanguage() {
        date.formatDayMonth()
        Locale.setDefault(Locale.ITALY)
        assertEquals("3 ago", date.formatDayMonth())
        assertEquals("Agosto", YearMonth(2025, 8).formatFullMonth())
        assertEquals("dom 3", date.formatWeekdayAndDay())
        assertEquals("3 ago 2025", date.formatDate())
        assertEquals("18:05", dateTime.formatTime())
        assertEquals("Sun 3", date.formatWeekdayAndDay(Locale.US))
    }

    @Test
    fun numbers() {
        assertEquals("1,234.5", formatNumber(1234.5f))
        assertEquals("80", formatNumber(80.0))
        assertEquals("1,234", formatNumber(1234.4, maxDecimals = 0))
        assertEquals("80.0", formatDecimals(80, 1))
        assertEquals("80", formatShortDecimal(80f))
        assertEquals("82.5", formatShortDecimal(82.5f))
        assertEquals("45%", formatPercent(0.45))
        Locale.setDefault(Locale.ITALY)
        assertEquals("1.234,5", formatNumber(1234.5f))
        assertEquals("80", formatShortDecimal(80f))
        assertEquals("82,5", formatShortDecimal(82.5f))
    }
}
