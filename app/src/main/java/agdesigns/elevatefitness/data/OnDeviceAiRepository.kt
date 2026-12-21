package agdesigns.elevatefitness.data

import agdesigns.elevatefitness.data.db.entity.AchievementType
import agdesigns.elevatefitness.data.db.entity.ExerciseRecordAndInfo
import agdesigns.elevatefitness.data.db.entity.ProgramExerciseAndInfo
import agdesigns.elevatefitness.data.db.entity.WorkoutAchievementAndInfo
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanDifficulty
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanGoal
import agdesigns.elevatefitness.data.db.entity.getPlanGoal
import agdesigns.elevatefitness.data.db.entity.getProgramDisplayName
import agdesigns.elevatefitness.shared.Equipment
import agdesigns.elevatefitness.shared.SetType
import agdesigns.elevatefitness.shared.maybeKgToLb
import agdesigns.elevatefitness.utils.OneRepMaxFormula
import agdesigns.elevatefitness.utils.oneRepMax
import agdesigns.elevatefitness.utils.totalLoad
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong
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
 * Only used when the user turns it on in the developer options ([PreferenceRepository.getOnDeviceAi],
 * ignored while developer mode is off).
 * It writes a summary and guidelines for newly generated workout plans, and a recap of each
 * finished workout.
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

    // workouts whose recap is being written
    private val _generatingWorkoutIds = MutableStateFlow<Set<Long>>(emptySet())
    val generatingWorkoutIds: StateFlow<Set<Long>> = _generatingWorkoutIds.asStateFlow()

    // base model reported by AICore (e.g. "nano-v4-fast"), null if unknown
    private val _modelName = MutableStateFlow<String?>(null)
    val modelName: StateFlow<String?> = _modelName.asStateFlow()

    /** Whether summaries are written and shown: the feature is on and developer mode is too. */
    val enabled: Flow<Boolean> = combine(
        preferences.getOnDeviceAi(),
        preferences.getDeveloperMode()
    ) { onDeviceAi, developerMode -> onDeviceAi && developerMode }

    val personality: Flow<Int> = preferences.getOnDeviceAiPersonality()

    suspend fun setPersonality(newValue: Int) = preferences.setOnDeviceAiPersonality(newValue)

    /** Turns the feature off, e.g. when the user reports it does not work well on their device. */
    suspend fun disable() = preferences.setOnDeviceAi(false)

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
        goal: WorkoutPlanGoal?,
        expertiseLevel: WorkoutPlanDifficulty?,
        regenerate: Boolean = false
    ) {
        appScope.launch {
            if (!_generatingPlanIds.tryAdd(planId)) return@launch
            try {
                if (!isReady("plan summary")) return@launch
                val answerLocale = answerLocale()
                val language = answerLocale.getDisplayLanguage(Locale.ENGLISH).ifBlank { "English" }
                val prompt = buildPlanPrompt(planId, goal, expertiseLevel, answerLocale, language)
                    ?: return@launch
                val text = generate(language, prompt, maxOutputTokens = 512, regenerate = regenerate)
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
     * Writes the summary of a plan again, more creatively than the first time, with the goal and
     * experience level the plan was generated with. Plans generated before those were stored
     * only have the goal in their name (if not renamed): whatever is missing is left out of
     * the prompt.
     */
    fun regeneratePlanSummary(planId: Long) {
        appScope.launch {
            val plan = repository.getPlan(planId).first() ?: return@launch
            generatePlanSummary(
                planId,
                plan.generatedGoal ?: getPlanGoal(plan.name),
                plan.generatedDifficulty,
                regenerate = true
            )
        }
    }

    /**
     * Writes a recap of a just finished workout (records, trend in its program, overall
     * consistency) and stores it in the workout record. Written only once: does nothing if the
     * workout already has one, unless [regenerate] is set: then it is written again, more
     * creatively. Call it after the achievements of the workout are computed.
     */
    fun generateWorkoutSummary(workoutId: Long, regenerate: Boolean = false) {
        appScope.launch {
            val record = repository.getWorkoutRecord(workoutId).first() ?: return@launch
            if ((record.aiSummary != null && !regenerate) || record.durationSeconds <= 0L) return@launch
            if (!_generatingWorkoutIds.tryAdd(workoutId)) return@launch
            try {
                if (!isReady("workout summary")) return@launch
                val answerLocale = answerLocale()
                val language = answerLocale.getDisplayLanguage(Locale.ENGLISH).ifBlank { "English" }
                val prompt = buildWorkoutPrompt(record, answerLocale, language) ?: return@launch
                val text = generate(language, prompt, maxOutputTokens = 320, regenerate = regenerate)
                if (text.isNotBlank()) {
                    repository.updateWorkoutRecordAiSummary(workoutId, text)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not generate workout summary", e)
            } finally {
                _generatingWorkoutIds.update { it - workoutId }
            }
        }
    }

    /** Adds [id] to the set, false if it was already there (that summary is being written). */
    private fun MutableStateFlow<Set<Long>>.tryAdd(id: Long): Boolean {
        var added: Boolean
        do {
            val current = value
            added = id !in current
        } while (added && !compareAndSet(current, current + id))
        return added
    }

    /** Whether the feature is on and the model ready; starts the download if it is missing. */
    private suspend fun isReady(what: String): Boolean {
        // only a developer option, do not run if developer mode was turned off
        if (!preferences.getOnDeviceAi().first() || !preferences.getDeveloperMode().first()) return false
        val currentStatus = refreshStatus()
        if (currentStatus != OnDeviceAiStatus.AVAILABLE) {
            Log.i(TAG, "Gemini Nano not available ($currentStatus), skipping $what")
            // be ready for the next time
            if (currentStatus == OnDeviceAiStatus.DOWNLOADABLE) downloadModel()
            return false
        }
        return true
    }

    /**
     * [regenerate]: the user asked for a new version, use a higher temperature (and a wider top K)
     * so it actually differs from the previous one.
     */
    private suspend fun generate(
        language: String,
        prompt: String,
        maxOutputTokens: Int,
        regenerate: Boolean
    ): String {
        val personality = preferences.getOnDeviceAiPersonality().first()
        val response = model.generateContent(
            generateContentRequest(
                SystemInstruction(
                    "You are an experienced strength coach inside a gym workout tracking app. " +
                    "You give concise, safe and practical advice. " +
                    personalityInstruction(personality) +
                    " Always answer in $language."
                ),
                TextPart(prompt)
            ) {
                temperature = if (regenerate) 0.8f else 0.3f
                topK = if (regenerate) 40 else 16
                this.maxOutputTokens = maxOutputTokens
            }
        )
        return response.candidates.firstOrNull()?.text?.trim().orEmpty()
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
        goal: WorkoutPlanGoal?,
        expertiseLevel: WorkoutPlanDifficulty?,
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
            null -> "not specified"
        }
        val levelText = when (expertiseLevel) {
            WorkoutPlanDifficulty.AUTO, null -> "not specified"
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

    /**
     * English prompt describing a finished workout: its sets, the records it unlocked, how it
     * compares with the previous sessions of the same program and the overall training
     * consistency. Names and numbers are in [answerLocale] (shown as [language]).
     */
    private suspend fun buildWorkoutPrompt(
        record: WorkoutRecord,
        answerLocale: Locale,
        language: String
    ): String? {
        val startDate = record.startDate ?: return null
        val exercises = repository.getWorkoutExerciseRecordsAndInfo(record.workoutId).first()
            .filter { it.reps.isNotEmpty() }
            .sortedWith(compareBy({ it.exerciseInWorkout }, { it.date }))
        if (exercises.isEmpty()) return null
        val achievements = repository.getWorkoutAchievements(record.workoutId).first()
        val imperial = preferences.getImperialSystem().first()
        val localizedContext = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(answerLocale) }
        )
        val numbers = NumberFormat.getNumberInstance(answerLocale)
            .apply { maximumFractionDigits = 1 }
        val unit = if (imperial) "lb" else "kg"
        val personality = preferences.getOnDeviceAiPersonality().first()
        fun weight(kg: Number) = "${numbers.format(maybeKgToLb(kg.toDouble(), imperial))} $unit"
        fun volume(kg: Number) = "${numbers.format(maybeKgToLb(kg.toDouble(), imperial).roundToLong())} $unit"
        fun minutes(seconds: Long) = "${(seconds + 30) / 60} min"
        fun daysAgo(date: ZonedDateTime): String =
            when (val days = ChronoUnit.DAYS.between(date.toLocalDate(), startDate.toLocalDate())) {
                0L -> "earlier the same day"
                1L -> "1 day before"
                else -> "$days days before"
            }

        // all finished workouts done before this one
        val previousWorkouts = repository.getWorkoutHistory().first()
            .filter { it.durationSeconds > 0 && it.startDate != null && it.workoutId != record.workoutId }
            .filter { it.startDate!!.isBefore(startDate) }
            .sortedBy { it.startDate }
        val previousInProgram = previousWorkouts.filter { it.extProgramId == record.extProgramId }
        val previousInProgramIds = previousInProgram.map { it.workoutId }.toSet()
        val previousWorkoutIds = previousWorkouts.map { it.workoutId }.toSet()
        val workoutDates = previousWorkouts.associate { it.workoutId to it.startDate!! }
        // previous sessions of each exercise, oldest first
        val history = repository.getExerciseRecordsAndEquipment(exercises.map { it.extExerciseId }.distinct())
            .first()
            .filter { it.extWorkoutId in previousWorkoutIds && it.reps.isNotEmpty() }
            .groupBy { it.extExerciseId }
            .mapValues { (_, records) -> records.sortedBy { it.date } }

        val rawProgramName = runCatching { repository.getProgram(record.extProgramId).first().name }
            .getOrNull()
        val unbound = rawProgramName == UNBOUND_WORKOUT_NAME
        val programName = rawProgramName?.let { getProgramDisplayName(it, localizedContext) }

        return buildString {
            appendLine("The user just finished a workout. Write a short recap of it for them.")
            appendLine()
            appendLine("TODAY'S WORKOUT")
            if (programName != null && !unbound) appendLine("Workout name: $programName")
            if (unbound) appendLine("Free workout, not part of a plan")
            appendLine("Duration: ${minutes(record.durationSeconds)} (${minutes(record.activeTimeSeconds)} of active time, the rest is resting)")
            appendLine("Total volume (weight x reps): ${volume(record.volume)}")
            appendLine("Sets done: ${exercises.sumOf { it.reps.size }}")
            appendLine("Effort rated by the user: ${record.intensityPercent.roundToInt()} out of 100")
            if (record.avgHeartRate != null && record.maxHeartRate != null) {
                appendLine("Heart rate: ${record.avgHeartRate} bpm on average, ${record.maxHeartRate} bpm at most")
            }
            appendLine("Exercises, in order:")
            exercises.forEach { exercise ->
                val name = localizedExerciseName(exercise, localizedContext)
                val sets = setsText(
                    exercise.reps, exercise.weights, exercise.setTypes, exercise.tare,
                    exercise.equipment, exercise.overriddenDurationBased, ::weight
                )
                appendLine("- $name: $sets")
                val previous = history[exercise.extExerciseId].orEmpty()
                val previousInThisProgram = previous.filter { it.extWorkoutId in previousInProgramIds }
                val last = previousInThisProgram.lastOrNull() ?: previous.lastOrNull()
                if (last == null) {
                    appendLine("  First time doing this exercise.")
                } else {
                    val where = if (last.extWorkoutId in previousInProgramIds) "in this workout" else "in another workout"
                    val lastSets = setsText(
                        last.reps, last.weights, last.setTypes, last.tare,
                        last.equipment, last.overriddenDurationBased, ::weight
                    )
                    appendLine("  Last time $where (${daysAgo(workoutDates[last.extWorkoutId] ?: last.date)}): $lastSets")
                    // progression over the last sessions, in the same program if possible
                    val trend = (previousInThisProgram.ifEmpty { previous }).takeLast(TREND_SESSIONS - 1)
                        .map { bestSet(it.reps, it.weights, it.setTypes, it.tare, it.equipment, exercise.nameResKey, it.overriddenDurationBased) } +
                        bestSet(exercise.reps, exercise.weights, exercise.setTypes, exercise.tare, exercise.equipment, exercise.nameResKey, exercise.overriddenDurationBased)
                    val validTrend = trend.filterNotNull()
                    if (validTrend.size == trend.size && trend.size >= 3) {
                        val metric = validTrend.first().first
                        if (validTrend.all { it.first == metric }) {
                            val values = validTrend.joinToString(", ") { (kind, value) ->
                                when (kind) {
                                    BestSet.ONE_REP_MAX -> weight(value)
                                    BestSet.REPS -> "${value.roundToInt()} reps"
                                    BestSet.SECONDS -> "${value.roundToInt()} s"
                                }
                            }
                            val metricName = when (metric) {
                                BestSet.ONE_REP_MAX -> "estimated one rep max"
                                BestSet.REPS -> "most reps in a set"
                                BestSet.SECONDS -> "longest set"
                            }
                            appendLine("  Trend of the $metricName over the last ${trend.size} sessions, oldest first, today last: $values")
                        }
                    }
                }
            }

            appendLine()
            appendLine("RECORDS SET TODAY")
            if (achievements.isEmpty()) {
                appendLine("None.")
            } else achievements.forEach { achievement ->
                appendLine("- ${achievementText(achievement, localizedContext, ::weight, ::volume, numbers)}")
            }

            appendLine()
            appendLine("PREVIOUS SESSIONS OF THIS WORKOUT")
            val recentInProgram = previousInProgram.takeLast(PROGRAM_HISTORY_SESSIONS)
            if (recentInProgram.isEmpty() || unbound) {
                appendLine("None, this is the first time.")
            } else {
                appendLine("Done ${previousInProgram.size} times before. Most recent sessions, oldest first:")
                recentInProgram.forEach {
                    appendLine("- ${daysAgo(it.startDate!!)}: volume ${volume(it.volume)}, duration ${minutes(it.durationSeconds)}")
                }
                appendLine("- today: volume ${volume(record.volume)}, duration ${minutes(record.durationSeconds)}")
            }

            appendLine()
            appendLine("OVERALL TRAINING")
            appendLine("Workouts completed so far, including today: ${previousWorkouts.size + 1}")
            val fourWeeksAgo = startDate.minusWeeks(4)
            val lastFourWeeks = previousWorkouts.count { !it.startDate!!.isBefore(fourWeeksAgo) } + 1
            val fourWeeksBefore = previousWorkouts.count {
                it.startDate!!.isBefore(fourWeeksAgo) && !it.startDate.isBefore(fourWeeksAgo.minusWeeks(4))
            }
            appendLine("Workouts in the last 4 weeks, including today: $lastFourWeeks (in the 4 weeks before: $fourWeeksBefore)")
            previousWorkouts.lastOrNull()?.let {
                appendLine("Previous workout of any kind: ${daysAgo(it.startDate!!)}")
            }

            appendLine()
            append("""
                Answer in $language with 3 to 5 sentences of plain text: no markdown, no asterisks, no lists, no headings, no title. Highlight the most notable records, say how today compares with the previous sessions of this workout and comment on the overall consistency. ${setbackInstruction(personality)} Only use the numbers given above, never invent any, and do not just repeat all of them. Talk directly to the user.
            """.trimIndent())
        }
    }

    /** Tone of the coach for the system instruction, by personality level (see [AI_PERSONALITY_MAX]). */
    private fun personalityInstruction(personality: Int): String = when (personality) {
        0 -> "Your personality is very encouraging and positive: warm, upbeat and enthusiastic. " +
            "Celebrate every bit of progress and effort, focus on what went well and present " +
            "anything that went worse as a normal part of the journey, with gentle suggestions."
        1 -> "Your personality is encouraging and positive: praise what went well and mention " +
            "what can improve in a supportive way."
        3 -> "Your personality is critical and direct: keep praise short and only for real " +
            "achievements, focus on what was weak or could be better and how to fix it. Be " +
            "straightforward, do not sugarcoat."
        4 -> "Your personality is very critical and direct: a strict, no-nonsense coach with " +
            "high standards. Skip compliments unless a result is truly remarkable, plainly point " +
            "out weaknesses, stalled progress and inconsistency, and say exactly what to do " +
            "better. Be blunt, but never insulting, and never push the user to train unsafely."
        else -> "Your personality is balanced: honest and friendly, acknowledge what went well " +
            "and clearly say what can improve, in a matter-of-fact tone."
    }

    /** How the workout recap should talk about what went worse, by personality level. */
    private fun setbackInstruction(personality: Int): String = when (personality) {
        0 -> "If something went worse, reassure the user that it is normal and give one gentle tip for next time."
        1 -> "If something went worse, say it kindly and give one practical tip for next time."
        3 -> "Clearly point out what went worse or could have been better and give one concrete tip for next time."
        4 -> "Bluntly point out what went worse or was not good enough and give one concrete correction for next time."
        else -> "If something went worse, say it plainly and give one practical tip for next time."
    }

    private enum class BestSet { ONE_REP_MAX, REPS, SECONDS }

    /**
     * Best working set of an exercise, by estimated one rep max when weight is used, else by
     * reps (or seconds, for duration based exercises).
     */
    private fun bestSet(
        reps: List<Int>,
        weights: List<Float>,
        setTypes: List<SetType>?,
        tare: Float,
        equipment: Equipment,
        nameResKey: String,
        durationBased: Boolean
    ): Pair<BestSet, Double>? {
        val working = reps.indices.filter { setTypes?.getOrNull(it) != SetType.WARMUP && reps[it] > 0 }
        if (working.isEmpty()) return null
        if (durationBased) return BestSet.SECONDS to working.maxOf { reps[it] }.toDouble()
        val loads = working.map { i -> i to load(weights.getOrNull(i) ?: 0f, tare, equipment, nameResKey) }
        if (loads.all { it.second <= 0f }) return BestSet.REPS to working.maxOf { reps[it] }.toDouble()
        return BestSet.ONE_REP_MAX to loads.maxOf { (i, load) ->
            oneRepMax(load, reps[i], OneRepMaxFormula.EPLEY).toDouble()
        }
    }

    // same rules as the achievements: only the added weight counts for body weight exercises
    private fun load(weight: Float, tare: Float, equipment: Equipment, nameResKey: String) =
        totalLoad(weight, tare, equipment, nameResKey, includeBodyweight = false)

    /** e.g. "3 sets: 8 x 60 kg, 8 x 60 kg, 6 x 65 kg (barbell, total weight including the bar)" */
    private fun setsText(
        reps: List<Int>,
        weights: List<Float>,
        setTypes: List<SetType>?,
        tare: Float,
        equipment: Equipment,
        durationBased: Boolean,
        weight: (Number) -> String
    ): String {
        val sets = reps.indices.map { i ->
            val w = weights.getOrNull(i) ?: 0f
            val amount = if (durationBased) "${reps[i]} s" else "${reps[i]}"
            val shown = when (equipment) {
                Equipment.BARBELL -> w * 2 + tare
                Equipment.BODY_WEIGHT -> w
                else -> w
            }
            val text = when {
                equipment == Equipment.BODY_WEIGHT && shown <= 0f -> amount
                equipment == Equipment.BODY_WEIGHT -> "$amount x +${weight(shown)}"
                shown <= 0f -> amount
                else -> "$amount x ${weight(shown)}"
            }
            if (setTypes?.getOrNull(i) == SetType.WARMUP) "$text (warm-up)" else text
        }
        val note = when (equipment) {
            Equipment.BARBELL -> " (barbell, total weight including the bar)"
            Equipment.DUMBBELL -> " (weight of each dumbbell)"
            Equipment.BODY_WEIGHT -> " (body weight, + is the added weight)"
            else -> ""
        }
        val what = if (durationBased) "seconds" else "reps"
        return "${reps.size} sets of $what x weight: ${sets.joinToString(", ")}$note"
    }

    private fun achievementText(
        achievement: WorkoutAchievementAndInfo,
        localizedContext: Context,
        weight: (Number) -> String,
        volume: (Number) -> String,
        numbers: NumberFormat
    ): String {
        val exercise = achievement.name?.let { name ->
            if (achievement.userDefined == false) localizedContext.getString(achievement.nameResource) else name
        }
        val previous = achievement.previousValue?.takeIf { it > 0.0 }
        val dumbbells = if (achievement.equipment == Equipment.DUMBBELL) " (both dumbbells together)" else ""
        val bodyWeight = if (achievement.equipment == Equipment.BODY_WEIGHT) " added" else ""
        val value = achievement.value
        return when (achievement.type) {
            AchievementType.HEAVIEST_WEIGHT -> "Heaviest$bodyWeight weight ever on $exercise: ${weight(value)}$dumbbells" +
                (achievement.secondaryValue?.let { " for ${it.roundToInt()} reps" } ?: "") +
                (previous?.let { " (previous best ${weight(it)})" } ?: "")
            AchievementType.ESTIMATED_ONE_REP_MAX -> "Best estimated one rep max ever on $exercise: ${weight(value)}$dumbbells" +
                (previous?.let { " (previous best ${weight(it)})" } ?: "")
            AchievementType.REP_RECORD -> "Most reps ever on $exercise: ${value.roundToInt()}" +
                (achievement.secondaryValue?.takeIf { it > 0.0 }?.let { " with ${weight(it)}$dumbbells" } ?: "") +
                (previous?.let { " (previous best ${it.roundToInt()})" } ?: "")
            AchievementType.EXERCISE_VOLUME -> "Most volume ever on $exercise in one workout: ${volume(value)}" +
                (previous?.let { " (previous best ${volume(it)})" } ?: "")
            AchievementType.LONGEST_DURATION -> "Longest set ever on $exercise: ${value.roundToInt()} s" +
                (previous?.let { " (previous best ${it.roundToInt()} s)" } ?: "")
            AchievementType.WORKOUT_VOLUME -> "Most volume ever in a single workout: ${volume(value)}" +
                (previous?.let { " (previous best ${volume(it)})" } ?: "")
            AchievementType.PROGRAM_VOLUME -> "Most volume ever in this workout: ${volume(value)}" +
                (previous?.let { " (previous best ${volume(it)})" } ?: "")
            AchievementType.WORKOUT_COUNT -> "Milestone: ${value.roundToInt()} workouts completed"
            AchievementType.LIFETIME_VOLUME -> "Milestone: ${volume(value)} lifted in total since the first workout"
            AchievementType.LONGEST_STREAK -> "New longest streak: ${numbers.format(value.roundToInt())} weeks in a row of consistent training"
        }
    }

    private fun localizedExerciseName(exercise: ExerciseRecordAndInfo, localizedContext: Context): String {
        val name = if (exercise.userDefined) exercise.name
            else localizedContext.getString(exercise.nameResource)
        val variation = if (exercise.variationResKey.isBlank()) exercise.variation
            else localizedContext.getString(exercise.variationResource)
        return if (variation.isNotBlank()) "$name ($variation)" else name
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

        // sessions of an exercise in the trend of its best set, today included
        private const val TREND_SESSIONS = 4
        // previous sessions of the same program described in the workout recap prompt
        private const val PROGRAM_HISTORY_SESSIONS = 5
        // name of the program of workouts started without a plan
        private const val UNBOUND_WORKOUT_NAME = "[Unbound Workout]"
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

/** The workout recap as written by the model, without any markdown it added anyway. */
fun cleanWorkoutAiSummary(raw: String): String =
    raw.lineSequence()
        .map { it.replace("**", "").replace("__", "").trim().trimStart('#', '-', '*', '•').trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" ")
