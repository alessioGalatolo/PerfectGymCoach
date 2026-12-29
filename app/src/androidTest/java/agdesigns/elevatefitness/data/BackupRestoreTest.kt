package agdesigns.elevatefitness.data

import agdesigns.elevatefitness.data.db.ALL_MIGRATIONS
import agdesigns.elevatefitness.data.db.ExerciseDataMigrator
import agdesigns.elevatefitness.data.db.INITIAL_EXERCISE_DATA
import agdesigns.elevatefitness.data.db.TestDatabases
import agdesigns.elevatefitness.data.db.TestDatabases.insertWorkout
import agdesigns.elevatefitness.data.db.WorkoutDatabase
import agdesigns.elevatefitness.data.db.entity.WorkoutPlan
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.time.Instant

/**
 * Backup and restore (DatabaseBackupManager), on a database and preferences of its own: the app's
 * data is never touched.
 */
@RunWith(AndroidJUnit4::class)
class BackupRestoreTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        WorkoutDatabase::class.java
    )

    private val name = "backup-restore-test"
    private val oldBackupName = "backup-restore-test-old"
    private val context = TestDatabases.context
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private lateinit var db: WorkoutDatabase
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var migratorStore: DataStore<Preferences>
    private lateinit var manager: DatabaseBackupManager
    private val backupFile = File(context.cacheDir, "backup-restore-test.db")
    private val backupUri: Uri get() = Uri.fromFile(backupFile)

    @Before
    fun setUp() = runBlocking {
        TestDatabases.delete(name)
        TestDatabases.delete(oldBackupName)
        backupFile.delete()
        db = TestDatabases.open(name)
        db.exerciseDao.insertAll(INITIAL_EXERCISE_DATA)
        dataStore = TestDatabases.dataStore(scope)
        migratorStore = TestDatabases.dataStore(scope)
        manager = newManager()
    }

    private fun newManager() = DatabaseBackupManager(context, dataStore, db).also {
        it.dataMigrator = ExerciseDataMigrator(context, migratorStore)
    }

    @After
    fun tearDown() {
        db.close()
        TestDatabases.delete(name)
        TestDatabases.delete(oldBackupName)
        File(context.getDatabasePath(name).path + ".pre-restore.bak").delete()
        backupFile.delete()
        scope.cancel()
    }

    /** Closes the database the manager used and opens it again, as the app's restart does. */
    private fun reopen(): WorkoutDatabase {
        db.close()
        db = TestDatabases.open(name)
        return db
    }

    /** Also accepts only one of the two files of older versions. */
    private suspend fun restoreAlone(uri: Uri) = manager.restore(listOf(uri), allowIncomplete = true)

    private suspend fun workoutIds() = db.workoutRecordDao.getRecords().first().map { it.workoutId }.sorted()

    @Test
    fun restoreBringsBackTheBackedUpData() = runBlocking {
        val kept = db.insertWorkout("exercise_bench_press_name", listOf(10), listOf(40f))
        assertTrue(manager.backup(backupUri).isSuccess)
        db.insertWorkout("exercise_squat_name", listOf(5), listOf(60f))

        val result = restoreAlone(backupUri)

        assertTrue(result.exceptionOrNull()?.toString(), result.isSuccess)
        reopen()
        assertEquals(listOf(kept), workoutIds())
        val record = db.exerciseRecordDao.getAll().single()
        assertEquals(listOf(10), record.reps)
        assertEquals(listOf(40f), record.weights)
    }

    @Test
    fun restoreClearsPreferencesReferringToOldIds() = runBlocking {
        db.insertWorkout("exercise_bench_press_name", listOf(10), listOf(40f))
        // a file of an older version: it has no settings
        manager.snapshotDatabase(backupFile)
        dataStore.edit {
            it[PrefKeys.currentPlan] = 42L
            it[PrefKeys.currentWorkout] = 43L
            it[PrefKeys.userName] = "Kept"
        }

        assertTrue(restoreAlone(backupUri).isSuccess)

        val prefs = dataStore.data.first()
        assertNull(prefs[PrefKeys.currentPlan])
        assertNull(prefs[PrefKeys.currentWorkout])
        assertEquals("Kept", prefs[PrefKeys.userName])
    }

    @Test
    fun preferencesBackupLeavesOutTheAutomaticBackupFolder() = runBlocking {
        dataStore.edit {
            it[PrefKeys.userName] = "Before"
            it[PrefKeys.autoBackupFolder] = "content://old"
        }
        assertTrue(manager.backup(backupUri).isSuccess)
        assertTrue("content://old" !in settingsInBackup())
        dataStore.edit {
            it[PrefKeys.userName] = "After"
            it[PrefKeys.wearKeepScreenOn] = true
            it[PrefKeys.autoBackupFolder] = "content://new"
        }

        assertTrue(restoreAlone(backupUri).isSuccess)

        val prefs = dataStore.data.first()
        assertEquals("Before", prefs[PrefKeys.userName])
        assertNull(prefs[PrefKeys.wearKeepScreenOn])
        assertEquals("content://new", prefs[PrefKeys.autoBackupFolder])
    }

    private fun settingsInBackup(): String = ZipFile(backupFile).use { zip ->
        zip.getInputStream(zip.getEntry("settings.json")).readBytes().decodeToString()
    }

    private fun writeZip(vararg entries: Pair<String, ByteArray>) =
        ZipOutputStream(backupFile.outputStream()).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }

    @Test
    fun oneFileRestoresWorkoutsAndSettings() = runBlocking {
        val kept = db.insertWorkout("exercise_bench_press_name", listOf(10), listOf(40f))
        val plan = db.workoutPlanDao.insert(WorkoutPlan(name = "Plan", creationDate = Instant.fromEpochSeconds(0)))
        dataStore.edit {
            it[PrefKeys.userName] = "Before"
            it[PrefKeys.currentPlan] = plan
            it[PrefKeys.currentWorkout] = kept
        }
        assertTrue(manager.backup(backupUri).isSuccess)
        db.insertWorkout("exercise_squat_name", listOf(5), listOf(60f))
        dataStore.edit {
            it[PrefKeys.userName] = "After"
            it[PrefKeys.currentPlan] = 42L
        }

        val result = manager.restore(listOf(backupUri))

        assertEquals(RestoreResult.Restored(needsRestart = true, settingsFailed = false), result.getOrThrow())
        reopen()
        assertEquals(listOf(kept), workoutIds())
        val prefs = dataStore.data.first()
        assertEquals("Before", prefs[PrefKeys.userName])
        assertEquals(plan, prefs[PrefKeys.currentPlan])
        assertNull(prefs[PrefKeys.currentWorkout])
        // the backup it comes from
        assertNotNull(prefs[PrefKeys.lastBackup])
    }

    @Test
    fun settingsFileOfOlderVersionsIsRestoredAlone() = runBlocking {
        val kept = db.insertWorkout("exercise_bench_press_name", listOf(10), listOf(40f))
        backupFile.writeText("""{"stringPrefs":{"${PrefKeys.userName.name}":"Before"},"timestamp":1}""")

        assertEquals(RestoreResult.Restored(needsRestart = false), restoreAlone(backupUri).getOrThrow())

        assertEquals("Before", dataStore.data.first()[PrefKeys.userName])
        assertEquals(listOf(kept), workoutIds())
    }

    @Test
    fun oldBackupNeedsBothFiles() = runBlocking {
        val kept = db.insertWorkout("exercise_bench_press_name", listOf(10), listOf(40f))
        val plan = db.workoutPlanDao.insert(WorkoutPlan(name = "Plan", creationDate = Instant.fromEpochSeconds(0)))
        manager.snapshotDatabase(backupFile)
        val settingsFile = File.createTempFile("old-settings", ".json", context.cacheDir)
        try {
            settingsFile.writeText(
                """{"stringPrefs":{"${PrefKeys.userName.name}":"Before"},"longPrefs":{"${PrefKeys.currentPlan.name}":$plan}}"""
            )
            val settingsUri = Uri.fromFile(settingsFile)
            val added = db.insertWorkout("exercise_squat_name", listOf(5), listOf(60f))
            dataStore.edit { it[PrefKeys.userName] = "After" }

            val needsSettings = RestoreResult.Incomplete(OldBackupFile.SETTINGS)
            assertEquals(needsSettings, manager.restore(listOf(backupUri)).getOrThrow())
            assertEquals(needsSettings, manager.restore(listOf(backupUri, backupUri)).getOrThrow())
            assertEquals(
                RestoreResult.Incomplete(OldBackupFile.WORKOUTS),
                manager.restore(listOf(settingsUri)).getOrThrow()
            )
            assertEquals(listOf(kept, added), workoutIds())
            assertEquals("After", dataStore.data.first()[PrefKeys.userName])

            // in any order, the plan is the one of the restored database
            val result = manager.restore(listOf(settingsUri, backupUri))
            assertEquals(RestoreResult.Restored(needsRestart = true), result.getOrThrow())
            reopen()
            assertEquals(listOf(kept), workoutIds())
            assertEquals("Before", dataStore.data.first()[PrefKeys.userName])
            assertEquals(plan, dataStore.data.first()[PrefKeys.currentPlan])
        } finally {
            settingsFile.delete()
        }
    }

    @Test
    fun incompleteBackupsChangeNothing() = runBlocking {
        val kept = db.insertWorkout("exercise_bench_press_name", listOf(10), listOf(40f))
        dataStore.edit { it[PrefKeys.userName] = "Before" }
        assertTrue(manager.backup(backupUri).isSuccess)
        val complete = backupFile.readBytes()
        val settings = settingsInBackup().toByteArray()
        manager.snapshotDatabase(backupFile.apply { delete() })
        val workouts = backupFile.readBytes()
        dataStore.edit { it[PrefKeys.userName] = "After" }

        val broken = listOf<() -> Unit>(
            { backupFile.writeBytes(complete.copyOf(complete.size / 2)) },
            { writeZip("settings.json" to settings) },
            { writeZip("workouts.db" to workouts) },
            { writeZip("settings.json" to "{}".toByteArray(), "workouts.db" to workouts) },
            { writeZip("settings.json" to settings, "workouts.db" to "not a database".toByteArray()) },
            { writeZip("photo.jpg" to byteArrayOf(1, 2, 3)) },
        )
        broken.forEachIndexed { index, write ->
            write()
            assertTrue("file $index", restoreAlone(backupUri).isFailure)
            assertEquals("file $index", "After", dataStore.data.first()[PrefKeys.userName])
            assertEquals("file $index", listOf(kept), workoutIds())
        }
    }

    @Test
    fun olderBackupIsMigratedAndItsDataMigrationsRunAgain() = runBlocking {
        val date = 1_650_000_000_000L
        helper.createDatabase(oldBackupName, 1).use { old ->
            old.execSQL("INSERT INTO plan VALUES (1, 'Old plan', $date, 0, 0)")
            old.execSQL("INSERT INTO program VALUES (1, 1, 0, 'Day A')")
            old.execSQL("INSERT INTO Exercise VALUES (1, 'Bench press', 'BARBELL', 'CHEST', '', 0, '', 'INTERMEDIATE', 1.0, '')")
            old.execSQL("INSERT INTO WorkoutRecord VALUES (1, 1, $date, 'NORMAL_INTENSITY', 3600, 400.0, 3000, 300.0)")
            old.execSQL("INSERT INTO ExerciseRecord VALUES (1, 1, 1, 0, $date, '10', '40.0', '', '60', 0.0)")
        }
        val migrator = ExerciseDataMigrator(context, migratorStore)
        migrator.markUpToDate()

        val result = restoreAlone(Uri.fromFile(context.getDatabasePath(oldBackupName)))

        assertTrue(result.exceptionOrNull()?.toString(), result.isSuccess)
        // data migrations after version 1 must run again on the restored data
        assertEquals(1, migrator.dataVersion())
        reopen()
        migrator.migrateExerciseData(db)
        assertEquals(listOf(1L), workoutIds())
        val bench = db.exerciseDao.getAllExercises().first().single { it.exerciseId == 1L }
        assertEquals("exercise_bench_press_name", bench.nameResKey)
    }

    @Test
    fun backupFromNewerVersionIsRejected() = runBlocking {
        val kept = db.insertWorkout("exercise_bench_press_name", listOf(10), listOf(40f))
        manager.snapshotDatabase(backupFile)
        SQLiteDatabase.openDatabase(backupFile.path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.version = ALL_MIGRATIONS.last().endVersion + 1
        }

        assertTrue(restoreAlone(backupUri).isFailure)
        assertEquals(listOf(kept), workoutIds())
    }

    @Test
    fun sameVersionWithDifferentSchemaIsRejected() = runBlocking {
        val kept = db.insertWorkout("exercise_bench_press_name", listOf(10), listOf(40f))
        manager.snapshotDatabase(backupFile)
        SQLiteDatabase.openDatabase(backupFile.path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("UPDATE room_master_table SET identity_hash = 'not-this-schema'")
        }

        assertTrue(restoreAlone(backupUri).isFailure)
        assertEquals(listOf(kept), workoutIds())
    }

    @Test
    fun fileThatIsNotADatabaseIsRejected() = runBlocking {
        val kept = db.insertWorkout("exercise_bench_press_name", listOf(10), listOf(40f))
        backupFile.writeText("this is not a database ".repeat(20))

        assertTrue(restoreAlone(backupUri).isFailure)
        assertEquals(listOf(kept), workoutIds())
    }

    @Test
    fun databaseWithoutRoomMetadataIsRejected() = runBlocking {
        val kept = db.insertWorkout("exercise_bench_press_name", listOf(10), listOf(40f))
        SQLiteDatabase.openOrCreateDatabase(backupFile, null).use {
            it.execSQL("CREATE TABLE something (id INTEGER PRIMARY KEY, value TEXT)")
            it.execSQL("INSERT INTO something (value) VALUES ('x')")
        }

        assertTrue(restoreAlone(backupUri).isFailure)
        assertEquals(listOf(kept), workoutIds())
    }
}
