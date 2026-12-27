package agdesigns.elevatefitness.data.db

import agdesigns.elevatefitness.utils.nameResource
import kotlin.math.max
import kotlin.math.min
import agdesigns.elevatefitness.data.dataStore
import agdesigns.elevatefitness.data.db.entity.Exercise
import agdesigns.elevatefitness.data.db.dao.ExerciseDao
import agdesigns.elevatefitness.data.db.entity.ExerciseRecord
import agdesigns.elevatefitness.data.db.dao.ExerciseRecordDao
import agdesigns.elevatefitness.data.db.entity.ProgramExercise
import agdesigns.elevatefitness.data.db.dao.ProgramExerciseDao
import agdesigns.elevatefitness.data.db.entity.WorkoutExercise
import agdesigns.elevatefitness.data.db.dao.WorkoutExerciseDao
import agdesigns.elevatefitness.data.db.entity.WorkoutPlan
import agdesigns.elevatefitness.data.db.dao.WorkoutPlanDao
import agdesigns.elevatefitness.data.db.entity.WorkoutProgram
import agdesigns.elevatefitness.data.db.dao.WorkoutProgramDao
import agdesigns.elevatefitness.data.db.dao.WorkoutRecordDao
import agdesigns.elevatefitness.data.db.dao.WorkoutAchievementDao
import agdesigns.elevatefitness.data.db.dao.BodyWeightDao
import agdesigns.elevatefitness.data.db.dao.GymDao
import agdesigns.elevatefitness.data.db.entity.BodyWeight
import agdesigns.elevatefitness.data.db.entity.Gym
import agdesigns.elevatefitness.data.db.entity.WorkoutAchievement
import agdesigns.elevatefitness.data.db.entity.UpdateExerciseRecordSetTypes
import agdesigns.elevatefitness.shared.SetType
import agdesigns.elevatefitness.data.db.entity.UpdateProgramExerciseSetTypes
import agdesigns.elevatefitness.data.db.entity.WorkoutExerciseUpdateSetTypes
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import agdesigns.elevatefitness.utils.getVariation
import agdesigns.elevatefitness.utils.computeVolume
import agdesigns.elevatefitness.utils.getLocalizedString
import agdesigns.elevatefitness.utils.isTwoLoadExercise
import android.content.Context
import agdesigns.elevatefitness.utils.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale

@Database(
    entities =
    [
        WorkoutPlan::class,
        WorkoutProgram::class,
        ProgramExercise::class,
        ExerciseRecord::class,
        WorkoutRecord::class,
        WorkoutExercise::class,
        Exercise::class,
        WorkoutAchievement::class,
        Gym::class,
        BodyWeight::class
    ],
    version = 21,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class WorkoutDatabase: RoomDatabase() {
    abstract val workoutPlanDao: WorkoutPlanDao
    abstract val workoutProgramDao: WorkoutProgramDao
    abstract val programExerciseDao: ProgramExerciseDao
    abstract val exerciseRecordDao: ExerciseRecordDao
    abstract val workoutRecordDao: WorkoutRecordDao
    abstract val exerciseDao: ExerciseDao
    abstract val workoutExerciseDao: WorkoutExerciseDao
    abstract val workoutAchievementDao: WorkoutAchievementDao
    abstract val gymDao: GymDao
    abstract val bodyWeightDao: BodyWeightDao

    companion object {

        // For Singleton instantiation
        @Volatile
        private var instance: WorkoutDatabase? = null

        fun getInstance(context: Context, scope: CoroutineScope): WorkoutDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context,
                    WorkoutDatabase::class.java,
                    "workout-database"
                ).addCallback(object : Callback() {
                    // onOpen always follows onCreate
                    private var created = false

                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        created = true
                    }

                    override fun onOpen(db: SupportSQLiteDatabase) {
                        val freshlyCreated = created
                        created = false
                        // Pre-populate a new db, otherwise check if migration is needed.
                        // Done in the same coroutine: a migration running alongside the seeding
                        // would insert every exercise a second time
                        checkAndPerformDataMigration(context, freshlyCreated)
                    }
                }).addMigrations(*ALL_MIGRATIONS)
                    .build()
                    .also { instance = it }
            }
        }

        private fun checkAndPerformDataMigration(context: Context, freshlyCreated: Boolean) {
            CoroutineScope(Dispatchers.IO).launch {
                val database = getInstance(context, this@launch)

                // Perform data migration with context access
                val migrator = ExerciseDataMigrator(context)
                if (freshlyCreated) {
                    database.exerciseDao.insertAll(INITIAL_EXERCISE_DATA)
                    // seeded with the latest data, no migration needed
                    migrator.markUpToDate()
                } else {
                    migrator.migrateExerciseData(database)
                }
            }
        }
    }
}

