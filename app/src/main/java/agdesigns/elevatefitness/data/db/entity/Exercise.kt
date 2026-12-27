package agdesigns.elevatefitness.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import agdesigns.elevatefitness.shared.Equipment
import agdesigns.elevatefitness.shared.grpc.Workout
import androidx.health.connect.client.records.ExerciseSegment.Companion.EXERCISE_SEGMENT_TYPE_OTHER_WORKOUT

@Entity
data class Exercise(
    @PrimaryKey(autoGenerate = true)
    val exerciseId: Long = 0L,
    val name: String,
    @ColumnInfo(defaultValue = "")
    val nameResKey: String, // key of the string resource
    val equipment: Equipment,
    val primaryMuscle: Muscle,
    val secondaryMuscles: List<Muscle> = emptyList(),
    // only valid after Repository.resolveResources: ids change between builds, imageResKey is what counts
    val image: Int = 0,
    @ColumnInfo(defaultValue = "finish_workout")
    val imageResKey: String = "finish_workout",
    val description: String = "Description not available",
    @ColumnInfo(defaultValue = "description_not_available")
    val descriptionResKey: String = "description_not_available",
    val difficulty: ExerciseDifficulty = ExerciseDifficulty.INTERMEDIATE,
    val probability: Double = 1.0, // weight used when randomly selecting exercises
    val variations: List<String> = emptyList(),
    @ColumnInfo(defaultValue = "")
    val variationsResKeys: List<String> = emptyList(),
    @ColumnInfo(defaultValue = "0")
    val userDefined: Boolean = false,  // exercise was created by user
    @ColumnInfo(defaultValue = "1")  // This is set when adding a column in the migration, sets everything to true
    val needsMigration: Boolean = false, // this is set when adding an exercise, doesn't need migration
    @ColumnInfo(defaultValue = "0")
    val isDurationBased: Boolean = false, // e.g., plank, planche, etc.
    @ColumnInfo(defaultValue = "NOT_TRACKABLE")
    val wearRepTrackable: WearRepTrackable = WearRepTrackable.NOT_TRACKABLE,
    @ColumnInfo(defaultValue = "AGAINST_GRAVITY")
    val firstPhase: FirstPhase = FirstPhase.AGAINST_GRAVITY,
    @ColumnInfo(defaultValue = "38")
    val healthExerciseSegmentType: Int = EXERCISE_SEGMENT_TYPE_OTHER_WORKOUT,
    @ColumnInfo(defaultValue = "PRIMARY")
    val muscleRegion: MuscleRegion = MuscleRegion.PRIMARY,
    // exercises that set this to true will only be included in plan generation if already performed,
    // e.g., planche
    @ColumnInfo(defaultValue = "0")
    val suggestOnlyIfPerformed: Boolean = false,
) {


    enum class Muscle (val muscleResKey: String, val imageResKey: String){
        EVERYTHING("muscles_see_all", "full_body"), // Used when filtering by muscle to get everything
        ABS("muscles_abs", "abs"),
        BACK("muscles_back", "back"),
        BICEPS("muscles_biceps", "biceps"),
        CALVES("muscles_calves", "calves"),
        CHEST("muscles_chest", "chest"),
        GLUTES("muscles_glutes", "glutes"),
        HAMSTRINGS("muscles_hamstrings", "hamstrings"),
        QUADRICEPS("muscles_quadriceps", "quadriceps"),
        SHOULDERS("muscles_shoulders", "shoulders"),
        TRICEPS("muscles_triceps", "triceps");
        
    }

    enum class ExerciseDifficulty(val difficultyResKey: String){
        BEGINNER("difficulties_beginner"),
        INTERMEDIATE("difficulties_intermediate"),
        ADVANCED("difficulties_advanced");


    }

    // Whether reps and tempo can be auto-detected from the Wear OS watch accelerometer.
    enum class WearRepTrackable {
        // Rep detection not supported, i.e., wrist does *not* move during exercise (e.g. leg extension)
        NOT_TRACKABLE,
        // Wrist moves during exercise but also changes rotation (e.g., machine fly)
        // This is needed because we use gyro position to filter false positives
        ROTATION_MOVEMENT,
        // fully supported
        SUPPORTED;

        fun toProto(): Workout.WearRepTrackable = when (this) {
            NOT_TRACKABLE -> Workout.WearRepTrackable.NOT_TRACKABLE
            ROTATION_MOVEMENT -> Workout.WearRepTrackable.ROTATION_MOVEMENT
            SUPPORTED -> Workout.WearRepTrackable.SUPPORTED
        }
    }

    // This is used to improve the rep/tempo tracking from watch. There are from the watch perspective
    enum class FirstPhase {
        // first active phase is against gravity (watch moves away from earth) e.g. crunch, curls.
        AGAINST_GRAVITY,
        // first active phase is along gravity (watch moves towards ground) e.g. squats, skull crushers.
        ALONG_GRAVITY,
        // whole movement is parallel to the ground e.g., chest press, row.
        PARALLEL;

        fun toProto(): Workout.FirstPhase = when (this) {
            AGAINST_GRAVITY -> Workout.FirstPhase.AGAINST_GRAVITY
            ALONG_GRAVITY -> Workout.FirstPhase.ALONG_GRAVITY
            PARALLEL -> Workout.FirstPhase.PARALLEL
        }
    }

    // used to aid in automatic plan generation
    enum class MuscleRegion {
        PRIMARY,
        SECONDARY_ZONE_1,
        SECONDARY_ZONE_2,
        SECONDARY_ZONE_3;

        companion object {
            // abs
            val ABS = PRIMARY
            val OBLIQUES = SECONDARY_ZONE_1
            val LOWER_ABS = SECONDARY_ZONE_2
            val DEEP_CORE = SECONDARY_ZONE_3
            // back
            val LATS = PRIMARY
            val UPPER_BACK = SECONDARY_ZONE_1
            val LOWER_BACK = SECONDARY_ZONE_2
            // chest
            val MID_CHEST = PRIMARY
            val LOWER_CHEST = SECONDARY_ZONE_1
            val UPPER_CHEST = SECONDARY_ZONE_2
            // shoulder
            val SHOULDERS = PRIMARY
            val LATERAL_DELT = SECONDARY_ZONE_1
            val REAR_DELT = SECONDARY_ZONE_2

            val MUSCLE_TO_ZONES = mapOf(
                Muscle.ABS to listOf(ABS, OBLIQUES, LOWER_ABS, DEEP_CORE),
                Muscle.BACK to listOf(LATS, UPPER_BACK, LOWER_BACK),
                Muscle.CHEST to listOf(MID_CHEST, LOWER_CHEST, UPPER_CHEST),
                Muscle.SHOULDERS to listOf(SHOULDERS, LATERAL_DELT, REAR_DELT)
            ).withDefault { listOf(PRIMARY) }
        }
    }
}
