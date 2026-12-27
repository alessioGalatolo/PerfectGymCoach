package agdesigns.elevatefitness.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import agdesigns.elevatefitness.shared.Equipment

/**
 * Achievement unlocked by a workout. Computed once, when the workout is finished, and never
 * recomputed: later workouts or edits to the history do not change it.
 */
@Entity(
    foreignKeys = [ForeignKey(
        entity = WorkoutRecord::class,
        parentColumns = ["workoutId"],
        childColumns = ["extWorkoutId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("extWorkoutId"), Index("extExerciseId")]
)
data class WorkoutAchievement(
    @PrimaryKey(autoGenerate = true) val achievementId: Long = 0L,
    val extWorkoutId: Long,
    val type: AchievementType,
    // null for achievements of the whole workout
    val extExerciseId: Long? = null,
    // unit depends on the type, see AchievementType
    val value: Double,
    // best value before this workout, null if there is nothing to compare to (e.g., milestones)
    val previousValue: Double? = null,
    // reps of the set for HEAVIEST_WEIGHT, weight (kg) of the set for REP_RECORD
    val secondaryValue: Double? = null,
)

enum class AchievementType(val isPersonalRecord: Boolean) {
    // kg, total load lifted in a single set (added weight only for body weight exercises)
    HEAVIEST_WEIGHT(true),
    // kg, best estimated one rep max (Epley)
    ESTIMATED_ONE_REP_MAX(true),
    // reps, most reps done with at least secondaryValue kg
    REP_RECORD(true),
    // kg, most volume lifted for the exercise in a single workout
    EXERCISE_VOLUME(true),
    // seconds, longest set of a duration based exercise
    LONGEST_DURATION(true),
    // kg, most volume lifted in a single workout
    WORKOUT_VOLUME(false),
    // kg, most volume lifted in a workout of this program
    PROGRAM_VOLUME(false),
    // number of workouts completed
    WORKOUT_COUNT(false),
    // kg, lifetime volume milestone reached
    LIFETIME_VOLUME(false),
    // weeks, new longest weekly streak
    LONGEST_STREAK(false);

}

data class WorkoutAchievementAndInfo(
    val achievementId: Long,
    val extWorkoutId: Long,
    val type: AchievementType,
    val extExerciseId: Long?,
    val value: Double,
    val previousValue: Double?,
    val secondaryValue: Double?,
    // exercise info, null for achievements of the whole workout
    val name: String?,
    val nameResKey: String?,
    val userDefined: Boolean?,
    val equipment: Equipment?,
)
