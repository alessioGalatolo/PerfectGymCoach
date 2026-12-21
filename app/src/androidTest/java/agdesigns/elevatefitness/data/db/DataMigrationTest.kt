package agdesigns.elevatefitness.data.db

import agdesigns.elevatefitness.data.db.TestDatabases.insertWorkout
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Data migrations on a database already at the latest schema. */
@RunWith(AndroidJUnit4::class)
class DataMigrationTest {
    private val name = "data-migration-test"
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private lateinit var db: WorkoutDatabase
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var migrator: ExerciseDataMigrator

    @Before
    fun setUp() = runBlocking {
        TestDatabases.delete(name)
        db = TestDatabases.open(name)
        db.exerciseDao.insertAll(INITIAL_EXERCISE_DATA)
        dataStore = TestDatabases.dataStore(scope)
        migrator = ExerciseDataMigrator(TestDatabases.context, dataStore)
    }

    @After
    fun tearDown() {
        db.close()
        TestDatabases.delete(name)
        scope.cancel()
    }

    private suspend fun volumeOf(workoutId: Long) = db.workoutRecordDao.getRecord(workoutId).first()!!.volume

    @Test
    fun twoLoadExerciseVolumesAreRecomputed() = runBlocking {
        // cable crossover: one cable per hand, the volume used to count a single one
        val crossover = db.insertWorkout(
            "exercise_cable_crossover_name", listOf(10, 10), listOf(15f, 20f), storedVolume = 350.0
        )
        // other workouts keep their stored volume, even if it differs from the sets
        val cableRow = db.insertWorkout(
            "exercise_cable_row_name", listOf(10), listOf(50f), storedVolume = 123.0
        )
        migrator.markUpToDate()
        migrator.requireDataMigrationFrom(20)

        migrator.migrateExerciseData(db)

        assertEquals(700.0, volumeOf(crossover), 0.001)
        assertEquals(123.0, volumeOf(cableRow), 0.001)
        // running again (e.g. after restoring a backup) changes nothing
        migrator.requireDataMigrationFrom(20)
        migrator.migrateExerciseData(db)
        assertEquals(700.0, volumeOf(crossover), 0.001)
    }

    @Test
    fun upToDateDataIsNotMigrated() = runBlocking {
        val crossover = db.insertWorkout(
            "exercise_cable_crossover_name", listOf(10), listOf(15f), storedVolume = 150.0
        )
        migrator.markUpToDate()

        migrator.migrateExerciseData(db)

        assertEquals(150.0, volumeOf(crossover), 0.001)
    }
}
