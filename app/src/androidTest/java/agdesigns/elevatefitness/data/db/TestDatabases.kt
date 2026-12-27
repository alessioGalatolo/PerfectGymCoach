package agdesigns.elevatefitness.data.db

import agdesigns.elevatefitness.data.db.entity.ExerciseRecord
import agdesigns.elevatefitness.data.db.entity.WorkoutPlan
import agdesigns.elevatefitness.data.db.entity.WorkoutProgram
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import agdesigns.elevatefitness.shared.SetType
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Instant
import agdesigns.elevatefitness.shared.minusDays

/** Helpers shared by the database tests. They never touch the app's own database or preferences. */
object TestDatabases {
    val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    val latestVersion: Int
        get() = ALL_MIGRATIONS.last().endVersion

    /** Opens (creating or migrating) a database like the app does, but without the seeding callback. */
    fun open(name: String): WorkoutDatabase =
        Room.databaseBuilder(context, WorkoutDatabase::class.java, name)
            .addMigrations(*ALL_MIGRATIONS)
            .build()

    fun delete(name: String) {
        context.deleteDatabase(name)
    }

    /** A new, empty preferences store in its own file. Cancel [scope] when done. */
    fun dataStore(scope: CoroutineScope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope) {
            File(context.cacheDir, "test-${UUID.randomUUID()}.preferences_pb")
        }

    /**
     * Stores a finished workout with one exercise record of the built-in exercise [nameResKey]
     * and returns its id. The stored volume is [storedVolume], whatever the sets are.
     */
    suspend fun WorkoutDatabase.insertWorkout(
        nameResKey: String,
        reps: List<Int>,
        weights: List<Float>,
        tare: Float = 0f,
        storedVolume: Double = 0.0,
        date: Instant = Clock.System.now().minusDays(1)
    ): Long {
        val exercise = exerciseDao.getAllExercises().first().first { it.nameResKey == nameResKey }
        val planId = workoutPlanDao.insert(WorkoutPlan(name = "Test plan", creationDate = date))
        val programId = workoutProgramDao.insert(
            WorkoutProgram(extPlanId = planId, orderInWorkoutPlan = 0, name = "Test program")
        )
        val workoutId = workoutRecordDao.insert(
            WorkoutRecord(
                extProgramId = programId,
                startDate = date,
                durationSeconds = 3600,
                volume = storedVolume
            )
        )
        exerciseRecordDao.insert(
            ExerciseRecord(
                extExerciseId = exercise.exerciseId,
                extWorkoutId = workoutId,
                extWorkoutExerciseId = 0,
                exerciseInWorkout = 0,
                date = date,
                reps = reps,
                weights = weights,
                variation = "",
                variationResKey = "",
                rest = reps.map { 60 },
                tare = tare,
                overriddenDurationBased = false,
                setTypes = reps.map { SetType.NORMAL },
                trackingResults = reps.map { null }
            )
        )
        return workoutId
    }
}
