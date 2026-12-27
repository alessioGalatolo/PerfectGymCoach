package agdesigns.elevatefitness.data

import agdesigns.elevatefitness.data.db.TestDatabases
import agdesigns.elevatefitness.data.db.WorkoutDatabase
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import android.os.Build
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Duration.Companion.hours
import kotlin.time.toJavaInstant
import agdesigns.elevatefitness.shared.truncatedToSeconds

/**
 * Exports to the real Health Connect while permissions are granted one at a time. Skipped if they
 * already were (they can't be revoked here: Android stops the app).
 */
@RunWith(AndroidJUnit4::class)
class HealthConnectExportTest {
    private val name = "health-connect-test"
    private val context = TestDatabases.context
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val start = Clock.System.now().truncatedToSeconds() - 3.hours
    private lateinit var db: WorkoutDatabase
    private lateinit var preferences: PreferenceRepository
    private lateinit var repository: HealthConnectRepository

    @Before
    fun setUp() {
        db = TestDatabases.open(name)
        preferences = PreferenceRepository(TestDatabases.dataStore(scope), context)
        repository = HealthConnectRepository(context, preferences, db)
    }

    @After
    fun tearDown() {
        db.close()
        TestDatabases.delete(name)
        scope.cancel()
    }

    private fun grant(permission: String) = InstrumentationRegistry.getInstrumentation().uiAutomation
        .grantRuntimePermission(context.packageName, permission)

    private suspend fun export(calories: Float) = repository.writeWorkout(
        WorkoutRecord(extProgramId = 1, startDate = start, durationSeconds = 1800, calories = calories),
        programName = "Test",
        exerciseRecords = emptyList()
    )

    @Test
    fun eachPermissionWorksOnItsOwn(): Unit = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        val before = repository.getStatus()
        assumeTrue(before.isAvailable && before.granted.isEmpty())
        val client = HealthConnectClient.getOrCreate(context)
        val range = TimeRangeFilter.between((start - 1.seconds).toJavaInstant(), (start + 1801.seconds).toJavaInstant())

        // what the app wrote can be read without permission
        val ownData = setOf(DataOrigin(context.packageName))

        assertTrue(export(100f).isFailure)
        // asked for, but not allowed: the choice of the user is kept for when it is
        assertFalse(repository.enableWeightSyncIfAllowed())
        preferences.setHealthConnectWeightSync(true)
        assertFalse(repository.getStatus().isWeightSyncActive)

        try {
            grant(HealthConnectStatus.WRITE_CALORIES)
            assertTrue(repository.getStatus().isConnected)
            val onlyCalories = export(100f)
            assertTrue(onlyCalories.exceptionOrNull().toString(), onlyCalories.isSuccess)
            // to be exported again when sessions are allowed
            assertNull(onlyCalories.getOrThrow())

            grant(HealthConnectStatus.WRITE_SESSIONS)
            val id = export(100f).getOrThrow()
            assertNotNull(id)
            // exported again, e.g. after a restore: nothing is duplicated
            assertEquals(id, export(100f).getOrThrow())
            assertEquals(
                1, client.readRecords(ReadRecordsRequest<ExerciseSessionRecord>(range, ownData)).records.size
            )
            assertEquals(
                1, client.readRecords(ReadRecordsRequest<ActiveCaloriesBurnedRecord>(range, ownData)).records.size
            )

            grant(HealthConnectStatus.WRITE_WEIGHT)
            assertTrue(repository.getStatus().isWeightSyncActive)
            // can't be read, but that is not an error
            assertNull(repository.importNewerWeight())
        } finally {
            // not allowed if the test failed before getting the permission: don't hide why it did
            runCatching { client.deleteRecords(ExerciseSessionRecord::class, range) }
            runCatching { client.deleteRecords(ActiveCaloriesBurnedRecord::class, range) }
        }
    }
}
