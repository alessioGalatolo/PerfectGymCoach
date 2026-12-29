package agdesigns.elevatefitness.utils

import agdesigns.elevatefitness.data.db.entity.WorkoutPlan
import agdesigns.elevatefitness.data.db.entity.WorkoutProgram
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord

/**
 * The plan to select when none is, e.g., after restoring the database without the preferences: the
 * one of the latest finished workout, or the newest one. Archived plans are never selected.
 */
fun inferCurrentPlan(
    planPrograms: Map<WorkoutPlan, List<WorkoutProgram>>,
    workouts: List<WorkoutRecord>
): WorkoutPlan? {
    val activePlans = planPrograms.filterKeys { !it.archived }
    val programToPlan = activePlans.flatMap { (plan, programs) ->
        programs.map { it.programId to plan }
    }.toMap()
    return workouts
        .filter { it.isFinished && it.startDate != null && it.extProgramId in programToPlan }
        .maxByOrNull { it.startDate!! }
        ?.let { programToPlan[it.extProgramId] }
        ?: activePlans.keys.maxByOrNull { it.creationDate }
}
