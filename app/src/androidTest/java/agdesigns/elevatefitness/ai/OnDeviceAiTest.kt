package agdesigns.elevatefitness.ai

import kotlinx.coroutines.flow.mapNotNull
import agdesigns.elevatefitness.utils.partialPlanSummary
import android.util.Log
import android.os.SystemClock
import agdesigns.elevatefitness.data.OnDeviceAiRepository
import agdesigns.elevatefitness.data.OnDeviceAiStatus
import agdesigns.elevatefitness.data.PreferenceRepository
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.data.db.TestDatabases
import agdesigns.elevatefitness.data.db.WorkoutDatabase
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanDifficulty
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanGoal
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanSplit
import agdesigns.elevatefitness.utils.parsePlanAiSummary
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/**
 * The AI coach from the database to the stored text, with the real model: skipped on devices
 * without Gemini Nano. Uses its own database and preferences. The phone must be unlocked.
 */
@RunWith(AndroidJUnit4::class)
class OnDeviceAiTest {
    private val context = TestDatabases.context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var db: WorkoutDatabase
    private lateinit var repository: Repository
    private lateinit var ai: OnDeviceAiRepository
    private lateinit var scenarios: AiScenarios

    @Before
    fun setUp() = runBlocking {
        TestDatabases.delete(DB)
        db = TestDatabases.open(DB)
        repository = Repository(db, context)
        val preferences = PreferenceRepository(TestDatabases.dataStore(scope), context)
        preferences.setOnDeviceAi(true)
        ai = OnDeviceAiRepository(repository, preferences, scope, context)
        // the phone may not be in English
        ai.acceptLanguage()
        scenarios = AiScenarios(db, repository, preferences)
        scenarios.seedExercises()
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
        TestDatabases.delete(DB)
    }

    private fun inForeground(block: suspend (ActivityScenario<ComponentActivity>) -> Unit) = runBlocking {
        assumeTrue(ai.refreshStatus() == OnDeviceAiStatus.AVAILABLE)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            block(scenario)
        }
    }

    /** Runs [start] and waits until nothing is being written. */
    private suspend fun write(start: suspend () -> Unit) = withTimeout(60_000) {
        start()
        delay(300)
        ai.generatingWorkoutIds.first { it.isEmpty() }
        ai.generatingPlanIds.first { it.isEmpty() }
    }

    private suspend fun recap(id: Long) = repository.getWorkoutRecord(id).first()!!.aiSummary

    @Test
    fun recapIsWrittenAndRewritten() = inForeground {
        val id = scenarios.progress()
        write { ai.generateWorkoutSummary(id) }
        val first = recap(id)
        assertNotNull(first)
        // written only once, unless asked
        write { ai.generateWorkoutSummary(id) }
        assertEquals(first, recap(id))
        write { ai.generateWorkoutSummary(id, regenerate = true) }
        assertNotEquals(first, recap(id))
    }

    @Test
    fun recapBlockedInTheBackgroundIsWrittenWhenOpened() = inForeground { activity ->
        val id = scenarios.decline()
        // e.g. the workout was finished from the watch
        activity.moveToState(Lifecycle.State.CREATED)
        delay(1_000)
        write { ai.generateWorkoutSummary(id) }
        assertNull(recap(id))
        activity.moveToState(Lifecycle.State.RESUMED)
        delay(500)
        write { ai.ensureWorkoutSummary(id) }
        assertNotNull(recap(id))
    }

    @Test
    fun planSummaryHasGuidelines() = inForeground {
        val id = scenarios.plan(WorkoutPlanGoal.HYPERTROPHY, WorkoutPlanDifficulty.BEGINNER, WorkoutPlanSplit.PPL)
        write { ai.ensurePlanSummary(id) }
        val summary = parsePlanAiSummary(repository.getPlan(id).first()!!.aiSummary!!)
        assertTrue(summary.summary.isNotBlank())
        assertTrue("${summary.guidelines}", summary.guidelines.size in 4..8)
    }

    @Test
    fun planSummaryIsShownWhileItIsWritten() = inForeground {
        val id = scenarios.plan(WorkoutPlanGoal.HYPERTROPHY, WorkoutPlanDifficulty.BEGINNER, WorkoutPlanSplit.PPL)
        ai.warmUp()
        delay(5_000)
        withTimeout(60_000) {
            val start = SystemClock.elapsedRealtime()
            ai.generatePlanSummary(id)
            val partial = ai.partialPlanSummaries.mapNotNull { it[id]?.let(::partialPlanSummary) }.first()
            val shown = SystemClock.elapsedRealtime() - start
            // not stored until it is complete
            assertNull(repository.getPlan(id).first()!!.aiSummary)
            val summary = repository.getPlan(id).mapNotNull { it?.aiSummary }.first()
            Log.i("OnDeviceAiTest", "First text after $shown ms, complete after ${SystemClock.elapsedRealtime() - start} ms")
            assertTrue(partial.isNotBlank() && summary.length > partial.length)
            ai.partialPlanSummaries.first { it.isEmpty() }
        }
    }

    @Test
    fun translationsAreDetected() {
        assertTrue(ai.isTranslated(Locale.ITALY))
        // debug builds do not have the translations of the Play Store
        assertFalse(ai.isTranslated(Locale.GERMANY))
    }

    private companion object {
        const val DB = "on-device-ai-test"
    }
}
