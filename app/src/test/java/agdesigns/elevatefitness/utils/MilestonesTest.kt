package agdesigns.elevatefitness.utils

import agdesigns.elevatefitness.data.db.entity.BodyWeight
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.time.Duration.Companion.hours
import agdesigns.elevatefitness.shared.toLocalDate
import agdesigns.elevatefitness.shared.plusDays
import agdesigns.elevatefitness.shared.minusDays

class MilestonesTest {
    private val start = LocalDateTime(2024, 3, 1, 18, 0).toInstant(TimeZone.currentSystemDefault())

    private fun workout(day: Int, volume: Double, durationSeconds: Long = 3600) =
        WorkoutRecord(extProgramId = 1, startDate = start.plusDays(day.toLong()), durationSeconds = durationSeconds, volume = volume)

    private fun weight(day: Int, kg: Float, hour: Int = 0) =
        BodyWeight(date = start.plusDays(day.toLong()) + hour.hours, weight = kg)

    @Test
    fun noFinishedWorkouts() {
        assertNull(computeMilestones(emptyList()))
        assertNull(computeMilestones(listOf(workout(0, 500.0, durationSeconds = 0))))
    }

    @Test
    fun milestonesHaveTheDateTheyWereReached() {
        // most recent first, as in the history, plus one never finished
        val workouts = (0 until 12).map { workout(it, 900.0) }.reversed() + workout(-5, 100.0, durationSeconds = 0)
        val milestones = computeMilestones(workouts)!!

        assertEquals(LocalDate(2024, 3, 1), milestones.firstWorkout)
        assertEquals(12.0, milestones.workouts.current, 0.0)
        assertEquals(
            listOf(Milestone(1.0, LocalDate(2024, 3, 1)), Milestone(10.0, LocalDate(2024, 3, 10))),
            milestones.workouts.reached
        )
        assertEquals(25.0, milestones.workouts.next, 0.0)
        assertEquals(2 / 15f, milestones.workouts.progress, 0.001f)
        // 1.000 kg with the second workout, 10.000 kg with the twelfth
        assertEquals(
            listOf(Milestone(1_000.0, LocalDate(2024, 3, 2)), Milestone(10_000.0, LocalDate(2024, 3, 12))),
            milestones.volume.reached
        )
        assertEquals(50_000.0, milestones.volume.next, 0.0)
    }

    @Test
    fun milestonesContinueAfterTheListedOnes() {
        assertEquals(listOf(1000, 1500, 2000), workoutCountMilestones().dropWhile { it < 1000 }.take(3).toList())
        assertEquals(
            listOf(1_000_000.0, 2_000_000.0),
            lifetimeVolumeMilestonesKg().dropWhile { it < 1_000_000.0 }.take(2).toList()
        )
    }

    @Test
    fun biggestWorkoutNeedsAVolume() {
        assertNull(computeMilestones(listOf(workout(0, 0.0)))!!.biggestWorkout)
        assertEquals(
            Milestone(800.0, LocalDate(2024, 3, 2)),
            computeMilestones(listOf(workout(0, 500.0), workout(1, 800.0), workout(2, 700.0)))!!.biggestWorkout
        )
    }

    @Test
    fun trendNeedsTwoDays() {
        assertNull(bodyWeightTrend(emptyList()))
        // a typo corrected right after
        assertNull(bodyWeightTrend(listOf(weight(0, 800f), weight(0, 80f, hour = 1))))
    }

    @Test
    fun trendComparesWithTheWeightOfAMonthBefore() {
        val trend = bodyWeightTrend(listOf(weight(0, 90f), weight(10, 84f), weight(30, 83f), weight(45, 82f)))!!
        // 30 days before day 45 the last known weight was the one of day 10
        assertEquals(start.plusDays(10).toLocalDate(), trend.since)
        assertEquals(-2f, trend.change, 0.001f)
        assertEquals(3, trend.points.size)
    }

    @Test
    fun trendStartsFromTheOldestIfTheHistoryIsShort() {
        val trend = bodyWeightTrend(listOf(weight(0, 80f), weight(7, 81f)))!!
        assertEquals(start.toLocalDate(), trend.since)
        assertEquals(1f, trend.change, 0.001f)
    }

    @Test
    fun backupReminder() {
        assertFalse(isBackupDue(null, workoutCount = 4, now = start))
        assertTrue(isBackupDue(null, workoutCount = 5, now = start))
        assertFalse(isBackupDue(start.minusDays(89), workoutCount = 50, now = start))
        assertTrue(isBackupDue(start.minusDays(91), workoutCount = 50, now = start))
    }
}
