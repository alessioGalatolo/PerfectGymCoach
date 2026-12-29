package agdesigns.elevatefitness.widget

import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlinx.datetime.LocalDate
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import agdesigns.elevatefitness.shared.plusDays
import agdesigns.elevatefitness.shared.minusDays

class WeekProgressTest {
    private val monday = LocalDate(2026, 12, 21)

    private fun workout(date: LocalDate, durationSeconds: Long = 3600) = WorkoutRecord(
        extProgramId = 1,
        startDate = date.atTime(18, 0).toInstant(TimeZone.currentSystemDefault()),
        durationSeconds = durationSeconds
    )

    private fun progress(
        workouts: List<WorkoutRecord>,
        today: LocalDate,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        currentPlanId: Long? = 1
    ) = computeWeekProgress(
        workouts, mapOf(1L to 1L, 2L to 1L), mapOf(1L to 2), currentPlanId, firstDayOfWeek, today
    )

    @Test
    fun countsOnlyFinishedWorkoutsOfThisWeek() {
        val week = progress(
            listOf(
                workout(monday.minusDays(1)),
                workout(monday),
                workout(monday),
                workout(monday.plusDays(1), durationSeconds = 0) // not finished
            ),
            today = monday.plusDays(2)
        )
        assertEquals(monday, week.weekStart)
        assertEquals(2, week.workoutsDone)
        assertEquals(setOf(monday), week.workoutDays)
        assertEquals(2, week.target)
        assertEquals(1, week.currentStreak)
    }

    @Test
    fun weekStartsOnTheFirstDayOfTheLocale() {
        val week = progress(listOf(workout(monday.minusDays(1))), monday, DayOfWeek.SUNDAY)
        assertEquals(monday.minusDays(1), week.weekStart)
        assertEquals(1, week.workoutsDone)
    }

    @Test
    fun targetUsesTheSamePlanAsTheStreakWhenNoPlanIsSelected() {
        val week = progress(listOf(workout(monday)), monday, currentPlanId = null)

        assertEquals(1, week.workoutsDone)
        assertEquals(2, week.target)
        assertEquals(0, week.currentStreak)
    }

    @Test
    fun selectedPlanSetsTheTargetEvenBeforeTheFirstWorkout() {
        assertEquals(2, progress(emptyList(), monday).target)
    }

    @Test
    fun targetIsOneWithoutAPlan() {
        assertEquals(1, progress(emptyList(), monday, currentPlanId = null).target)
    }
}