// English names of built-in exercises before they were renamed, so that the oldest databases,
// which only stored the name, still find their exercise (see migrateExercises1To2)
internal val LEGACY_EXERCISE_NAMES: Map<String, String> = mapOf(
    "Cable hip thrust" to "exercise_cable_hip_abduction_name",
    "Machine Triceps extension" to "exercise_machine_triceps_extension_name",
    "Chin up" to "exercise_chinup_name",
    "Pull up" to "exercise_pullup_name",
    "Wide grip pull up" to "exercise_wide_grip_pullup_name",
    "Push up" to "exercise_push_up_name",
    "Diamond push up" to "exercise_diamond_push_up_name",
    "Parallel arms push up" to "exercise_parallel_arms_push_up_name",
    "Handstand push ups" to "exercise_handstand_pushups_name",
    "Muscle up" to "exercise_muscleup_name",
    "Sit ups" to "exercise_sit_ups_name",
    "Bodyweight step ups" to "exercise_bodyweight_step_ups_name",
    "Dumbbell step ups" to "exercise_dumbbell_step_ups_name",
    "Close grip bench press" to "exercise_close_grip_bench_press_name",
    "Close grip dumbbell bench press" to "exercise_close_grip_dumbbell_bench_press_name",
    "Dumbbell lunges" to "exercise_dumbbell_lunges_name",
    "Dumbbell triceps extensions" to "exercise_dumbbell_triceps_extensions_name",
    "Rope climbing" to "exercise_rope_climb_name",
    "Upright cable row" to "exercise_cable_upright_row_name",
    "Upright dumbbell row" to "exercise_upright_dumbbell_row_name"
)

// every schema migration, in order. Also used by the migration tests
val ALL_MIGRATIONS: Array<Migration>
    get() = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
        MIGRATION_7_8,
        MIGRATION_8_9,
        MIGRATION_9_10,
        MIGRATION_10_11,
        MIGRATION_11_12,
        MIGRATION_12_13,
        MIGRATION_13_14,
        MIGRATION_14_15,
        MIGRATION_15_16,
        MIGRATION_16_17,
        MIGRATION_17_18,
        MIGRATION_18_19,
        MIGRATION_19_20,
        MIGRATION_20_21
    )

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE exercise ADD COLUMN nameResKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE exercise ADD COLUMN imageResKey TEXT NOT NULL DEFAULT 'finish_workout'")
        db.execSQL("ALTER TABLE exercise ADD COLUMN descriptionResKey TEXT NOT NULL DEFAULT 'description_not_available'")
        db.execSQL("ALTER TABLE exercise ADD COLUMN variationsResKeys TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE exercise ADD COLUMN userDefined INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE exercise ADD COLUMN needsMigration INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE programexercise ADD COLUMN variationResKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE exerciserecord ADD COLUMN variationResKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE workoutexercise ADD COLUMN variationResKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE workoutexercise ADD COLUMN nameResKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE workoutexercise ADD COLUMN imageResKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE workoutexercise ADD COLUMN descriptionResKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE workoutexercise ADD COLUMN userDefined INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE workoutrecord ADD COLUMN intensityPercent REAL NOT NULL DEFAULT 50.0")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE WorkoutRecord ADD COLUMN workoutModifications TEXT NOT NULL DEFAULT ''"
        )
        db.execSQL(
            "ALTER TABLE ExerciseRecord ADD COLUMN extWorkoutExerciseId INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_ExerciseRecord_extWorkoutExerciseId`" +
                    "ON `ExerciseRecord` (`extWorkoutExerciseId`);"
        )
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE Exercise ADD COLUMN isDurationBased INTEGER NOT NULL DEFAULT 0"
        )
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE WorkoutExercise ADD COLUMN overriddenDurationBased INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE ProgramExercise ADD COLUMN overriddenDurationBased INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE ExerciseRecord ADD COLUMN overriddenDurationBased INTEGER NOT NULL DEFAULT 0"
        )
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE WorkoutRecord ADD COLUMN healthRecordId TEXT"
        )
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE WorkoutRecord ADD COLUMN maxHeartRate INTEGER"
        )
        db.execSQL(
            "ALTER TABLE WorkoutRecord ADD COLUMN avgHeartRate INTEGER"
        )
        db.execSQL(
            "ALTER TABLE WorkoutRecord ADD COLUMN minHeartRate INTEGER"
        )
        db.execSQL(
            "ALTER TABLE WorkoutRecord ADD COLUMN heartRates TEXT"
        )
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE ProgramExercise ADD COLUMN setTypes TEXT"
        )
        db.execSQL(
            "ALTER TABLE WorkoutExercise ADD COLUMN setTypes TEXT"
        )
        db.execSQL(
            "ALTER TABLE ExerciseRecord ADD COLUMN setTypes TEXT"
        )
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE ExerciseRecord ADD COLUMN barbellTypeResKey TEXT NOT NULL DEFAULT ''"
        )
    }
}

