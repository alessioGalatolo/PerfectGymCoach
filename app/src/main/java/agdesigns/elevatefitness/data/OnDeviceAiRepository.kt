package agdesigns.elevatefitness.data

import agdesigns.elevatefitness.utils.nameResource
import agdesigns.elevatefitness.utils.descriptionResource
import agdesigns.elevatefitness.utils.variationResource
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.AchievementType
import agdesigns.elevatefitness.data.db.entity.ExerciseRecordAndInfo
import agdesigns.elevatefitness.data.db.entity.ProgramExerciseAndInfo
import agdesigns.elevatefitness.data.db.entity.WorkoutAchievementAndInfo
import agdesigns.elevatefitness.data.db.entity.WorkoutPlan
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import agdesigns.elevatefitness.data.db.entity.getPlanGoal
import agdesigns.elevatefitness.utils.getProgramDisplayName
import agdesigns.elevatefitness.data.db.entity.getProgramMuscleKeys
import agdesigns.elevatefitness.shared.Equipment
import agdesigns.elevatefitness.shared.SetType
import agdesigns.elevatefitness.shared.maybeKgToLb
import agdesigns.elevatefitness.utils.CoachExercise
import agdesigns.elevatefitness.utils.CoachPlanExercise
import agdesigns.elevatefitness.utils.CoachPlanWorkout
import agdesigns.elevatefitness.utils.CoachSet
import agdesigns.elevatefitness.utils.CoachWorkout
import agdesigns.elevatefitness.utils.dropRepeatedList
import agdesigns.elevatefitness.utils.dropUnfinishedSentence
import agdesigns.elevatefitness.utils.isTwoLoadExercise
import agdesigns.elevatefitness.utils.languageName
import agdesigns.elevatefitness.utils.madeUpNumbers
import agdesigns.elevatefitness.utils.PlanPrompt
import agdesigns.elevatefitness.utils.planSummaryProblems
import agdesigns.elevatefitness.utils.planSummaryPrompt
import agdesigns.elevatefitness.utils.totalLoad
import agdesigns.elevatefitness.utils.workoutRecapPrompt
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import agdesigns.elevatefitness.utils.Log
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.common.StreamingCallback
import com.google.mlkit.genai.prompt.Candidate
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.AppScope
import kotlin.time.Clock
import kotlin.time.Instant
import agdesigns.elevatefitness.shared.toLocalDate
import agdesigns.elevatefitness.shared.minusDays
import agdesigns.elevatefitness.shared.minusWeeks
import kotlinx.datetime.daysUntil

enum class OnDeviceAiStatus {
    UNKNOWN,
    UNAVAILABLE,
    DOWNLOADABLE,
    DOWNLOADING,
    AVAILABLE,
    // Gemini Nano is there, but an older version than the one we support (see isSupportedModel)
    UNSUPPORTED_VERSION
}

/** The AI coach is on, but its model is not on the device (yet). */
data class OnDeviceAiMissingModel(
    val downloading: Boolean,
    // null if not known
    val downloadedBytes: Long? = null
)

/**
 * On-device generative AI (Gemini Nano through the ML Kit Prompt API).
 *
 * Only used when the user turns it on in the smart features ([PreferenceRepository.getOnDeviceAi]).
 * It writes a summary and guidelines for newly generated workout plans, and a recap of each
 * finished workout.
 */
