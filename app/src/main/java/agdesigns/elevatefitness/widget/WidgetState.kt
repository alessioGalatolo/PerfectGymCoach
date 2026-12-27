package agdesigns.elevatefitness.widget

import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import agdesigns.elevatefitness.shared.grpc.Workout
import agdesigns.elevatefitness.utils.StreakWorkout
import agdesigns.elevatefitness.utils.calculateWeeklyStreaks
import kotlinx.datetime.LocalDate
import kotlinx.datetime.DayOfWeek
import agdesigns.elevatefitness.shared.toLocalDate
import agdesigns.elevatefitness.shared.previousOrSame

/** The upcoming program of the current plan. */
data class NextWorkout(
    val programId: Long,
    val name: String,
    val exerciseNames: List<String>
)

data class WeekProgress(
    val today: LocalDate,
    val weekStart: LocalDate,
    // days of this week with at least a workout
    val workoutDays: Set<LocalDate>,
    val workoutsDone: Int,
    // workouts needed to keep the streak
    val target: Int,
    // in weeks
    val currentStreak: Int
)

/** Everything the widgets show, both on the phone and on the watch. */
data class WidgetState(
    // null without a plan, or if the plan has no programs
    val nextWorkout: NextWorkout?,
    val workoutInProgress: Boolean,
    val week: WeekProgress
) {
    fun toProto(): Workout.WidgetData = Workout.WidgetData.newBuilder()
        .setNextProgramId(nextWorkout?.programId ?: 0L)
        .setNextProgramName(nextWorkout?.name.orEmpty())
        .addAllExerciseNames(nextWorkout?.exerciseNames.orEmpty())
        .setWorkoutInProgress(workoutInProgress)
        .setWeekStartEpochDay(week.weekStart.toEpochDays())
        .setWorkoutsThisWeek(week.workoutsDone)
        .setWeeklyTarget(week.target)
        .setCurrentStreak(week.currentStreak)
        .build()
}

/** Same rules as the streaks in the statistics, see [calculateWeeklyStreaks]. */
fun computeWeekProgress(
    workouts: List<WorkoutRecord>,
    programToPlan: Map<Long, Long>,
    planSizes: Map<Long, Int>,
    currentPlanId: Long?,
    firstDayOfWeek: DayOfWeek,
    today: LocalDate
): WeekProgress {
    val finished = workouts.filter { it.isFinished }.mapNotNull { workout ->
        workout.startDate?.let { StreakWorkout(it.toLocalDate(), programToPlan[workout.extProgramId]) }
    }
    val weekStart = today.previousOrSame(firstDayOfWeek)
    val thisWeek = finished.filter { it.date in weekStart..today }
    return WeekProgress(
        today = today,
        weekStart = weekStart,
        workoutDays = thisWeek.map { it.date }.toSet(),
        workoutsDone = thisWeek.size,
        target = currentPlanId?.let { planSizes[it] }?.coerceAtLeast(1) ?: 1,
        currentStreak = calculateWeeklyStreaks(
            workouts = finished,
            planSizes = planSizes,
            currentPlanId = currentPlanId,
            firstDayOfWeek = firstDayOfWeek,
            today = today
        ).current
    )
}
