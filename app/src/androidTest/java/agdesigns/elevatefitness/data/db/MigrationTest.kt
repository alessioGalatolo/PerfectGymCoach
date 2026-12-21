package agdesigns.elevatefitness.data.db

import agdesigns.elevatefitness.data.db.TestDatabases.latestVersion
import agdesigns.elevatefitness.shared.SetType
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Schema migrations (MIGRATION_x_y) and the data migrations that follow them
 * (ExerciseDataMigrator), from every exported schema in app/schemas.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        WorkoutDatabase::class.java
    )

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val names = mutableListOf<String>()

    private fun dbName(suffix: String) = "migration-test-$suffix".also { names += it }

    @After
    fun tearDown() {
        scope.cancel()
        names.forEach { TestDatabases.delete(it) }
    }

    @Test
    fun migrationsAreContiguous() {
        ALL_MIGRATIONS.forEachIndexed { index, migration ->
            assertEquals(index + 1, migration.startVersion)
            assertEquals(index + 2, migration.endVersion)
        }
        // a new schema version needs its migration
        val db = TestDatabases.open(dbName("fresh"))
        try {
            assertEquals(latestVersion, db.openHelper.writableDatabase.version)
        } finally {
            db.close()
        }
    }

    /**
     * Databases created with schema 13 have Exercise.suggestOnlyIfPerformed with DEFAULT false:
     * the table is rebuilt, keeping its rows and what refers to them.
     */
    @Test
    fun badDefaultOfVersion13IsRepaired() = runBlocking {
        val name = dbName("v13-default")
        helper.createDatabase(name, 13).use { db ->
            db.execSQL("INSERT INTO plan (planId, name, creationDate, currentProgram, archived) VALUES (1, 'Plan', 0, 0, 0)")
            db.execSQL("INSERT INTO program (programId, extPlanId, orderInWorkoutPlan, name) VALUES (1, 1, 0, 'Day A')")
            db.execSQL(
                "INSERT INTO Exercise (exerciseId, name, nameResKey, equipment, primaryMuscle, " +
                "secondaryMuscles, image, description, difficulty, probability, variations, " +
                "userDefined, needsMigration, suggestOnlyIfPerformed) VALUES (7, 'Mine', '', " +
                "'MACHINE', 'BACK', '', 0, '', 'INTERMEDIATE', 1.0, '', 1, 0, 1)"
            )
            db.execSQL(
                "INSERT INTO ProgramExercise (programExerciseId, extProgramId, extExerciseId, " +
                "orderInProgram, reps, rest, note, variation) VALUES (1, 1, 7, 0, '10', '60', '', '')"
            )
        }
        helper.runMigrationsAndValidate(name, latestVersion, true, *ALL_MIGRATIONS).close()

        val db = TestDatabases.open(name)
        try {
            val exercise = db.exerciseDao.getAllExercises().first().single()
            assertEquals(7L, exercise.exerciseId)
            assertTrue(exercise.suggestOnlyIfPerformed)
            assertTrue(exercise.userDefined)
            assertEquals(7L, db.programExerciseDao.getAll().single().extExerciseId)
        } finally {
            db.close()
        }
    }

    /** Every old schema migrates to the latest one, which matches the exported schema exactly. */
    @Test
    fun everyVersionMigratesToLatest() {
        for (version in 1 until latestVersion) {
            val name = dbName("v$version")
            helper.createDatabase(name, version).close()
            helper.runMigrationsAndValidate(name, latestVersion, true, *ALL_MIGRATIONS).close()
        }
    }

    /**
     * Data written by the very first version survives every schema migration and the data
     * migrations: old exercises are matched to the built-in ones by their English name (also
     * names changed since), and the user's plans and workouts are kept.
     */
    @Test
    fun dataFromVersion1SurvivesAllMigrations() = runBlocking {
        val name = dbName("v1-data")
        val date = 1_650_000_000_000L // millis, as stored by the converters
        helper.createDatabase(name, 1).use { db ->
            db.execSQL("INSERT INTO plan VALUES (1, 'My plan', $date, 0, 0)")
            db.execSQL("INSERT INTO program VALUES (1, 1, 0, 'Day A')")
            // a built-in exercise, one renamed since ('Pull up' is now 'Pull-up') and a custom one
            db.execSQL("INSERT INTO Exercise VALUES (1, 'Bench press', 'BARBELL', 'CHEST', '', 0, '', 'INTERMEDIATE', 1.0, '')")
            db.execSQL("INSERT INTO Exercise VALUES (2, 'Pull up', 'BODY_WEIGHT', 'BACK', '', 0, '', 'INTERMEDIATE', 1.0, '')")
            db.execSQL("INSERT INTO Exercise VALUES (3, 'My own exercise', 'MACHINE', 'BACK', '', 0, '', 'INTERMEDIATE', 1.0, '')")
            db.execSQL("INSERT INTO ProgramExercise VALUES (1, 1, 1, 0, '10,10', '60,60', 'a note', '', NULL)")
            db.execSQL("INSERT INTO WorkoutRecord VALUES (1, 1, $date, 'NORMAL_INTENSITY', 3600, 1700.0, 3000, 300.0)")
            db.execSQL("INSERT INTO WorkoutExercise VALUES (1, 1, 1, 1, 'Bench press', 0, '', 'BARBELL', 0, '10,10', '60,60', '', '', NULL)")
            db.execSQL("INSERT INTO ExerciseRecord VALUES (1, 1, 1, 0, $date, '10,8', '40.0,42.5', '', '60,60', 20.0)")
        }
        helper.runMigrationsAndValidate(name, latestVersion, true, *ALL_MIGRATIONS).close()

        val db = TestDatabases.open(name)
        try {
            ExerciseDataMigrator(TestDatabases.context, TestDatabases.dataStore(scope))
                .migrateExerciseData(db)

            val exercises = db.exerciseDao.getAllExercises().first()
            val bench = exercises.single { it.exerciseId == 1L }
            assertEquals("exercise_bench_press_name", bench.nameResKey)
            assertFalse(bench.userDefined)
            assertEquals("exercise_pullup_name", exercises.single { it.exerciseId == 2L }.nameResKey)
            val custom = exercises.single { it.exerciseId == 3L }
            assertTrue(custom.userDefined)
            assertEquals("My own exercise", custom.name)
            // the other built-in exercises are added, without duplicates
            assertEquals(
                INITIAL_EXERCISE_DATA.size + 1,
                exercises.size
            )
            assertEquals(exercises.size, exercises.map { it.nameResKey.ifEmpty { it.name } }.toSet().size)
            assertTrue(exercises.none { it.needsMigration })

            val workout = db.workoutRecordDao.getRecord(1).first()
            assertNotNull(workout)
            assertEquals(3600L, workout!!.durationSeconds)
            assertEquals(date, workout.startDate!!.toInstant().toEpochMilli())

            val record = db.exerciseRecordDao.getAll().single()
            assertEquals(listOf(10, 8), record.reps)
            assertEquals(listOf(40f, 42.5f), record.weights)
            assertEquals(20f, record.tare)
            assertEquals(listOf(SetType.NORMAL, SetType.NORMAL), record.setTypes)
            assertEquals(2, record.trackingResults.size)

            val programExercise = db.programExerciseDao.getAll().single()
            assertEquals("a note", programExercise.note)
            assertEquals(listOf(SetType.NORMAL, SetType.NORMAL), programExercise.setTypes)

            val workoutExercise = db.workoutExerciseDao.getAll().single()
            assertEquals("exercise_bench_press_name", workoutExercise.nameResKey)

            // achievements of the old workout are backfilled
            assertEquals(listOf(1L), db.workoutAchievementDao.getWorkoutIds())
        } finally {
            db.close()
        }
    }
}
