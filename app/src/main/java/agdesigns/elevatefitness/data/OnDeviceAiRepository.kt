package agdesigns.elevatefitness.data

import agdesigns.elevatefitness.data.db.entity.ProgramExerciseAndInfo
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanDifficulty
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanGoal
import agdesigns.elevatefitness.data.db.entity.getProgramDisplayName
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import android.util.Log
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class OnDeviceAiStatus {
    UNKNOWN,
    UNAVAILABLE,
    DOWNLOADABLE,
    DOWNLOADING,
    AVAILABLE,
    // Gemini Nano is there, but an older version than the one we support (see isSupportedModel)
    UNSUPPORTED_VERSION
}

/**
 * Summary and guidelines of a plan, as parsed from [agdesigns.elevatefitness.data.db.entity.WorkoutPlan.aiSummary].
 */
data class PlanAiSummary(
    val summary: String,
    val guidelines: List<String>
)

/**
 * On-device generative AI (Gemini Nano through the ML Kit Prompt API).
 *
 * Only used when the user turns it on in the settings ([PreferenceRepository.getOnDeviceAi]).
 * Currently it writes a summary and guidelines for newly generated workout plans.
 */
@Singleton
class OnDeviceAiRepository @Inject constructor(
    private val repository: Repository,
    private val preferences: PreferenceRepository,
    private val appScope: CoroutineScope,
    @param:ApplicationContext private val context: Context
) {
    private val model: GenerativeModel by lazy { Generation.getClient() }

    private val _status = MutableStateFlow(OnDeviceAiStatus.UNKNOWN)
    val status: StateFlow<OnDeviceAiStatus> = _status.asStateFlow()

    // bytes downloaded so far, null when no download is in progress
    private val _downloadedBytes = MutableStateFlow<Long?>(null)
    val downloadedBytes: StateFlow<Long?> = _downloadedBytes.asStateFlow()

    // plans whose summary is being written
    private val _generatingPlanIds = MutableStateFlow<Set<Long>>(emptySet())
    val generatingPlanIds: StateFlow<Set<Long>> = _generatingPlanIds.asStateFlow()

    // base model reported by AICore (e.g. "nano-v4-fast"), null if unknown
    private val _modelName = MutableStateFlow<String?>(null)
    val modelName: StateFlow<String?> = _modelName.asStateFlow()

    private var downloadJob: Job? = null

    suspend fun refreshStatus(): OnDeviceAiStatus {
        var name: String? = null
        val newStatus = try {
            when (model.checkStatus()) {
                FeatureStatus.AVAILABLE -> OnDeviceAiStatus.AVAILABLE
                FeatureStatus.DOWNLOADING -> OnDeviceAiStatus.DOWNLOADING
                FeatureStatus.DOWNLOADABLE -> OnDeviceAiStatus.DOWNLOADABLE
                else -> OnDeviceAiStatus.UNAVAILABLE
            }.let { featureStatus ->
                if (featureStatus == OnDeviceAiStatus.UNAVAILABLE) return@let featureStatus
                // may not be known before the model is downloaded
                name = try {
                    model.getBaseModelName().takeIf { it.isNotBlank() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.i(TAG, "Gemini Nano model name not available yet", e)
                    null
                }
                Log.i(TAG, "Gemini Nano status: $featureStatus, base model: $name")
                if (name != null && !isSupportedModel(name)) {
                    OnDeviceAiStatus.UNSUPPORTED_VERSION
                } else featureStatus
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not check Gemini Nano status", e)
            OnDeviceAiStatus.UNAVAILABLE
        }
        _modelName.value = name
        _status.value = newStatus
        return newStatus
    }

    /** Downloads the model if needed. Safe to call more than once. */
    fun downloadModel() {
        if (downloadJob?.isActive == true) return
        downloadJob = appScope.launch {
            val current = refreshStatus()
            if (current != OnDeviceAiStatus.DOWNLOADABLE && current != OnDeviceAiStatus.DOWNLOADING) {
                return@launch
            }
            _status.value = OnDeviceAiStatus.DOWNLOADING
            try {
                model.download().collect { downloadStatus ->
                    when (downloadStatus) {
                        is DownloadStatus.DownloadStarted -> _downloadedBytes.value = 0L
                        is DownloadStatus.DownloadProgress ->
                            _downloadedBytes.value = downloadStatus.totalBytesDownloaded
                        is DownloadStatus.DownloadCompleted -> _status.value = OnDeviceAiStatus.AVAILABLE
                        is DownloadStatus.DownloadFailed ->
                            Log.w(TAG, "Gemini Nano download failed", downloadStatus.e)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Gemini Nano download failed", e)
            } finally {
                _downloadedBytes.value = null
            }
            refreshStatus()
        }
    }

    /**
     * Writes a summary and guidelines for a freshly generated plan and stores them in the plan.
     * Runs in the application scope so it survives leaving the screen; does nothing if the
     * feature is off or the model is not ready.
     */
    fun generatePlanSummary(
        planId: Long,
        goal: WorkoutPlanGoal,
        expertiseLevel: WorkoutPlanDifficulty
    ) {
        appScope.launch {
            if (!preferences.getOnDeviceAi().first()) return@launch
            val currentStatus = refreshStatus()
            if (currentStatus != OnDeviceAiStatus.AVAILABLE) {
                Log.i(TAG, "Gemini Nano not available ($currentStatus), skipping plan summary")
                // be ready for the next plan
                if (currentStatus == OnDeviceAiStatus.DOWNLOADABLE) downloadModel()
                return@launch
            }
            _generatingPlanIds.update { it + planId }
            try {
                val answerLocale = answerLocale()
                val language = answerLocale.getDisplayLanguage(Locale.ENGLISH).ifBlank { "English" }
                val prompt = buildPlanPrompt(planId, goal, expertiseLevel, answerLocale, language)
                    ?: return@launch
                val response = model.generateContent(
                    generateContentRequest(
                        SystemInstruction(
                            "You are an experienced, encouraging strength coach inside a gym " +
                            "workout tracking app. You give concise, safe and practical advice. " +
                            "Always answer in $language."
                        ),
                        TextPart(prompt)
                    ) {
                        temperature = 0.3f
                        topK = 16
                        maxOutputTokens = 512
                    }
                )
                val text = response.candidates.firstOrNull()?.text?.trim().orEmpty()
                if (text.isNotBlank()) {
                    repository.updatePlanAiSummary(planId, text)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not generate plan summary", e)
            } finally {
                _generatingPlanIds.update { it - planId }
            }
        }
    }

    /**
     * The language to answer in: the one the app is shown in, English if the app is not
     * translated to it. The application context configuration can be stale after an in-app
     * language change, so this asks the sources of truth directly.
     */
    private suspend fun answerLocale(): Locale {
        val inAppLocale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales
                .takeIf { !it.isEmpty }?.get(0)
        } else null
        val appLocale = preferences.getLanguage().first()?.takeIf { it.isNotBlank() }
            ?.let { Locale.forLanguageTag(it) }
            ?: inAppLocale
            ?: LocaleList.getDefault()[0]
        return if (appLocale.language in APP_LANGUAGES) appLocale else Locale.ENGLISH
    }

    /** English prompt describing the plan, with names in [answerLocale] (shown as [language]). */
    private suspend fun buildPlanPrompt(
        planId: Long,
        goal: WorkoutPlanGoal,
        expertiseLevel: WorkoutPlanDifficulty,
        answerLocale: Locale,
        language: String
    ): String? {
        val programs = repository.getPrograms(planId).first()
            .sortedBy { it.orderInWorkoutPlan }
        if (programs.isEmpty()) return null
        val exercisesByProgram = repository.getProgramExercisesAndInfo(programs.map { it.programId })
            .first()
            .groupBy { it.extProgramId }

        // names in the language of the answer, so the model can reuse them
        val localizedContext = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(answerLocale) }
        )
        val goalText = when (goal) {
            WorkoutPlanGoal.HYPERTROPHY -> "hypertrophy (muscle growth)"
            WorkoutPlanGoal.STRENGTH -> "strength"
            WorkoutPlanGoal.ENDURANCE -> "muscular endurance"
            WorkoutPlanGoal.CARDIO -> "cardio"
        }
        val levelText = when (expertiseLevel) {
            WorkoutPlanDifficulty.AUTO -> "not specified"
            WorkoutPlanDifficulty.BEGINNER -> "beginner"
            WorkoutPlanDifficulty.INTERMEDIATE -> "intermediate"
            WorkoutPlanDifficulty.ADVANCED -> "advanced"
        }

        return buildString {
            appendLine("A workout plan was just generated for the user. Write a short summary of the plan and practical guidelines to follow it.")
            appendLine()
            appendLine("Goal: $goalText")
            appendLine("Experience level: $levelText")
            appendLine("Workouts per cycle: ${programs.size}. The workouts are done in order, then the cycle repeats.")
            programs.forEachIndexed { index, program ->
                appendLine()
                appendLine("Workout ${index + 1} (${getProgramDisplayName(program.name, localizedContext)}):")
                val exercises = exercisesByProgram[program.programId].orEmpty()
                    .sortedBy { it.orderInProgram }
                exercises.forEach { exercise ->
                    val name = localizedExerciseName(exercise, localizedContext, withVariation = true)
                    val reps = exercise.reps.distinct()
                    val repsText = if (reps.size == 1) "${reps.first()}" else "${reps.min()}-${reps.max()}"
                    val unit = if (exercise.overriddenDurationBased) "seconds" else "reps"
                    val rest = exercise.rest.distinct()
                    val restText = if (rest.size == 1) "${rest.first()}" else "${rest.min()}-${rest.max()}"
                    val superset = exercise.supersetExercise
                        ?.let { supersetId -> exercises.firstOrNull { it.programExerciseId == supersetId } }
                        ?.let { ", superset with ${localizedExerciseName(it, localizedContext, withVariation = false)}" }
                        .orEmpty()
                    appendLine("- $name: ${exercise.reps.size} sets of $repsText $unit, ${restText}s rest$superset")
                }
            }
            appendLine()
            append("""
                Answer in $language. Use exactly this format, with no markdown, no asterisks and no other text:
                SUMMARY: <2 or 3 sentences in $language on what the plan focuses on and how it is structured>
                GUIDELINES:
                - <guideline in $language>
                Write 4 to 6 guidelines, one sentence each, specific to this plan: progression, rest, warm-up, recovery and technique. Keep the words SUMMARY and GUIDELINES in English, write everything else in $language.
            """.trimIndent())
        }
    }

    private fun localizedExerciseName(
        exercise: ProgramExerciseAndInfo,
        localizedContext: Context,
        withVariation: Boolean
    ): String {
        val name = if (exercise.userDefined) exercise.name
            else localizedContext.getString(exercise.nameResource)
        if (!withVariation) return name
        val variation = if (exercise.variationResKey.isBlank()) exercise.variation
            else localizedContext.getString(exercise.variationResource)
        return if (variation.isNotBlank()) "$name ($variation)" else name
    }

    companion object {
        private const val TAG = "OnDeviceAiRepository"

        /**
         * Only Gemini Nano 4 for now: older versions write noticeably worse plans (and Italian).
         * AICore does not document the names getBaseModelName returns, the only documented
         * example is "nano-v4-fast"; accept any "nano-v4"/"nano-4" variant.
         */
        private val SUPPORTED_MODEL = Regex("nano[-_ ]?v?4", RegexOption.IGNORE_CASE)

        fun isSupportedModel(baseModelName: String) = SUPPORTED_MODEL.containsMatchIn(baseModelName)

        // languages the app is translated to, besides English
        private val APP_LANGUAGES = setOf("it")
    }
}

/**
 * Parses the model output stored in the plan. Tolerates the model not following the requested
 * format: anything that is not a guideline ends up in the summary.
 */
fun parsePlanAiSummary(raw: String): PlanAiSummary {
    val summaryLines = mutableListOf<String>()
    val guidelines = mutableListOf<String>()
    var inGuidelines = false
    raw.lineSequence()
        .map { it.replace("**", "").replace("__", "").trim().trimStart('#').trim() }
        .filter { it.isNotEmpty() }
        .forEach { line ->
            when {
                line.startsWith("SUMMARY", ignoreCase = true) && line.contains(':') -> {
                    inGuidelines = false
                    line.substringAfter(':').trim().takeIf { it.isNotEmpty() }?.let(summaryLines::add)
                }
                line.startsWith("GUIDELINES", ignoreCase = true) -> {
                    inGuidelines = true
                    line.substringAfter(':', "").trim().takeIf { it.isNotEmpty() }?.let(guidelines::add)
                }
                line.first() in "-*•" || line.matches(Regex("^\\d+[.)]\\s.*")) -> {
                    val content = line.trimStart('-', '*', '•', ' ').replace(Regex("^\\d+[.)]\\s+"), "")
                    if (content.isNotEmpty()) {
                        if (inGuidelines || summaryLines.isNotEmpty()) guidelines.add(content)
                        else summaryLines.add(content)
                    }
                }
                inGuidelines -> guidelines.add(line)
                else -> summaryLines.add(line)
            }
        }
    return PlanAiSummary(summaryLines.joinToString(" "), guidelines)
}
