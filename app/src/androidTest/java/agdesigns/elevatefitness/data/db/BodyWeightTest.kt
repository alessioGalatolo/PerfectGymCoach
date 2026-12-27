package agdesigns.elevatefitness.data.db

import agdesigns.elevatefitness.data.HealthConnectRepository
import agdesigns.elevatefitness.data.PreferenceRepository
import agdesigns.elevatefitness.data.db.entity.BodyWeight
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Clock
import agdesigns.elevatefitness.shared.truncatedToSeconds
import agdesigns.elevatefitness.shared.minusDays

/** History of the body weight, with weight sync off (the default). */
@RunWith(AndroidJUnit4::class)
class BodyWeightTest {
    private val name = "body-weight-test"
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val monthAgo = Clock.System.now().truncatedToSeconds().minusDays(30)
    private lateinit var db: WorkoutDatabase
    private lateinit var preferences: PreferenceRepository
    private lateinit var repository: HealthConnectRepository

    @Before
    fun setUp() {
        TestDatabases.delete(name)
        db = TestDatabases.open(name)
        preferences = PreferenceRepository(TestDatabases.dataStore(scope), TestDatabases.context)
        repository = HealthConnectRepository(TestDatabases.context, preferences, db)
    }

    @After
    fun tearDown() {
        db.close()
        TestDatabases.delete(name)
        scope.cancel()
    }

    private suspend fun history() = db.bodyWeightDao.getHistory().first().map { it.weight }

    @Test
    fun weightNeverSetIsNotPartOfTheHistory() = runBlocking {
        repository.startWeightHistory()
        assertTrue(history().isEmpty())
        repository.updateUserWeight(80f)
        assertEquals(listOf(80f), history())
    }

    @Test
    fun historyStartsFromTheWeightSetBeforeItWasKept() = runBlocking {
        preferences.setUserWeight(82f)
        preferences.setWeightRecordDate(monthAgo)
        repository.updateUserWeight(80f)
        assertEquals(listOf(82f, 80f), history())
        assertEquals(80f, preferences.getUserWeight().first())
    }

    @Test
    fun deletingTheLatestWeightGoesBackToTheOneBefore() = runBlocking {
        preferences.setUserWeight(82f)
        preferences.setWeightRecordDate(monthAgo)
        repository.updateUserWeight(800f)
        repository.deleteWeight(db.bodyWeightDao.getLatest()!!.bodyWeightId)
        assertEquals(listOf(82f), history())
        assertEquals(82f, preferences.getUserWeight().first())
        assertEquals(monthAgo.epochSeconds, preferences.getWeightRecordDate().first().epochSeconds)
    }

    @Test
    fun deletedWeightIsNotImportedAgain() = runBlocking {
        val imported = listOf(BodyWeight(date = monthAgo, weight = 82f))
        db.bodyWeightDao.insertNew(imported)
        db.bodyWeightDao.insertNew(imported)
        assertEquals(listOf(82f), history())
        db.bodyWeightDao.hide(db.bodyWeightDao.getLatest()!!.bodyWeightId)
        db.bodyWeightDao.insertNew(imported)
        assertTrue(history().isEmpty())
    }
}