val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE Exercise ADD COLUMN wearRepTrackable TEXT NOT NULL DEFAULT 'NOT_TRACKABLE'"
        )
        db.execSQL(
            "ALTER TABLE Exercise ADD COLUMN firstPhase TEXT NOT NULL DEFAULT 'AGAINST_GRAVITY'"
        )
        db.execSQL(
            "ALTER TABLE WorkoutExercise ADD COLUMN wearRepTrackable TEXT NOT NULL DEFAULT 'NOT_TRACKABLE'"
        )
        db.execSQL(
            "ALTER TABLE WorkoutExercise ADD COLUMN firstPhase TEXT NOT NULL DEFAULT 'AGAINST_GRAVITY'"
        )
        db.execSQL(
            "ALTER TABLE ExerciseRecord ADD COLUMN trackingResults TEXT NOT NULL DEFAULT ''"
        )


    }
}

val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE Exercise ADD COLUMN healthExerciseSegmentType INTEGER NOT NULL DEFAULT 38"
        )
    }
}

val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE Exercise ADD COLUMN muscleRegion TEXT NOT NULL DEFAULT 'PRIMARY'"
        )
        db.execSQL(
            "ALTER TABLE Exercise ADD COLUMN suggestOnlyIfPerformed INTEGER NOT NULL DEFAULT 0"
        )
    }
}

val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE WorkoutRecord ADD COLUMN watchOffsetSeconds INTEGER"
        )
    }
}

/**
 * The app built with schema 13 (and the first builds with 14, versionCode 29) declared
 * Exercise.suggestOnlyIfPerformed with DEFAULT false, while the schema and MIGRATION_12_13 use
 * DEFAULT 0: Room refuses such a table after migrating. Databases created by those builds get the
 * table rebuilt with the right default, keeping every row and id. The Exercise table is the same
 * in schemas 14 and 15. Room only turns foreign keys on after the migrations, so dropping the old
 * table does not touch the tables referencing it.
 */
