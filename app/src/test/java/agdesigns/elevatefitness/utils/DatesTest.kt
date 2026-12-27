package agdesigns.elevatefitness.utils

import agdesigns.elevatefitness.data.db.entity.ExerciseRecordAndEquipment
import agdesigns.elevatefitness.shared.*
import agdesigns.elevatefitness.ui.screens.statistics.TimeFrame
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.toJavaDayOfWeek
import kotlinx.datetime.toJavaLocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/** The dates have to agree with java.time, also around the days when the clocks change. */
class DatesTest {
    private lateinit var previousZone: TimeZone
    private lateinit var previousLocale: Locale

    @Before
    fun setUp() {
        previousZone = TimeZone.getDefault()
        previousLocale = Locale.getDefault()
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(previousZone)
        Locale.setDefault(previousLocale)
    }

    private fun forRandomMoments(check: (Instant, Instant, ZoneId) -> Unit) {
        val random = Random(1)
        for (zone in listOf("Europe/Rome", "America/New_York", "Asia/Kolkata", "Pacific/Auckland", "UTC")) {
            TimeZone.setDefault(TimeZone.getTimeZone(zone))
            repeat(2_000) {
                // 2015 to 2035
                val start = random.nextLong(1_420_070_400_000, 2_051_222_400_000)
                val other = start + random.nextLong(0, 100L * 24 * 3600 * 1000)
                check(Instant.fromEpochMilliseconds(start), Instant.fromEpochMilliseconds(other), ZoneId.of(zone))
            }
        }
    }

    private fun Instant.java(zone: ZoneId) = toJavaInstant().atZone(zone)

    @Test
    fun arithmetic() = forRandomMoments { start, _, zone ->
        val expected = start.java(zone)
        assertEquals(expected.toLocalDate(), start.toLocalDate().toJavaLocalDate())
        assertEquals(expected.plusDays(40).toInstant(), start.plusDays(40).toJavaInstant())
        assertEquals(expected.minusDays(30).toInstant(), start.minusDays(30).toJavaInstant())
        assertEquals(expected.minusWeeks(8).toInstant(), start.minusWeeks(8).toJavaInstant())
        assertEquals(expected.minusMonths(1).toInstant(), start.minusMonths(1).toJavaInstant())
        assertEquals(expected.minusYears(1).toInstant(), start.minusYears(1).toJavaInstant())
        assertEquals(expected.withNano(0).toInstant(), start.truncatedToSeconds().toJavaInstant())
    }

    @Test
    fun differences() = forRandomMoments { start, end, zone ->
        assertEquals(ChronoUnit.DAYS.between(start.java(zone), end.java(zone)), start.daysUntil(end).toLong())
        val later = Instant.fromEpochMilliseconds(end.toEpochMilliseconds() + 25L * 365 * 24 * 3600 * 1000)
        assertEquals(ChronoUnit.YEARS.between(start.java(zone), later.java(zone)), start.yearsUntil(later).toLong())
    }

    @Test
    fun startOfTheWeek() = forRandomMoments { start, _, _ ->
        val date = start.toLocalDate()
        for (day in DayOfWeek.entries) assertEquals(
            date.toJavaLocalDate().with(TemporalAdjusters.previousOrSame(day.toJavaDayOfWeek())),
            date.previousOrSame(day).toJavaLocalDate()
        )
    }

    @Test
    fun weeksStartWhereTheUserExpects() {
        Locale.setDefault(Locale.US)
        assertEquals(DayOfWeek.SUNDAY, firstDayOfWeek())
        Locale.setDefault(Locale.ITALY)
        assertEquals(DayOfWeek.MONDAY, firstDayOfWeek())
    }

    @Test
    fun protoTimestamps() {
        val moment = Instant.fromEpochMilliseconds(1_782_000_123_456)
        assertEquals(moment, moment.toProtoTimestamp().toInstantOrNull())
        assertEquals(null, (null as Instant?).toProtoTimestamp().toInstantOrNull())
    }

    @Test
    fun volumeCharts() {
        Locale.setDefault(Locale.US)
        val now = Clock.System.now()
        val records = listOf(0L, 3L, 3L, 70L).map { record(now.minusDays(it)) }
        fun volumes(timeFrame: TimeFrame, days: Long) = generateVolumeProgressionData(
            records.filter { it.date > now.minusDays(days + 1) }, timeFrame, useImperialSystem = false
        )
        assertEquals(listOf(0f, 0f, 0f, 1000f, 0f, 0f, 500f), volumes(TimeFrame.WEEK, 6).map { it.second })
        // starts from the oldest record
        val month = volumes(TimeFrame.MONTH, 30)
        assertEquals(listOf(1000f, 0f, 0f, 500f), month.map { it.second })
        assertEquals(now.toLocalDate().formatDayMonth(), month.last().first)
        val year = volumes(TimeFrame.YEAR, 365)
        assertEquals(2000f, year.sumOf { it.second.toDouble() }.toFloat())
        assertEquals(500f, year.first().second)
        val months = ChronoUnit.MONTHS.between(
            now.minusDays(70).toLocalDate().toJavaLocalDate().withDayOfMonth(1),
            now.toLocalDate().toJavaLocalDate().withDayOfMonth(1)
        )
        assertEquals(months + 1, year.size.toLong())
        assertEquals(year.map { it.second }, volumes(TimeFrame.ALL_TIME, 365).map { it.second })
    }

    private fun record(date: Instant) = ExerciseRecordAndEquipment(
        recordId = 0, extExerciseId = 1, extWorkoutId = 1, extWorkoutExerciseId = 1, exerciseInWorkout = 0,
        date = date, reps = listOf(5), weights = listOf(100f), tare = 0f, variation = "", variationResKey = "",
        rest = listOf(60), equipment = Equipment.MACHINE, overriddenDurationBased = false,
        setTypes = listOf(SetType.NORMAL), trackingResults = listOf(null)
    )
}
