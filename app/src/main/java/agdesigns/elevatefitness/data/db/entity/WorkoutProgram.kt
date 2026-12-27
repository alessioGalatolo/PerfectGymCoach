package agdesigns.elevatefitness.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.ForeignKey.Companion.CASCADE
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "program",
    foreignKeys = [ForeignKey(
        entity = WorkoutPlan::class,
        parentColumns = ["planId"],
        childColumns = ["extPlanId"],
        onDelete = CASCADE
    )],
    indices = [
        Index("extPlanId")
    ]
)
data class WorkoutProgram(
    @PrimaryKey(autoGenerate = true) val programId: Long = 0L,
    val extPlanId: Long?,
    val orderInWorkoutPlan: Int,
    val name: String
)

// generated programs should be named with this + comma separated muscleResKeys
const val GENERATED_PROGRAM_PREFIX = "[GENERATED PROGRAM] "
fun getGeneratedProgramName(muscles: List<Exercise.Muscle>): String {
    return GENERATED_PROGRAM_PREFIX + muscles.joinToString(", ") { it.muscleResKey }
}


/** Resource keys of the muscles trained by a generated program, empty if it is not generated (or renamed). */
fun getProgramMuscleKeys(name: String): Set<String> =
    if (name.startsWith(GENERATED_PROGRAM_PREFIX)) name.removePrefix(GENERATED_PROGRAM_PREFIX).split(", ").toSet()
    else emptySet()


data class WorkoutProgramRename(
    val programId: Long,
    val name: String
)

data class WorkoutProgramReorder(
    val programId: Long,
    val orderInWorkoutPlan: Int
)

data class RemovePlan(
    val programId: Long,
    val extPlanId: Long? = null
)