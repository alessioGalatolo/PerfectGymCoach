package agdesigns.elevatefitness.utils

import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import agdesigns.elevatefitness.shared.toLocalDate
import agdesigns.elevatefitness.shared.minusDays

data class Milestone(val value: Double, val reachedOn: LocalDate)

/** Progress on something that only grows, [reached] has the oldest milestone first. */
data class MilestoneTrack(val current: Double, val reached: List<Milestone>, val next: Double) {
    /** From the last milestone (0) to the next one (1) */
    val progress: Float
        get() {
            val previous = reached.lastOrNull()?.value ?: 0.0
            return ((current - previous) / (next - previous)).toFloat().coerceIn(0f, 1f)
        }
}

data class Milestones(
    val firstWorkout: LocalDate,
    val workouts: MilestoneTrack,
    val volume: MilestoneTrack, // kg
    val biggestWorkout: Milestone?, // kg, null if no workout has a volume
)

private fun milestoneTrack(
    totals: List<Pair<LocalDate, Double>>, // running total after each workout
    milestones: Sequence<Double>
): MilestoneTrack {
    val current = totals.last().second
    val reached = milestones.takeWhile { it <= current }.map { value ->
        Milestone(value, totals.first { it.second >= value }.first)
    }.toList()
    return MilestoneTrack(current, reached, next = milestones.first { it > current })
}

/**
 * Milestones reached with the finished workouts among [workouts], null if there is none. Based on
 * the workouts and not on the stored achievements, so that it always agrees with the history.
 */
fun computeMilestones(workouts: List<WorkoutRecord>): Milestones? {
    val finished = workouts.filter { it.isFinished && it.startDate != null }.sortedBy { it.startDate }
    if (finished.isEmpty()) return null
    val dates = finished.map { it.startDate!!.toLocalDate() }
    val volumes = finished.runningFold(0.0) { total, workout -> total + workout.volume }.drop(1)
    val biggest = finished.maxBy { it.volume }
    return Milestones(
        firstWorkout = dates.first(),
        workouts = milestoneTrack(
            dates.mapIndexed { index, date -> date to index + 1.0 },
            workoutCountMilestones().map { it.toDouble() }
        ),
        volume = milestoneTrack(dates.zip(volumes), lifetimeVolumeMilestonesKg()),
        biggestWorkout = if (biggest.volume > 0.0)
            Milestone(biggest.volume, biggest.startDate!!.toLocalDate())
        else null
    )
}

private const val BACKUP_REMINDER_DAYS = 90L
// with fewer workouts there is not much to lose yet
private const val BACKUP_REMINDER_MIN_WORKOUTS = 5

/** Whether to remind the user to back up, [lastBackup] is null if it was never done. */
fun isBackupDue(lastBackup: Instant?, workoutCount: Int, now: Instant = Clock.System.now()): Boolean =
    workoutCount >= BACKUP_REMINDER_MIN_WORKOUTS &&
            (lastBackup == null || lastBackup < now.minusDays(BACKUP_REMINDER_DAYS))
