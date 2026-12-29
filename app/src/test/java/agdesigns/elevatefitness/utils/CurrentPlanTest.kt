package agdesigns.elevatefitness.utils

import agdesigns.elevatefitness.data.db.entity.WorkoutPlan
import agdesigns.elevatefitness.data.db.entity.WorkoutProgram
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.time.Instant

class CurrentPlanTest {
    private fun day(day: Int) = Instant.fromEpochSeconds(day * 86_400L)

    // the only program of a plan has the id of the plan times 10
    private fun plans(vararg plans: WorkoutPlan) = plans.associateWith {
        listOf(WorkoutProgram(it.planId * 10, it.planId, orderInWorkoutPlan = 0, name = ""))
    }

    private fun plan(id: Long, created: Int, archived: Boolean = false) =
        WorkoutPlan(planId = id, name = "", creationDate = day(created), archived = archived)

    private fun workout(planId: Long, day: Int, durationSeconds: Long = 3600) = WorkoutRecord(
        extProgramId = planId * 10, startDate = day(day), durationSeconds = durationSeconds
    )

    @Test
    fun planOfTheLatestWorkoutIsSelected() {
        val plans = plans(plan(1, created = 1), plan(2, created = 2), plan(3, created = 3))
        val workouts = listOf(workout(1, day = 5), workout(2, day = 7), workout(1, day = 6))
        assertEquals(2L, inferCurrentPlan(plans, workouts)?.planId)
    }

    @Test
    fun newestPlanIsSelectedWithoutWorkouts() {
        val plans = plans(plan(1, created = 1), plan(2, created = 3), plan(3, created = 2))
        assertEquals(2L, inferCurrentPlan(plans, emptyList())?.planId)
    }

    @Test
    fun unfinishedWorkoutsAreIgnored() {
        val plans = plans(plan(1, created = 1), plan(2, created = 2))
        val workouts = listOf(workout(1, day = 5), workout(2, day = 6, durationSeconds = 0))
        assertEquals(1L, inferCurrentPlan(plans, workouts)?.planId)
    }

    @Test
    fun archivedPlansAreNeverSelected() {
        val archived = plan(3, created = 3, archived = true)
        val workouts = listOf(workout(1, day = 5), workout(3, day = 6))
        val plans = plans(plan(1, created = 1), plan(2, created = 2), archived)
        assertEquals(1L, inferCurrentPlan(plans, workouts)?.planId)
        assertNull(inferCurrentPlan(plans(archived), workouts))
    }

    @Test
    fun nothingIsSelectedWithoutPlans() {
        assertNull(inferCurrentPlan(emptyMap(), emptyList()))
    }
}