@Inject
@SingleIn(AppScope::class)
class OnDeviceAiRepository(
    private val repository: Repository,
    private val preferences: PreferenceRepository,
    private val appScope: CoroutineScope,
    private val context: Context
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

    // what was written so far of the summaries in generatingPlanIds, as the model writes it
    private val _partialPlanSummaries = MutableStateFlow<Map<Long, String>>(emptyMap())
    val partialPlanSummaries: StateFlow<Map<Long, String>> = _partialPlanSummaries.asStateFlow()

    // workouts whose recap is being written
    private val _generatingWorkoutIds = MutableStateFlow<Set<Long>>(emptySet())
    val generatingWorkoutIds: StateFlow<Set<Long>> = _generatingWorkoutIds.asStateFlow()

    // base model reported by AICore (e.g. "nano-v4-fast"), null if unknown
    private val _modelName = MutableStateFlow<String?>(null)
    val modelName: StateFlow<String?> = _modelName.asStateFlow()

    /** Whether summaries are written and shown. */
    val enabled: Flow<Boolean> = preferences.getOnDeviceAi()

    /** Set when nothing can be written until the user downloads the model, null otherwise. */
    val missingModel: Flow<OnDeviceAiMissingModel?> = combine(enabled, _status, _downloadedBytes) { enabled, status, bytes ->
        when {
            !enabled -> null
            status == OnDeviceAiStatus.DOWNLOADABLE -> OnDeviceAiMissingModel(downloading = false)
            status == OnDeviceAiStatus.DOWNLOADING -> OnDeviceAiMissingModel(downloading = true, bytes)
            else -> null
        }
    }.distinctUntilChanged()

    /** Emits when the model is not missing anymore, to write the summary of the screen being shown. */
    val modelArrived: Flow<Unit> = missingModel.map { it != null }
        .distinctUntilChanged()
        .dropWhile { missing -> !missing }
        .filter { missing -> !missing }
        .map { }

    // language of the answers, null if not known yet (see refreshLanguage)
    private val _language = MutableStateFlow<String?>(null)

    /** Whether the answers are not in English, which Gemini Nano writes best. */
    val notInEnglish: Flow<Boolean> = _language.map { it != null && it != Locale.ENGLISH.language }

    /**
     * Whether the feature is on in a language the user was not warned about, i.e. the language
     * changed after turning it on. Nothing is written until they choose to keep it on.
     */
    val languageWarningNeeded: Flow<Boolean> = combine(
        enabled, notInEnglish, _language, preferences.getOnDeviceAiAcceptedLanguages(), _status
    ) { enabled, notInEnglish, language, accepted, status ->
        // not while the status is unknown: the coach may not work on this device
        enabled && notInEnglish && language !in accepted && status in
            setOf(OnDeviceAiStatus.AVAILABLE, OnDeviceAiStatus.DOWNLOADABLE, OnDeviceAiStatus.DOWNLOADING)
    }

    /** Checks the language again: call it when the app is shown, it can change in the settings. */
    fun refreshLanguage() {
        _language.value = answerLocale().language
    }

    /** The user accepted that the answers may be worse in the current language. */
    suspend fun acceptLanguage() {
        refreshLanguage()
        _language.value?.takeIf { it != Locale.ENGLISH.language }?.let { preferences.acceptOnDeviceAiLanguage(it) }
    }

    val personality: Flow<Int> = preferences.getOnDeviceAiPersonality()

    suspend fun setPersonality(newValue: Int) = preferences.setOnDeviceAiPersonality(newValue)

    /** Turns the feature off, e.g. when the user reports it does not work well on their device. */
    suspend fun disable() = preferences.setOnDeviceAi(false)

    private var downloadJob: Job? = null
    private val modelMutex = Mutex()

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

    /**
     * Downloads the model if needed. Safe to call more than once. It is a big download: call it only
     * when the user has just confirmed it, never on its own (not even to retry a failed one).
     */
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
     * Loads the model in memory, so that the next answer starts sooner: call it when one is likely
     * to be needed soon. Does nothing if the feature is off or the model is not ready.
     */
    fun warmUp() {
        appScope.launch {
            try {
                if (isReady("warm up")) modelMutex.withLock { model.warmup() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // not a problem, the model is loaded when it is used
                Log.i(TAG, "Could not warm up Gemini Nano", e)
            }
        }
    }

    /**
     * Writes a summary and guidelines for a freshly generated plan and stores them in the plan.
     * Runs in the application scope so it survives leaving the screen; does nothing if the
     * feature is off or the model is not ready.
     */
    fun generatePlanSummary(planId: Long, regenerate: Boolean = false) {
        appScope.launch {
            val plan = repository.getPlan(planId).first() ?: return@launch
            if (plan.aiSummary != null && !regenerate) return@launch
            if (!_generatingPlanIds.tryAdd(planId)) return@launch
            try {
                if (!isReady("plan summary")) return@launch
                val locale = answerLocale()
                val prompt = buildPlanPrompt(planId, locale) ?: return@launch
                val text = generate(
                    languageName(locale), prompt.text, regenerate,
                    clean = { dropRepeatedList(it, prompt.guidelines) },
                    onPartial = { partial -> _partialPlanSummaries.update { it + (planId to partial) } }
                ) {
                    planSummaryProblems(it, prompt.guidelines)
                }
                if (text.isNotBlank()) repository.updatePlanAiSummary(planId, text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not generate plan summary", e)
            } finally {
                _generatingPlanIds.update { it - planId }
                _partialPlanSummaries.update { it - planId }
            }
        }
    }

    /**
     * Writes a recap of a finished workout (how it went, records, consistency, advice) and stores
     * it in the workout record. Written only once: does nothing if the workout already has one,
     * unless [regenerate] is set: then it is written again, more creatively. Call it after the
     * achievements of the workout are computed.
     */
    fun generateWorkoutSummary(workoutId: Long, regenerate: Boolean = false) {
        appScope.launch {
            val record = repository.getWorkoutRecord(workoutId).first() ?: return@launch
            if ((record.aiSummary != null && !regenerate) || !record.isFinished) return@launch
            if (!_generatingWorkoutIds.tryAdd(workoutId)) return@launch
            try {
                if (!isReady("workout summary")) return@launch
                val locale = answerLocale()
                val prompt = buildWorkoutPrompt(record, locale) ?: return@launch
                val text = generate(languageName(locale), prompt, regenerate) {
                    madeUpNumbers(it, prompt).size
                }
                if (text.isNotBlank()) repository.updateWorkoutRecordAiSummary(workoutId, text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not generate workout summary", e)
            } finally {
                _generatingWorkoutIds.update { it - workoutId }
            }
        }
    }

    /**
     * Writes the summary of a recent plan if it is missing. Android only lets the app in the
     * foreground use the model, so the first attempt can fail (e.g. the app was closed right
     * away): call this when the plan is opened.
     */
    suspend fun ensurePlanSummary(planId: Long) {
        val plan = repository.getPlan(planId).first() ?: return
        if (lacksSummary(plan)) generatePlanSummary(planId)
    }

    /** Whether [plan] gets a summary as soon as the model can write it. Only generated plans have a goal. */
    fun lacksSummary(plan: WorkoutPlan) =
        plan.aiSummary == null && plan.generatedGoal != null && isRecent(plan.creationDate)

    /**
     * Same as [ensurePlanSummary] for the recap of a workout: when it is finished from the watch
     * the phone is usually locked, so it can only be written once the recap is opened.
     */
    suspend fun ensureWorkoutSummary(workoutId: Long) {
        val record = repository.getWorkoutRecord(workoutId).first() ?: return
        if (lacksSummary(record)) generateWorkoutSummary(workoutId)
    }

    /** Whether the workout gets a recap as soon as the model can write it. */
    fun lacksSummary(record: WorkoutRecord) =
        record.aiSummary == null && record.isFinished && record.startDate?.let(::isRecent) == true

    private fun isRecent(date: Instant) = date > Clock.System.now().minusDays(RECENT_DAYS)

    /** Adds [id] to the set, false if it was already there (that summary is being written). */
    private fun MutableStateFlow<Set<Long>>.tryAdd(id: Long): Boolean {
        var added: Boolean
        do {
            val current = value
            added = id !in current
        } while (added && !compareAndSet(current, current + id))
        return added
    }

    /** Whether the feature is on and the model ready. Never downloads it: the user has to ask for it. */
    private suspend fun isReady(what: String): Boolean {
        if (!enabled.first()) return false
        val currentStatus = refreshStatus()
        refreshLanguage()
        if (languageWarningNeeded.first()) {
            Log.i(TAG, "The user has to accept the current language first, skipping $what")
            return false
        }
        if (currentStatus != OnDeviceAiStatus.AVAILABLE) {
            Log.i(TAG, "Gemini Nano not available ($currentStatus), skipping $what")
            return false
        }
        return true
    }

    /**
     * Asks the model up to [MAX_ATTEMPTS] times, until [problems] finds none in the answer, and
     * returns the best one. [regenerate]: the user asked for a new version, use a higher
     * temperature (and a wider top K) so it actually differs from the previous one.
     * [onPartial] gets the text of the first attempt while it is written, not checked yet. The
     * other attempts are not reported, or the text being read would start again.
     */
    private suspend fun generate(
        language: String,
        prompt: String,
        regenerate: Boolean,
        clean: (String) -> String = { it },
        onPartial: ((String) -> Unit)? = null,
        problems: (String) -> Int
    ): String {
        val request = generateContentRequest(
            SystemInstruction(systemInstruction(language, preferences.getOnDeviceAiPersonality().first())),
            TextPart(prompt)
        ) {
            temperature = if (regenerate) 0.8f else 0.3f
            topK = if (regenerate) 40 else 16
            maxOutputTokens = MAX_OUTPUT_TOKENS
        }
        var best = ""
        var bestProblems = Int.MAX_VALUE
        for (attempt in 1..MAX_ATTEMPTS) {
            val candidate = try {
                // one request at a time, AICore refuses concurrent ones
                modelMutex.withLock { generateWhenFree(request, onPartial.takeIf { attempt == 1 }) }
            } catch (e: GenAiException) {
                // a previous answer with some problems is better than none
                if (best.isEmpty()) throw e
                break
            }
            var text = candidate?.text?.trim().orEmpty()
            if (candidate?.finishReason == Candidate.FinishReason.MAX_TOKENS) text = dropUnfinishedSentence(text)
            text = clean(text)
            if (text.isEmpty()) continue
            val found = problems(text)
            if (found < bestProblems) {
                best = text
                bestProblems = found
            }
            if (found == 0) break
            Log.i(TAG, "$found problems in the answer of Gemini Nano, attempt $attempt")
        }
        return best
    }

    /** Runs [request], waiting and trying again while AICore is busy. */
    private suspend fun generateWhenFree(
        request: GenerateContentRequest,
        onPartial: ((String) -> Unit)?
    ): Candidate? {
        var wait = FIRST_BUSY_WAIT
        repeat(MAX_BUSY_RETRIES) {
            try {
                return generateOnce(request, onPartial)
            } catch (e: GenAiException) {
                // the other errors (in the background, daily quota, ...) do not go away by waiting
                if (e.errorCode != GenAiException.ErrorCode.BUSY) throw e
                val asked = e.retryDelay?.toMillis() ?: 0L
                if (asked > MAX_BUSY_WAIT) throw e
                delay(maxOf(asked, wait))
                wait = minOf(wait * 2, MAX_BUSY_WAIT)
            }
        }
        return generateOnce(request, onPartial)
    }

    private suspend fun generateOnce(
        request: GenerateContentRequest,
        onPartial: ((String) -> Unit)?
    ): Candidate? {
        val response = if (onPartial == null) model.generateContent(request) else {
            val written = StringBuilder()
            // the callback only gets the new text, the response still has all of it
            model.generateContent(request, StreamingCallback { onPartial(written.append(it).toString()) })
        }
        return response.candidates.firstOrNull()
    }

    internal fun systemInstruction(language: String, personality: Int) =
        "You are an experienced strength coach inside a gym workout tracking app. " +
            "You give concise, safe and practical advice. " +
            personalityInstruction(personality) +
            " Always answer in $language."

    /**
     * The language the app is shown in. Besides the ones in this repository, the Play Store
     * translates the app to others, so this checks whether the strings are actually translated.
     * The application context configuration can be stale after an in-app language change, so this
     * asks the source of truth directly.
     */
    private fun answerLocale(): Locale {
        val inApp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales
        } else LocaleList.getEmptyLocaleList()
        val system = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).systemLocales
        } else LocaleList.getDefault()
        return listOf(inApp, system)
            .flatMap { locales -> List(locales.size()) { locales[it] } }
            .firstOrNull { it.language == Locale.ENGLISH.language || isTranslated(it) }
            ?: Locale.ENGLISH
    }

    /** Whether the app has strings in the language of [locale]: they are English if it does not. */
    internal fun isTranslated(locale: Locale): Boolean {
        val translated = localizedContext(locale)
        val english = localizedContext(Locale.ENGLISH)
        return TRANSLATION_PROBES.any { translated.getString(it) != english.getString(it) }
    }

    private fun localizedContext(locale: Locale): Context = context.createConfigurationContext(
        // a single locale, or the strings would come from the next one that is translated
        Configuration(context.resources.configuration).apply { setLocales(LocaleList(locale)) }
    )

    /** English prompt describing the plan, with names in [locale], to be answered in that language. */
    internal suspend fun buildPlanPrompt(planId: Long, locale: Locale): PlanPrompt? {
        val plan = repository.getPlan(planId).first() ?: return null
        val programs = repository.getPrograms(planId).first().sortedBy { it.orderInWorkoutPlan }
        val exercisesByProgram = repository.getProgramExercisesAndInfo(programs.map { it.programId })
            .first()
            .groupBy { it.extProgramId }
        // names in the language of the answer, so the model can reuse them
        val localizedContext = localizedContext(locale)
        val workouts = programs.mapNotNull { program ->
            val exercises = exercisesByProgram[program.programId].orEmpty().sortedBy { it.orderInProgram }
            if (exercises.isEmpty()) return@mapNotNull null
            CoachPlanWorkout(
                name = getProgramDisplayName(program.name, localizedContext),
                muscles = getProgramMuscleKeys(program.name),
                exercises = exercises.map { exercise ->
                    CoachPlanExercise(
                        name = localizedExerciseName(exercise, localizedContext),
                        reps = exercise.reps,
                        rest = exercise.rest,
                        durationBased = exercise.overriddenDurationBased,
                        supersetWith = exercise.supersetExercise
                            ?.let { id -> exercises.firstOrNull { it.programExerciseId == id } }
                            ?.let { localizedExerciseName(it, localizedContext) },
                        description = if (exercise.userDefined || exercise.descriptionResKey.isBlank()) exercise.description
                            else localizedContext.getString(exercise.descriptionResource)
                    )
                }
            )
        }
        if (workouts.isEmpty()) return null
        // plans generated before the goal was stored only have it in their name (if not renamed)
        return planSummaryPrompt(
            workouts, plan.generatedGoal ?: getPlanGoal(plan.name), plan.generatedDifficulty, languageName(locale)
        )
    }

    /**
     * English prompt with the conclusions on a finished workout (see [CoachWorkout]). Names and
     * numbers are in [locale], the language it asks to answer in.
     */
    internal suspend fun buildWorkoutPrompt(record: WorkoutRecord, locale: Locale): String? {
        val startDate = record.startDate ?: return null
        val exercises = repository.getWorkoutExerciseRecordsAndInfo(record.workoutId).first()
            .filter { it.reps.isNotEmpty() }
            .sortedWith(compareBy({ it.exerciseInWorkout }, { it.date }))
        if (exercises.isEmpty()) return null
        val imperial = preferences.getImperialSystem().first()
        val localizedContext = localizedContext(locale)
        val numbers = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }
        val unit = if (imperial) "lb" else "kg"
        fun weight(kg: Number) = "${numbers.format(maybeKgToLb(kg.toDouble(), imperial))} $unit"
        fun volume(kg: Number) = "${numbers.format(maybeKgToLb(kg.toDouble(), imperial).roundToLong())} $unit"
        fun daysBefore(date: Instant) =
            date.toLocalDate().daysUntil(startDate.toLocalDate()).toLong()

        // all finished workouts done before this one
        val previousWorkouts = repository.getWorkoutHistory().first()
            .filter { it.isFinished && it.startDate != null && it.startDate < startDate && it.workoutId != record.workoutId }
            .sortedBy { it.startDate }
        val previousWorkoutIds = previousWorkouts.map { it.workoutId }.toSet()

        val rawProgramName = runCatching { repository.getProgram(record.extProgramId).first().name }.getOrNull()
        val unbound = rawProgramName == null || rawProgramName == UNBOUND_WORKOUT_NAME
        val previousInProgram = if (unbound) emptyList()
            else previousWorkouts.filter { it.extProgramId == record.extProgramId }
        val previousInProgramIds = previousInProgram.map { it.workoutId }.toSet()

        // previous sessions of each exercise, oldest first
        val history = repository.getExerciseRecordsAndEquipment(exercises.map { it.extExerciseId }.distinct())
            .first()
            .filter { it.extWorkoutId in previousWorkoutIds && it.reps.isNotEmpty() }
            .sortedBy { it.date }
            .groupBy { it.extExerciseId }

        val coachExercises = exercises.mapNotNull { exercise ->
            val today = workingSets(
                exercise.reps, exercise.weights, exercise.setTypes, exercise.tare, exercise.equipment, exercise.nameResKey
            )
            if (today.isEmpty()) return@mapNotNull null
            // sessions of the same kind, from the same workout if possible
            val previous = history[exercise.extExerciseId].orEmpty()
                .filter { it.overriddenDurationBased == exercise.overriddenDurationBased }
            CoachExercise(
                name = localizedExerciseName(exercise, localizedContext),
                durationBased = exercise.overriddenDurationBased,
                weightNote = weightNote(exercise.equipment, exercise.nameResKey),
                today = today,
                previous = previous.filter { it.extWorkoutId in previousInProgramIds }.ifEmpty { previous }
                    .map { workingSets(it.reps, it.weights, it.setTypes, it.tare, it.equipment, it.nameResKey) }
                    .filter { it.isNotEmpty() }
            )
        }
        if (coachExercises.isEmpty()) return null

        val fourWeeksAgo = startDate.minusWeeks(4)
        val eightWeeksAgo = startDate.minusWeeks(8)
        val workout = CoachWorkout(
            name = if (unbound) null else getProgramDisplayName(rawProgramName, localizedContext),
            minutes = (record.durationSeconds + 30) / 60,
            volume = record.volume,
            // the default position of the slider, most likely left there
            effort = record.intensityPercent.roundToInt().takeIf { it != 50 },
            exercises = coachExercises,
            records = recordsInWords(
                repository.getWorkoutAchievements(record.workoutId).first(), localizedContext, ::weight, ::volume, numbers
            ),
            lastVolume = previousInProgram.lastOrNull()?.volume,
            lastDaysAgo = previousInProgram.lastOrNull()?.let { daysBefore(it.startDate!!) },
            daysSincePreviousWorkout = previousWorkouts.lastOrNull()?.let { daysBefore(it.startDate!!) },
            workoutsLastFourWeeks = previousWorkouts.count { it.startDate!! >= fourWeeksAgo } + 1,
            workoutsFourWeeksBefore = previousWorkouts
                .count { it.startDate!! < fourWeeksAgo && it.startDate >= eightWeeksAgo }
                .takeIf { previousWorkouts.firstOrNull()?.startDate?.let { it < eightWeeksAgo } == true }
        )
        return workoutRecapPrompt(
            workout, languageName(locale), preferences.getOnDeviceAiPersonality().first(), ::weight, ::volume
        )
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
            "straightforward, do not sugarcoat, but stay respectful."
        4 -> "Your personality is very critical and direct: a strict, no-nonsense coach with " +
            "high standards. Skip compliments unless a result is truly remarkable, and plainly point " +
            "out weaknesses and stalled progress. Be blunt and matter-of-fact, with respect for the user."
        else -> "Your personality is balanced: honest and friendly, acknowledge what went well " +
            "and clearly say what can improve, in a matter-of-fact tone."
    }

    private fun workingSets(
        reps: List<Int>,
        weights: List<Float>,
        setTypes: List<SetType>?,
        tare: Float,
        equipment: Equipment,
        nameResKey: String
    ): List<CoachSet> = reps.indices
        .filter { setTypes?.getOrNull(it) != SetType.WARMUP && reps[it] > 0 }
        .map { i ->
            val weight = weights.getOrNull(i) ?: 0f
            // same rules as the achievements: only the added weight counts for body weight exercises
            val load = totalLoad(weight, tare, equipment, nameResKey, includeBodyweight = false)
            CoachSet(
                amount = reps[i],
                // barbells are known by their total weight, dumbbells and cables by the one of each
                weight = if (equipment == Equipment.BARBELL) load else weight,
                load = load
            )
        }

    private fun weightNote(equipment: Equipment, nameResKey: String) = when {
        equipment == Equipment.DUMBBELL -> "per dumbbell"
        equipment == Equipment.BODY_WEIGHT -> "added"
        isTwoLoadExercise(nameResKey) -> "per side"
        else -> ""
    }

    /** Records in words, most notable first. Only one per exercise: they often come together. */
    private fun recordsInWords(
        achievements: List<WorkoutAchievementAndInfo>,
        localizedContext: Context,
        weight: (Number) -> String,
        volume: (Number) -> String,
        numbers: NumberFormat
    ): List<String> {
        val types = achievements.map { it.type }.toSet()
        val ofExercises = achievements.filter { it.type.isPersonalRecord }
            .groupBy { it.name }
            .mapNotNull { (_, records) -> records.minByOrNull { EXERCISE_RECORDS.indexOf(it.type) } }
            .sortedByDescending { record ->
                record.previousValue?.takeIf { it > 0 }?.let { record.value / it } ?: 0.0
            }
        val ofWorkout = achievements.filter {
            when (it.type) {
                AchievementType.LONGEST_STREAK, AchievementType.WORKOUT_VOLUME -> true
                AchievementType.PROGRAM_VOLUME -> AchievementType.WORKOUT_VOLUME !in types
                // everybody does the first one
                AchievementType.WORKOUT_COUNT -> it.value > 1
                else -> false
            }
        }
        return (ofExercises.take(2) + ofWorkout + ofExercises.drop(2))
            .map { recordInWords(it, localizedContext, weight, volume, numbers) }
    }

    private fun recordInWords(
        achievement: WorkoutAchievementAndInfo,
        localizedContext: Context,
        weight: (Number) -> String,
        volume: (Number) -> String,
        numbers: NumberFormat
    ): String {
        val exercise = achievement.name?.let { name ->
            if (achievement.userDefined == false) localizedContext.getString(achievement.nameResource) else name
        }
        // the same weight written for the sets
        fun load(total: Double) = when (achievement.equipment) {
            Equipment.DUMBBELL -> "${weight(total / 2)} per dumbbell"
            Equipment.BODY_WEIGHT -> "${weight(total)} added"
            else -> weight(total)
        }
        fun previous(text: (Double) -> String) =
            achievement.previousValue?.takeIf { it > 0.0 }?.let { " (before: ${text(it)})" }.orEmpty()
        val value = achievement.value
        fun count(number: Double) = numbers.format(number.roundToInt())
        return when (achievement.type) {
            AchievementType.HEAVIEST_WEIGHT -> "$exercise: heaviest weight ever, ${load(value)}${previous(::load)}"
            AchievementType.ESTIMATED_ONE_REP_MAX -> "$exercise: best estimated one rep max ever, ${load(value)}${previous(::load)}"
            AchievementType.REP_RECORD -> "$exercise: most reps ever, ${count(value)}" +
                achievement.secondaryValue?.takeIf { it > 0.0 }?.let { " with ${load(it)}" }.orEmpty() + previous(::count)
            AchievementType.EXERCISE_VOLUME -> "$exercise: most total weight lifted ever, ${volume(value)}${previous(volume)}"
            AchievementType.LONGEST_DURATION -> "$exercise: longest set ever, ${count(value)} seconds${previous(::count)}"
            AchievementType.WORKOUT_VOLUME -> "Most total weight ever lifted in a workout: ${volume(value)}${previous(volume)}"
            AchievementType.PROGRAM_VOLUME -> "Most total weight ever lifted in this workout: ${volume(value)}${previous(volume)}"
            AchievementType.WORKOUT_COUNT -> "Milestone: ${count(value)} workouts completed"
            AchievementType.LIFETIME_VOLUME -> "Milestone: ${volume(value)} lifted in total"
            AchievementType.LONGEST_STREAK -> "New longest streak: ${count(value)} weeks in a row of training"
        }
    }

    private fun localizedExerciseName(exercise: ExerciseRecordAndInfo, localizedContext: Context): String {
        val name = if (exercise.userDefined) exercise.name
            else localizedContext.getString(exercise.nameResource)
        val variation = if (exercise.variationResKey.isBlank()) exercise.variation
            else localizedContext.getString(exercise.variationResource)
        return if (variation.isNotBlank()) "$name ($variation)" else name
    }

    private fun localizedExerciseName(exercise: ProgramExerciseAndInfo, localizedContext: Context): String {
        val name = if (exercise.userDefined) exercise.name
            else localizedContext.getString(exercise.nameResource)
        val variation = if (exercise.variationResKey.isBlank()) exercise.variation
            else localizedContext.getString(exercise.variationResource)
        return if (variation.isNotBlank()) "$name ($variation)" else name
    }

    companion object {
        private const val TAG = "OnDeviceAiRepository"

        /**
         * Gemini Nano 3 and 4: older versions do not support system instructions. The prompts were
         * tried on Nano 4 and on Gemma 3n E2B, the open model closest to Nano 3.
         * AICore does not document the names getBaseModelName returns, the only documented
         * example is "nano-v4-fast"; accept any "nano-v4"/"nano-4" variant.
         */
        private val SUPPORTED_MODEL = Regex("nano[-_ ]?v?[34](?!\\d)", RegexOption.IGNORE_CASE)

        fun isSupportedModel(baseModelName: String) = SUPPORTED_MODEL.containsMatchIn(baseModelName)

        // some common strings, to know if the app is translated to a language
        private val TRANSLATION_PROBES = listOf(
            R.string.workout_ai_summary_generating,
            R.string.plan_ai_summary_generating,
            R.string.ai_feedback_what_went_wrong
        )

        // most notable first
        private val EXERCISE_RECORDS = listOf(
            AchievementType.HEAVIEST_WEIGHT,
            AchievementType.REP_RECORD,
            AchievementType.LONGEST_DURATION,
            AchievementType.ESTIMATED_ONE_REP_MAX,
            AchievementType.EXERCISE_VOLUME
        )

        // the prompts ask for much shorter answers, but some scripts need many tokens
        private const val MAX_OUTPUT_TOKENS = 1024
        private const val MAX_ATTEMPTS = 3
        private const val MAX_BUSY_RETRIES = 5
        private const val FIRST_BUSY_WAIT = 1_000L
        private const val MAX_BUSY_WAIT = 15_000L
        // for how long a missing summary is still written when the plan or workout is opened
        private const val RECENT_DAYS = 7L

        // name of the program of workouts started without a plan
        private const val UNBOUND_WORKOUT_NAME = "[Unbound Workout]"
    }
}
