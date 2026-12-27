package agdesigns.elevatefitness.ai

import agdesigns.elevatefitness.data.PreferenceRepository
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.data.db.INITIAL_EXERCISE_DATA
import agdesigns.elevatefitness.data.db.WorkoutDatabase
import agdesigns.elevatefitness.data.db.computeWorkoutAchievements
import agdesigns.elevatefitness.data.db.entity.ExerciseRecord
import agdesigns.elevatefitness.data.db.entity.WorkoutPlan
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanDifficulty
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanGoal
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanSplit
import agdesigns.elevatefitness.data.db.entity.WorkoutProgram
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import agdesigns.elevatefitness.shared.SetType
import agdesigns.elevatefitness.utils.computeVolume
import agdesigns.elevatefitness.utils.generatePlan
import kotlinx.coroutines.flow.first
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.Duration.Companion.minutes
import agdesigns.elevatefitness.shared.minusDays

/** Realistic training histories to try the AI coach on, in a database of their own. */
class AiScenarios(
    private val db: WorkoutDatabase,
    private val repository: Repository,
    private val preferences: PreferenceRepository
) {
    private class Sets(
        val key: String,
        val sets: List<Pair<Int, Float>>,
        val tare: Float = 0f,
        val warmups: Int = 0,
        val duration: Boolean = false
    )

    private fun straight(key: String, sets: Int, reps: Int, weight: Float, tare: Float = 0f) =
        Sets(key, List(sets) { reps to weight }, tare)

    private val now: Instant = Clock.System.now()

    suspend fun seedExercises() = db.exerciseDao.insertAll(INITIAL_EXERCISE_DATA)

    private suspend fun program(name: String, planName: String = "My plan"): Long {
        val planId = db.workoutPlanDao.insert(WorkoutPlan(name = planName, creationDate = now.minusDays(200)))
        return db.workoutProgramDao.insert(WorkoutProgram(extPlanId = planId, orderInWorkoutPlan = 0, name = name))
    }

    private suspend fun workout(
        programId: Long,
        daysAgo: Long,
        exercises: List<Sets>,
        minutes: Long = 60,
        effort: Float = 60f,
        heartRate: Pair<Int, Int>? = null
    ): Long {
        val all = db.exerciseDao.getAllExercises().first().associateBy { it.nameResKey }
        val date = now.minusDays(daysAgo)
        val id = db.workoutRecordDao.insert(
            WorkoutRecord(
                extProgramId = programId,
                startDate = date,
                durationSeconds = minutes * 60,
                activeTimeSeconds = minutes * 24,
                intensityPercent = effort,
                calories = minutes * 6.5f,
                avgHeartRate = heartRate?.first,
                maxHeartRate = heartRate?.second,
                volume = exercises.sumOf {
                    if (it.duration) 0.0 else computeVolume(
                        it.sets.map { s -> s.second }, it.sets.map { s -> s.first },
                        it.tare, all.getValue(it.key).equipment, it.key
                    ).toDouble()
                }
            )
        )
        exercises.forEachIndexed { index, e ->
            db.exerciseRecordDao.insert(
                ExerciseRecord(
                    extExerciseId = all.getValue(e.key).exerciseId,
                    extWorkoutId = id,
                    extWorkoutExerciseId = 0,
                    exerciseInWorkout = index,
                    date = date + (index * 5).minutes,
                    reps = e.sets.map { it.first },
                    weights = e.sets.map { it.second },
                    variation = "",
                    variationResKey = "",
                    rest = e.sets.map { 90 },
                    tare = e.tare,
                    overriddenDurationBased = e.duration,
                    setTypes = e.sets.indices.map { if (it < e.warmups) SetType.WARMUP else SetType.NORMAL },
                    trackingResults = e.sets.map { null }
                )
            )
        }
        db.computeWorkoutAchievements(id, null)
        return id
    }

    private fun push(bench: Float, benchReps: List<Int>, incline: Float, triceps: Float) = listOf(
        Sets("exercise_bench_press_name", listOf(10 to 10f) + benchReps.map { it to bench }, 20f, warmups = 1),
        straight("exercise_dumbbell_bench_press_name", 3, 10, incline),
        straight("exercise_overhead_cable_triceps_extension_name", 3, 12, triceps)
    )

    /** Steady progress, records today. */
    suspend fun progress(): Long {
        val p = program("Push")
        listOf(28L to 20f, 21L to 22.5f, 14L to 25f, 7L to 27.5f).forEachIndexed { i, (days, w) ->
            workout(p, days, push(w, listOf(8, 8, 7), 18f + i, 15f + i), 55, 60f)
        }
        return workout(p, 0, push(30f, listOf(8, 8, 8), 22f, 20f), 58, 75f, 118 to 156)
    }

    /** For the screenshot of the Play Store: a good workout with a couple of records. */
    suspend fun showcase(): Long {
        val p = program("Push day")
        fun day(bench: Float, reps: List<Int>, incline: Int) = listOf(
            Sets("exercise_bench_press_name", reps.map { it to bench }, 20f),
            straight("exercise_dumbbell_bench_press_name", 3, incline, 24f),
            straight("exercise_overhead_cable_triceps_extension_name", 3, 12, 25f)
        )
        workout(p, 25, day(27.5f, listOf(8, 8, 8), 10), 61, 65f)
        for (days in listOf(22L, 18L, 15L, 11L)) workout(p, days, day(27.5f, listOf(8, 8, 8), 10), 62, 65f)
        workout(p, 7, day(27.5f, listOf(8, 8, 8), 10), 60, 65f)
        workout(p, 3, day(27.5f, listOf(8, 8, 8), 10), 63, 65f)
        return workout(p, 0, day(30f, listOf(8, 8, 8), 10), 64, 70f, 118 to 156)
    }

    /** Back after three weeks: lighter weights, fewer reps. */
    suspend fun decline(): Long {
        val p = program("Legs")
        fun legs(squat: Float, reps: List<Int>, press: Float) = listOf(
            Sets("exercise_squat_name", reps.map { it to squat }, 20f),
            straight("exercise_leg_press_name", 3, 10, press),
            straight("exercise_romanian_deadlift_name", 3, 8, squat - 10f, 20f)
        )
        workout(p, 38, legs(40f, listOf(6, 6, 6), 150f), 65)
        workout(p, 31, legs(42.5f, listOf(6, 6, 5), 155f), 66)
        workout(p, 22, legs(42.5f, listOf(6, 6, 6), 160f), 64)
        return workout(p, 0, legs(35f, listOf(6, 5, 4), 130f), 48, 90f)
    }

    /** Very first workout. */
    suspend fun firstEver(): Long = workout(
        program("Full body"), 0,
        listOf(
            straight("exercise_squat_name", 3, 10, 10f, 20f),
            straight("exercise_lat_pulldown_name", 3, 12, 35f),
            Sets("exercise_plank_name", List(3) { 30 to 0f }, 70f, duration = true)
        ), 40, 50f
    )

    /** Same weights and reps for weeks. */
    suspend fun plateau(): Long {
        val p = program("Pull")
        val pull = listOf(
            Sets("exercise_pullup_name", listOf(8 to 0f, 7 to 0f, 6 to 0f), 75f),
            straight("exercise_barbell_row_name", 3, 10, 20f, 20f),
            straight("exercise_dumbbell_curl_name", 3, 12, 12f)
        )
        listOf(28L, 21L, 14L, 7L).forEach { workout(p, it, pull, 50) }
        return workout(p, 0, pull, 52, 40f)
    }

    /** Many exercises, long prompt. */
    suspend fun long(): Long {
        val p = program("Full body A")
        val keys = listOf(
            "exercise_squat_name" to 20f, "exercise_bench_press_name" to 20f,
            "exercise_barbell_row_name" to 20f, "exercise_romanian_deadlift_name" to 20f,
            "exercise_lat_pulldown_name" to 0f, "exercise_leg_press_name" to 0f,
            "exercise_dumbbell_curl_name" to 0f, "exercise_cable_row_name" to 0f,
            "exercise_calf_raises_name" to 0f, "exercise_incline_bench_press_name" to 20f,
            "exercise_overhead_cable_triceps_extension_name" to 0f, "exercise_deadlift_name" to 20f
        )
        fun all(step: Int) = keys.mapIndexed { i, (key, tare) ->
            Sets(key, List(5) { s -> 12 - s to 15f + i + step * 2.5f + s * 2.5f }, tare)
        }
        for (week in 6 downTo 1) workout(p, week * 7L, all(6 - week), 110)
        return workout(p, 0, all(6), 115, 85f, 125 to 171)
    }

    suspend fun plan(goal: WorkoutPlanGoal, level: WorkoutPlanDifficulty, split: WorkoutPlanSplit): Long =
        generatePlan(repository, preferences, goal, level, split)
}