private fun SupportSQLiteDatabase.fixSuggestOnlyIfPerformedDefault() {
    val hasBadDefault = query("PRAGMA table_info(`Exercise`)").use { cursor ->
        val nameIndex = cursor.getColumnIndexOrThrow("name")
        val defaultIndex = cursor.getColumnIndexOrThrow("dflt_value")
        var bad = false
        while (cursor.moveToNext()) {
            if (cursor.getString(nameIndex) == "suggestOnlyIfPerformed")
                bad = cursor.getString(defaultIndex)?.equals("false", ignoreCase = true) == true
        }
        bad
    }
    if (!hasBadDefault) return
    val columns = "`exerciseId`, `name`, `nameResKey`, `equipment`, `primaryMuscle`, " +
        "`secondaryMuscles`, `image`, `imageResKey`, `description`, `descriptionResKey`, " +
        "`difficulty`, `probability`, `variations`, `variationsResKeys`, `userDefined`, " +
        "`needsMigration`, `isDurationBased`, `wearRepTrackable`, `firstPhase`, " +
        "`healthExerciseSegmentType`, `muscleRegion`, `suggestOnlyIfPerformed`"
    execSQL(
        "CREATE TABLE `Exercise_new` (`exerciseId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`name` TEXT NOT NULL, `nameResKey` TEXT NOT NULL DEFAULT '', `equipment` TEXT NOT NULL, " +
        "`primaryMuscle` TEXT NOT NULL, `secondaryMuscles` TEXT NOT NULL, `image` INTEGER NOT NULL, " +
        "`imageResKey` TEXT NOT NULL DEFAULT 'finish_workout', `description` TEXT NOT NULL, " +
        "`descriptionResKey` TEXT NOT NULL DEFAULT 'description_not_available', " +
        "`difficulty` TEXT NOT NULL, `probability` REAL NOT NULL, `variations` TEXT NOT NULL, " +
        "`variationsResKeys` TEXT NOT NULL DEFAULT '', `userDefined` INTEGER NOT NULL DEFAULT 0, " +
        "`needsMigration` INTEGER NOT NULL DEFAULT 1, `isDurationBased` INTEGER NOT NULL DEFAULT 0, " +
        "`wearRepTrackable` TEXT NOT NULL DEFAULT 'NOT_TRACKABLE', " +
        "`firstPhase` TEXT NOT NULL DEFAULT 'AGAINST_GRAVITY', " +
        "`healthExerciseSegmentType` INTEGER NOT NULL DEFAULT 38, " +
        "`muscleRegion` TEXT NOT NULL DEFAULT 'PRIMARY', " +
        "`suggestOnlyIfPerformed` INTEGER NOT NULL DEFAULT 0)"
    )
    execSQL("INSERT INTO `Exercise_new` ($columns) SELECT $columns FROM `Exercise`")
    execSQL("DROP TABLE `Exercise`")
    execSQL("ALTER TABLE `Exercise_new` RENAME TO `Exercise`")
}

val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.fixSuggestOnlyIfPerformedDefault()
        // Muscle.LEGS was split into GLUTES, HAMSTRINGS and QUADRICEPS, but rows created before
        // the split (user-defined exercises, old backups) still reference it and crash on read.
        // Those rows also store secondaryMuscles as ordinals of the old enum:
        // old LEGS(6), SHOULDERS(7), TRICEPS(8) are now QUADRICEPS(8), SHOULDERS(9), TRICEPS(10)
        val oldToNewOrdinal = mapOf(6 to 8, 7 to 9, 8 to 10)
        db.query(
            "SELECT exerciseId, secondaryMuscles FROM Exercise WHERE primaryMuscle = 'LEGS'"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val exerciseId = cursor.getLong(0)
                val secondaryMuscles = cursor.getString(1)
                if (secondaryMuscles.isNullOrEmpty()) continue
                val remapped = secondaryMuscles.split(",")
                    .map { it.trim().toInt() }
                    .map { oldToNewOrdinal[it] ?: it }
                    .joinToString(",")
                db.execSQL(
                    "UPDATE Exercise SET secondaryMuscles = ? WHERE exerciseId = ?",
                    arrayOf<Any>(remapped, exerciseId)
                )
            }
        }
        db.execSQL("UPDATE Exercise SET primaryMuscle = 'QUADRICEPS' WHERE primaryMuscle = 'LEGS'")
    }
}

val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // achievements are computed when a workout is finished, older workouts have none
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `WorkoutAchievement` (`achievementId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `extWorkoutId` INTEGER NOT NULL, `type` TEXT NOT NULL, `extExerciseId` INTEGER, `value` REAL NOT NULL, `previousValue` REAL, `secondaryValue` REAL, FOREIGN KEY(`extWorkoutId`) REFERENCES `WorkoutRecord`(`workoutId`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_WorkoutAchievement_extWorkoutId` ON `WorkoutAchievement` (`extWorkoutId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_WorkoutAchievement_extExerciseId` ON `WorkoutAchievement` (`extExerciseId`)")
    }
}

val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // on-device AI summary of generated plans
        db.execSQL("ALTER TABLE `plan` ADD COLUMN `aiSummary` TEXT")
    }
}

val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // on-device AI recap of finished workouts
        db.execSQL("ALTER TABLE `WorkoutRecord` ADD COLUMN `aiSummary` TEXT")
    }
}

