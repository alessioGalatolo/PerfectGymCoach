package agdesigns.elevatefitness.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlin.time.Clock
import kotlin.time.Instant


@Entity(tableName = "plan")
data class WorkoutPlan(
    @PrimaryKey(autoGenerate = true) val planId: Long = 0L,
    val name: String,
    val creationDate: Instant, // in millis; should be used to e.g. suggest to create new plan
    val currentProgram: Int = 0, // The index of the upcoming program after ordering
    val archived: Boolean = false,  // instead of deleting the plan
    // summary and guidelines written by the on-device model (Gemini Nano) for generated plans
    val aiSummary: String? = null,
    // choices the plan was generated with, null for plans not generated (or generated before v19)
    val generatedGoal: WorkoutPlanGoal? = null,
    val generatedDifficulty: WorkoutPlanDifficulty? = null,
)

data class WorkoutPlanUpdateProgram(
    val planId: Long,
    val currentProgram: Int
)

data class WorkoutPlanRename(
    val planId: Long,
    val name: String
)

data class ArchiveWorkoutPlan(
    val planId: Long,
    val archived: Boolean = true
)

// classes below are used when generating a plan
enum class WorkoutPlanGoal(val descResKey: String, val goalResKey: String){
    HYPERTROPHY("goals_hypertrophy_desc", "goals_hypertrophy"),
    STRENGTH("goals_strength_desc", "goals_strength"),
    ENDURANCE("goals_endurance_desc", "goals_endurance"),
    CARDIO("goals_cardio_desc", "goals_cardio");


}


// generated programs should be named with this + comma separated muscleResKeys
const val GENERATED_PLAN_PREFIX = "[GENERATED PLAN]"
fun getGeneratedPlanName(goalChoice: WorkoutPlanGoal, date: Instant): String {
    return GENERATED_PLAN_PREFIX + "/****/" + goalChoice.goalResKey + "/****/" + date.toEpochMilliseconds().toString()
}


fun getPlanGoal(name: String): WorkoutPlanGoal? =
    if (name.startsWith(GENERATED_PLAN_PREFIX)) {
        val noPrefix = name.removePrefix(GENERATED_PLAN_PREFIX)
        val parts = noPrefix.split("/****/")
        when (parts[1]) {
            "goals_hypertrophy" -> WorkoutPlanGoal.HYPERTROPHY
            "goals_strength" -> WorkoutPlanGoal.STRENGTH
            "goals_endurance" -> WorkoutPlanGoal.ENDURANCE
            "goals_cardio" -> WorkoutPlanGoal.CARDIO
            else -> null
        }
    } else null

fun getDuplicatePlanName(name: String): String {
    // we want internally store whether a plan is a copy. It will be rendered by getPlanDisplayName
    // we also keep track of copies of copies: /****/copy||||| where "|" represents one copy
    // if generated plan, do not add copy, just update the millis time
    if (name.startsWith(GENERATED_PLAN_PREFIX)) {
        val noPrefix = name.removePrefix(GENERATED_PLAN_PREFIX)
        val parts = noPrefix.split("/****/").toMutableList()
        val currentTimeMillis = Clock.System.now().toEpochMilliseconds()
        parts[2] = currentTimeMillis.toString()
        return GENERATED_PLAN_PREFIX + parts.joinToString("/****/")
    }
    if (name.contains("/****/copy"))
        return name.replace("/****/copy", "/****/copy|")
    return "$name/****/copy|"
}


enum class WorkoutPlanDifficulty(val expertiseResKey: String) {
    AUTO("plan_diff_guess"),
    BEGINNER("plan_diff_beginner"),
    INTERMEDIATE("plan_diff_intermediate"),
    ADVANCED("plan_diff_advanced");

}

enum class WorkoutPlanSplit(val splitResKey: String) {
    AUTO("splits_auto"),
    FULL_BODY("splits_fullbody"),
    PPL("splits_bro"),
    UPPER_LOWER("splits_upper_lower"),
    BRO("splits_gainz"),
    CUSTOM("splits_custom");

}