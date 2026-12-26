package agdesigns.elevatefitness.ai

import agdesigns.elevatefitness.data.OnDeviceAiRepository
import agdesigns.elevatefitness.data.PreferenceRepository
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.data.db.TestDatabases
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanDifficulty
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanGoal
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanSplit
import agdesigns.elevatefitness.utils.languageName
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale

/**
 * Tools to evaluate the prompts of the AI coach by hand on a phone with Gemini Nano: they check
 * nothing, see [OnDeviceAiTest] for the actual tests. Files are in the app's files/ai-eval.
 */
@RunWith(AndroidJUnit4::class)
class AiEvalTest {
    private val context = TestDatabases.context
    private val dir = File(context.filesDir, "ai-eval").apply { mkdirs() }

    /** Writes the prompts of all scenarios to files/ai-eval/prompts.json. */
    @Test
    fun dumpPrompts() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        TestDatabases.delete(DB)
        val db = TestDatabases.open(DB)
        try {
            val repository = Repository(db, context)
            val preferences = PreferenceRepository(TestDatabases.dataStore(scope), context)
            val ai = OnDeviceAiRepository(repository, preferences, scope, context)
            val scenarios = AiScenarios(db, repository, preferences)
            scenarios.seedExercises()
            val out = JSONArray()
            suspend fun add(id: String, language: Locale, personality: Int, prompt: String?) {
                out.put(
                    JSONObject().put("id", id).put("language", language.language)
                        .put("personality", personality)
                        .put("system", ai.systemInstruction(languageName(language), personality))
                        .put("prompt", prompt)
                )
            }
            val languages = listOf(Locale.ENGLISH, Locale.ITALIAN)
            val plans = listOf(
                "plan-beginner" to scenarios.plan(WorkoutPlanGoal.HYPERTROPHY, WorkoutPlanDifficulty.BEGINNER, WorkoutPlanSplit.FULL_BODY),
                "plan-ppl" to scenarios.plan(WorkoutPlanGoal.HYPERTROPHY, WorkoutPlanDifficulty.ADVANCED, WorkoutPlanSplit.PPL),
                "plan-strength" to scenarios.plan(WorkoutPlanGoal.STRENGTH, WorkoutPlanDifficulty.ADVANCED, WorkoutPlanSplit.UPPER_LOWER),
                "plan-cardio" to scenarios.plan(WorkoutPlanGoal.CARDIO, WorkoutPlanDifficulty.BEGINNER, WorkoutPlanSplit.AUTO)
            )
            for ((id, planId) in plans) for (l in languages) add(id, l, 2, ai.buildPlanPrompt(planId, l)?.text)
            // the Play Store translates the app to more languages than the ones in the repository
            val others = listOf("es", "de", "fr", "pt-BR", "pl", "tr", "ja", "zh-CN", "hi", "ar").map(Locale::forLanguageTag)
            for (l in others) add("plan-ppl", l, 2, ai.buildPlanPrompt(plans[1].second, l)?.text)
            // one at a time: each scenario is a different user, with no other workouts
            val workouts = listOf<Pair<String, suspend () -> Long>>(
                "progress" to scenarios::progress, "decline" to scenarios::decline,
                "first" to scenarios::firstEver, "plateau" to scenarios::plateau, "long" to scenarios::long
            )
            for ((id, seed) in workouts) {
                db.openHelper.writableDatabase.apply {
                    execSQL("DELETE FROM WorkoutAchievement")
                    execSQL("DELETE FROM ExerciseRecord")
                    execSQL("DELETE FROM WorkoutRecord")
                }
                val workoutId = seed()
                val record = repository.getWorkoutRecord(workoutId).first()!!
                if (id == "decline" || id == "progress") for (l in others) add(id, l, 2, ai.buildWorkoutPrompt(record, l))
                for (l in languages) for (p in listOf(0, 2, 4)) {
                    preferences.setOnDeviceAiPersonality(p)
                    add(id, l, p, ai.buildWorkoutPrompt(record, l))
                }
            }
            File(dir, "prompts.json").writeText(out.toString())
        } finally {
            db.close()
            TestDatabases.delete(DB)
            scope.cancel()
        }
    }

    /**
     * Runs the requests in files/ai-eval/requests.json (skipped if there are none) and writes
     * files/ai-eval/results.json, one line each.
     */
    @Test
    fun runRequests() = runBlocking {
        val requests = File(dir, "requests.json")
        assumeTrue(requests.exists())
        val results = File(dir, "results.json").apply { writeText("") }
        val model = Generation.getClient()
        // AICore refuses to run for apps in the background
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            results.appendText(
                JSONObject().put("model", model.getBaseModelName()).put("status", model.checkStatus())
                    .put("tokenLimit", model.getTokenLimit())
                    .put("thinking", model.isThinkingModeAvailable()).toString() + "\n"
            )
            val array = JSONArray(requests.readText())
            for (i in 0 until array.length()) {
                val r = array.getJSONObject(i)
                val out = JSONObject().put("id", r.getString("id"))
                val request = generateContentRequest(
                    SystemInstruction(r.getString("system")), TextPart(r.getString("prompt"))
                ) {
                    temperature = r.optDouble("temperature", 0.3).toFloat()
                    topK = r.optInt("topK", 16)
                    maxOutputTokens = r.optInt("maxTokens", 320)
                    enableThinking = r.optBoolean("thinking", false)
                }
                for (attempt in 0 until 4) {
                    val start = SystemClock.elapsedRealtime()
                    try {
                        out.put("inputTokens", model.countTokens(request).totalTokens)
                        val candidate = model.generateContent(request).candidates.firstOrNull()
                        out.put("ms", SystemClock.elapsedRealtime() - start)
                            .put("finish", candidate?.finishReason).put("text", candidate?.text)
                        break
                    } catch (e: GenAiException) {
                        out.put("ms", SystemClock.elapsedRealtime() - start).put("attempts", attempt + 1)
                            .put("error", "${e.errorCode} ${e.message} retry=${e.retryDelay}")
                        if (e.errorCode != GenAiException.ErrorCode.BUSY) break
                        delay(2000L shl attempt)
                    }
                }
                results.appendText(out.toString() + "\n")
            }
        }
        requests.delete()
        Unit
    }

    private companion object {
        const val DB = "ai-eval-test"
    }
}