val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // goal and experience level a plan was generated with, used to regenerate its AI summary
        db.execSQL("ALTER TABLE `plan` ADD COLUMN `generatedGoal` TEXT")
        db.execSQL("ALTER TABLE `plan` ADD COLUMN `generatedDifficulty` TEXT")
    }
}

val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // gyms a workout can be tagged with, each with its own increments
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `Gym` (`gymId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`name` TEXT NOT NULL, `latitude` REAL, `longitude` REAL, " +
            "`incrementBodyweight` REAL NOT NULL, `incrementBarbell` REAL NOT NULL, " +
            "`incrementDumbbell` REAL NOT NULL, `incrementMachine` REAL NOT NULL, " +
            "`incrementCable` REAL NOT NULL)"
        )
        db.execSQL("ALTER TABLE `WorkoutRecord` ADD COLUMN `extGymId` INTEGER")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_WorkoutRecord_extGymId` ON `WorkoutRecord` (`extGymId`)")
    }
}

val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // history of the body weight, only the latest one was kept (in the preferences)
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `BodyWeight` (`bodyWeightId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`date` INTEGER NOT NULL, `weight` REAL NOT NULL, `hidden` INTEGER NOT NULL)"
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_BodyWeight_date` ON `BodyWeight` (`date`)")
    }
}

