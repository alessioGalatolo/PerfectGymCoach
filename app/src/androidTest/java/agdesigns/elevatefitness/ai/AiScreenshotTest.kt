package agdesigns.elevatefitness.ai

import agdesigns.elevatefitness.data.HealthConnectRepository
import agdesigns.elevatefitness.data.OnDeviceAiRepository
import agdesigns.elevatefitness.data.OnDeviceAiStatus
import agdesigns.elevatefitness.data.PreferenceRepository
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.data.db.TestDatabases
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.navigation.HomeDestination
import agdesigns.elevatefitness.ui.screens.workout_recap.RecapViewModel
import agdesigns.elevatefitness.ui.screens.workout_recap.WorkoutRecap
import agdesigns.elevatefitness.ui.theme.ElevateFitnessTheme
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Screenshots of the recap for the Play Store (play_store/raw/ai_recap.png), with a real answer of
 * Gemini Nano on a made up history: emulators do not have it. Written to files/ai-eval/recap_*.png.
 */
@RunWith(AndroidJUnit4::class)
class AiScreenshotTest {
    private val context = TestDatabases.context
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun recap() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        TestDatabases.delete(DB)
        val db = TestDatabases.open(DB)
        try {
            val repository = Repository(db, context)
            val preferences = PreferenceRepository(TestDatabases.dataStore(scope), context)
            preferences.setOnDeviceAi(true)
            val ai = OnDeviceAiRepository(repository, preferences, scope, context)
            ai.acceptLanguage()
            assumeTrue(ai.refreshStatus() == OnDeviceAiStatus.AVAILABLE)
            val scenarios = AiScenarios(db, repository, preferences)
            scenarios.seedExercises()
            val id = scenarios.showcase()
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    // dark on purpose: a phone in dark mode can invert the colors of a light window
                    activity.setTheme(android.R.style.Theme_Material_NoActionBar)
                    activity.enableEdgeToEdge()
                    // the notifications of the phone are private
                    WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                        .hide(WindowInsetsCompat.Type.statusBars())
                    val viewModel = RecapViewModel(
                        repository, preferences, HealthConnectRepository(context, preferences, db), ai
                    )
                    activity.setContent {
                        ElevateFitnessTheme(darkTheme = true, dynamicColor = false) {
                            WorkoutRecap(DestinationsNavigator(HomeDestination), id, viewModel)
                        }
                    }
                }
                // opening the recap writes it
                withTimeout(60_000) {
                    repository.getWorkoutRecord(id).filterNotNull().first { it.aiSummary != null }
                }
                delay(3_000)
                screenshot("top")
                repeat(3) {
                    drag()
                    delay(1_000)
                    screenshot("${it + 1}")
                }
            }
        } finally {
            scope.cancel()
            db.close()
            TestDatabases.delete(DB)
        }
    }

    /** Scrolls down slowly. Unlike adb, this can only touch the windows of the app. */
    private fun drag() {
        val metrics = context.resources.displayMetrics
        val x = metrics.widthPixels / 2f
        val start = metrics.heightPixels * 0.7f
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, y: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            instrumentation.sendPointerSync(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, start)
        val distance = metrics.heightPixels * 0.13f
        for (step in 1..20) {
            send(MotionEvent.ACTION_MOVE, start - distance * step / 20)
            Thread.sleep(16)
        }
        Thread.sleep(200)
        send(MotionEvent.ACTION_UP, start - distance)
    }

    private fun screenshot(name: String) {
        val dir = File(context.filesDir, "ai-eval").apply { mkdirs() }
        File(dir, "recap_$name.png").outputStream().use {
            instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private companion object {
        const val DB = "ai-screenshot-test"
    }
}