class ExerciseDataMigrator(
    private val context: Context,
    private val dataStore: DataStore<Preferences> = context.dataStore
) {
    private val dbVersionKey = intPreferencesKey("Current db version")

    /**
     * Makes the data migrations after [dbVersion] run again (on next db open), e.g., when an
     * older database is restored from a backup.
     */
    suspend fun requireDataMigrationFrom(dbVersion: Int) {
        dataStore.edit {
            val current = it[dbVersionKey] ?: 1
            it[dbVersionKey] = min(current, max(1, dbVersion))
        }
    }

    /** Version of the last data migration done, 1 if none. */
    suspend fun dataVersion(): Int = dataStore.data.map { it[dbVersionKey] ?: 1 }.first()

    suspend fun markUpToDate() {
        dataStore.edit {
            it[dbVersionKey] = LATEST_DATA_VERSION
        }
    }

    suspend fun migrateExerciseData(db: WorkoutDatabase) {
        val dbVersion = dataStore.data.map {
            it[dbVersionKey] ?: 1
        }.first()
        // migration already done
        if (dbVersion < 2) {
            Log.d(
                "ExerciseDataMigrator",
                "Found db version $dbVersion, proceeding with migration to v2"
            )
            migrateExercises1To2(db)
        }
        if (dbVersion < 5) {
            Log.d(
                "ExerciseDataMigrator",
                "Found db version $dbVersion, proceeding with migration to v5"
            )
            migrateExercises2To5(db)
        }
        if (dbVersion < 9) {
            Log.d(
                "ExerciseDataMigrator",
                "Found db version $dbVersion, proceeding with migration to v9"
            )
            migrateExercises5To9(db)
        }
        if (dbVersion < 11) {
            Log.d(
                "ExerciseDataMigrator",
                "Found db version $dbVersion, proceeding with migration to v11"
            )
            migrateExercises9To11(db)
        }
        if (dbVersion < 12) {
            Log.d(
                "ExerciseDataMigrator",
                "Found db version $dbVersion, proceeding with migration to v12"
            )
            migrateExercises11To12(db)
        }
        if (dbVersion < 13) {
            Log.d(
                "ExerciseDataMigrator",
                "Found db version $dbVersion, proceeding with migration to v13"
            )
            migrateExercises12To13(db)
        }
        if (dbVersion < 16) {
            Log.d(
                "ExerciseDataMigrator",
                "Found db version $dbVersion, backfilling workout achievements"
            )
            db.backfillWorkoutAchievements()
            dataStore.edit {
                it[dbVersionKey] = 16
            }
        }
        if (dbVersion < 21) {
            Log.d(
                "ExerciseDataMigrator",
                "Found db version $dbVersion, recomputing volume of workouts with two-load exercises"
            )
            db.recomputeTwoLoadWorkoutVolumes()
            dataStore.edit {
                it[dbVersionKey] = 21
            }
        }
    }

    private suspend fun migrateExercises1To2(db: WorkoutDatabase) {
        // map exercise name to exercise
        val resolvedExercises: Map<String, Exercise> = INITIAL_EXERCISE_DATA.associateBy {
            context.getLocalizedString(it.nameResource, Locale.ENGLISH)
        } + INITIAL_EXERCISE_DATA.associateBy { it.nameResKey }.let { byKey ->
            // names that have been changed since
            LEGACY_EXERCISE_NAMES.mapNotNull { (name, key) -> byKey[key]?.let { name to it } }
        }
        val variations: Map<String, String> = INITIAL_EXERCISE_DATA.flatMap { exercise ->
            exercise.variationsResKeys
        }.associateBy {
            context.getLocalizedString(getVariation(it), Locale.ENGLISH)
        }
        // Start by migrating core exercises
        val existingExercises = db.exerciseDao.getExercisesForMigration()
        for (exercise in existingExercises) {
            val associatedExercise = resolvedExercises[exercise.name]
            val newExercise = if (associatedExercise != null) {
                // an exercise with the name was found, update with new stuff
                // remove needs migration flag
                associatedExercise.copy(
                    exerciseId = exercise.exerciseId,
                    needsMigration = false
                )
            } else {
                // either there was a problem in the migration or exercise is user defined
                // log but assume the latter
                Log.d("ExerciseDataMigrator", "No exercise found for ${exercise.name}")
                exercise.copy(
                    needsMigration = false,
                    userDefined = true
                )
            }
            db.exerciseDao.updateExercise(newExercise)
        }
        // now migrate program exercises
        db.programExerciseDao.getAll().forEach {
            if (it.variationResKey.isBlank()) {
                val variationResKey = variations[it.variation]
                if (variationResKey != null) {
                    db.programExerciseDao.update(
                        it.copy(
                            variation = "",
                            variationResKey = variationResKey
                        )
                    )
                }
            }
        }
        // now migrate exercise record
        db.exerciseRecordDao.getAll().forEach {
            if (it.variationResKey.isBlank()) {
                val variationResKey = variations[it.variation]
                if (variationResKey != null) {
                    db.exerciseRecordDao.update(
                        it.copy(
                            variation = "",
                            variationResKey = variationResKey
                        )
                    )
                }
            }
        }
        // migrate workout exercise
        db.workoutExerciseDao.getAll().forEach {
            val exercise = db.exerciseDao.getExercise(it.extExerciseId).first()
            val variationResKey = variations[it.variation] ?: ""
            val variation2write = if (variationResKey.isBlank()) it.variation else ""
            db.workoutExerciseDao.update(
                it.copy(
                    variationResKey = variationResKey,
                    nameResKey = exercise.nameResKey,
                    imageResKey = exercise.imageResKey,
                    descriptionResKey = exercise.descriptionResKey,
                    variation = variation2write,
                    userDefined = exercise.userDefined
                )
            )
        }
        // migrate dataStore (not best place but works)
        dataStore.edit {
            it[dbVersionKey] = 2
        }
    }

    private suspend fun migrateExercises2To5(db: WorkoutDatabase) {
        val dao = db.exerciseDao

        // Get current exercises keyed by nameResKey
        val existing = dao.getAllExercises()
            .first()
            .associateBy { it.nameResKey }

        INITIAL_EXERCISE_DATA.forEach { new ->
            val old = existing[new.nameResKey]
            if (old != null) {
                // Preserve the existing DB id so the row is updated, not duplicated.
                // Copy all fields from the new definition except keep the old primary key.
                dao.updateExercise(new.copy(exerciseId = old.exerciseId))
            } else {
                // Brand-new exercise — insert with whatever id the new data carries
                // (0 / auto-generate, or an explicit value if you assign them).
                dao.insert(new)
            }
        }
        dataStore.edit {
            it[dbVersionKey] = 5
        }
    }

    private suspend fun migrateExercises5To9(db: WorkoutDatabase) {
        // The following is a fix for a long-standing bug on old installs (bug is now fixed but db is messed up)
        // it doesn't really belong here but it's a good place
        // Bug: a program can have associate exercise whose "orderInProgram" has holes
        // e.g., ex1 -> orderInProgram = 1 (but should be 0), ex2 -> orderInProgram = 4 (but should be 2), etc.
        val programMapEx = db.workoutProgramDao.getAllProgramsMapExercises().first()
        for ((_, exercises) in programMapEx) {
            exercises.sortedBy {
                it.orderInProgram
            }.mapIndexed { index, exercise ->
                exercise.copy(
                    orderInProgram = index
                )
            }.forEach {
                db.programExerciseDao.update(it)
            }
        }

        // here we introduced setTypes, update workoutExercises and programExercises
        // to have a list of SetType.NORMAL that matches number of sets
        val workoutExercises = db.workoutExerciseDao.getAll()
        workoutExercises.filter { it.setTypes == null }.forEach {
            db.workoutExerciseDao.updateSetTypes(
                WorkoutExerciseUpdateSetTypes(
                    it.workoutExerciseId,
                    List(it.reps.size) { _ ->
                        SetType.NORMAL
                    }
                )
            )
        }
        val programExercises = db.programExerciseDao.getAll()
        programExercises.filter { it.setTypes == null }.forEach {
            db.programExerciseDao.updateSetTypes(
                UpdateProgramExerciseSetTypes(
                    it.programExerciseId,
                    List(it.reps.size) { _ ->
                        SetType.NORMAL
                    }
                )
            )
        }
        val exerciseRecords = db.exerciseRecordDao.getAll()
        exerciseRecords.filter { it.setTypes == null }.forEach {
            db.exerciseRecordDao.updateSetTypes(
                UpdateExerciseRecordSetTypes(
                    it.recordId,
                    List(it.reps.size) { _ ->
                        SetType.NORMAL
                    }
                )
            )
        }
        dataStore.edit {
            it[dbVersionKey] = 9
        }
    }

    private suspend fun migrateExercises9To11(db: WorkoutDatabase) {
        val dao = db.exerciseDao
        val existing = dao.getAllExercises().first().associateBy { it.nameResKey }
        INITIAL_EXERCISE_DATA.forEach { new ->
            val old = existing[new.nameResKey] ?: return@forEach
            dao.updateExercise(old.copy(wearRepTrackable = new.wearRepTrackable))
        }
        val records = db.exerciseRecordDao.getAll()
        records.forEach {
            db.exerciseRecordDao.update(
                it.copy(
                    trackingResults = List(it.reps.size) { _ -> null }
                )
            )
        }
        dataStore.edit {
            it[dbVersionKey] = 11
        }
    }

    private suspend fun migrateExercises11To12(db: WorkoutDatabase) {
        val dao = db.exerciseDao
        val existing = dao.getAllExercises().first().associateBy { it.nameResKey }
        INITIAL_EXERCISE_DATA.forEach { new ->
            val old = existing[new.nameResKey] ?: return@forEach
            dao.updateExercise(
                old.copy(
                    healthExerciseSegmentType = new.healthExerciseSegmentType,
                    // forgot to update this in the previous migration
                    firstPhase = new.firstPhase
                )
            )
        }
        dataStore.edit {
            it[dbVersionKey] = 12
        }
    }

    private suspend fun migrateExercises12To13(db: WorkoutDatabase) {
        val dao = db.exerciseDao
        val existing = dao.getAllExercises().first().associateBy { it.nameResKey }
        INITIAL_EXERCISE_DATA.forEach { new ->
            val old = existing[new.nameResKey] ?: return@forEach
            dao.updateExercise(
                new.copy(
                    exerciseId = old.exerciseId
                )
            )
        }
        dataStore.edit {
            it[dbVersionKey] = 13
        }
    }

    companion object {
        // version set by the last data migration, update when adding one
        private const val LATEST_DATA_VERSION = 21
    }
}
/**
 * Two-load exercises (see [isTwoLoadExercise]) used to count their weight once: recompute the
 * stored volume of the workouts that contain one, the same way it is computed when a workout
 * finishes. Running it again changes nothing.
 */
suspend fun WorkoutDatabase.recomputeTwoLoadWorkoutVolumes() {
    val recordsByWorkout = exerciseRecordDao.getAllRecordsWithEquipment().first()
        .groupBy { it.extWorkoutId }
    recordsByWorkout.forEach { (workoutId, records) ->
        if (records.none { isTwoLoadExercise(it.nameResKey) }) return@forEach
        val volume = records.sumOf {
            computeVolume(it.weights, it.reps, it.tare, it.equipment, it.nameResKey).toDouble()
        }
        workoutRecordDao.updateVolume(workoutId, volume)
    }
}
