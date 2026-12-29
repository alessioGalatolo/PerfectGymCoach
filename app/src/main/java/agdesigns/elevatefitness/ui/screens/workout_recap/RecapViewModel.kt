package agdesigns.elevatefitness.ui.screens.workout_recap

import agdesigns.elevatefitness.data.AI_PERSONALITY_DEFAULT
import agdesigns.elevatefitness.data.HealthConnectRepository
import agdesigns.elevatefitness.data.HealthConnectStatus
import agdesigns.elevatefitness.data.OnDeviceAiMissingModel
import agdesigns.elevatefitness.data.OnDeviceAiRepository
import agdesigns.elevatefitness.utils.cleanWorkoutAiSummary
import agdesigns.elevatefitness.data.PreferenceRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.data.db.entity.ExerciseRecordAndInfo
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import agdesigns.elevatefitness.data.db.entity.Gym
import agdesigns.elevatefitness.data.db.entity.WorkoutAchievementAndInfo
import agdesigns.elevatefitness.ui.common.CurrentColumnKey
import agdesigns.elevatefitness.ui.common.highlightSeriesKey
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.columnSeries
import com.patrykandpatrick.vico.compose.cartesian.data.lineSeries
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlin.time.Clock
import kotlin.time.Instant
import agdesigns.elevatefitness.shared.today
import agdesigns.elevatefitness.shared.toLocalDate
import kotlinx.datetime.yearsUntil

// exercise records are saved *after* the first set is done, this is an estimate of how long
// that first set took, used to find when the exercise actually started
private const val FIRST_SET_ESTIMATE_SECONDS = 30L
// extra margin before/after each exercise when slicing its heart rate data
private const val EXERCISE_HR_PADDING_SECONDS = 10L

enum class HealthConnectExportStatus {
    NOT_EXPORTED, EXPORTING, EXPORTED, ERROR
}

data class RecapState(
    val workoutId: Long = 0L,
    val userAge: Int = 30,
    val workoutRecord: WorkoutRecord? = null,
    val previousRecord: WorkoutRecord? = null,
    val previousWorkoutTotalSets: Int? = null,
    val programName: String = "",
    val olderRecords: List<WorkoutRecord> = emptyList(),
    val exerciseRecords: List<ExerciseRecordAndInfo> = emptyList(),
    val achievements: List<WorkoutAchievementAndInfo> = emptyList(),
    val volumeChartProducer: CartesianChartModelProducer = CartesianChartModelProducer(),
    val intensityChartProducer: CartesianChartModelProducer = CartesianChartModelProducer(),
    val caloriesChartProducer: CartesianChartModelProducer = CartesianChartModelProducer(),
    val timeChartProducer: CartesianChartModelProducer = CartesianChartModelProducer(),
    val hasHRData: Boolean = false,
    val maxHR: Double = 0.0,
    val minHR: Double = 0.0,
    val hrChartProducer: CartesianChartModelProducer = CartesianChartModelProducer(),
    val secondsToExercise: Map<Int, ExerciseRecordAndInfo> = emptyMap(),
    // per-second heart rate samples recorded while doing each exercise, keyed by recordId
    val exerciseHeartRates: Map<Long, List<Int>> = emptyMap(),
    val imperialSystem: Boolean = false,
    val index2date: Map<Int, Instant> = emptyMap(),
    val healthConnect: HealthConnectStatus = HealthConnectStatus(),
    val healthConnectExportStatus: HealthConnectExportStatus = HealthConnectExportStatus.NOT_EXPORTED,
    val healthConnectExportError: String? = null,
    // recap written by the on-device model, null if there is none (yet)
    val aiSummary: String? = null,
    val isGeneratingAiSummary: Boolean = false,
    // why the recap is not there, null if it is not because of the model
    val missingAiModel: OnDeviceAiMissingModel? = null,
    val aiPersonality: Int = AI_PERSONALITY_DEFAULT,
    val gyms: List<Gym> = emptyList(),
)

sealed class RecapEvent{
    data class SetWorkoutId(val workoutId: Long): RecapEvent()
    data object ExportToHealthConnect : RecapEvent()
    data object RefreshHealthConnectPermissions : RecapEvent()
    // writes the recap of a recent workout if it is missing
    data class EnsureAiSummary(val workoutId: Long) : RecapEvent()
    data object RegenerateAiSummary : RecapEvent()
    // only after the user confirmed the download
    data object DownloadAiModel : RecapEvent()
    data class SetAiPersonality(val personality: Int) : RecapEvent()
    data object DisableAi : RecapEvent()
    // moves the workout to another gym (or none)
    data class SelectGym(val gymId: Long?) : RecapEvent()
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class RecapViewModel(
    private val repository: Repository,
    private val preferences: PreferenceRepository,
    private val healthConnectRepository: HealthConnectRepository,
    private val onDeviceAi: OnDeviceAiRepository
): ViewModel() {
    private val _state = MutableStateFlow(RecapState())
    val state: StateFlow<RecapState> = _state.asStateFlow()

    private var retrieveWorkoutRecordJob: Job? = null
    private var retrieveInfoJob: Job? = null
    private var retrieveAchievementsJob: Job? = null
    private var retrieveAiSummaryJob: Job? = null


    init {
        viewModelScope.launch {
            repository.getGyms().collect { gyms -> _state.update { it.copy(gyms = gyms) } }
        }
        viewModelScope.launch {
            preferences.getImperialSystem().collect{ imperialSystem ->
                _state.update { it.copy(imperialSystem = imperialSystem) }
            }
        }
        // TODO: instead get resting HR and use that, should be more accurate
        viewModelScope.launch {
            preferences.getUserBirthday().collect { birthday ->
                val age = birthday.toLocalDate().yearsUntil(today())
                    .coerceIn(10, 100)
                _state.update { it.copy(userAge = age) }
            }
        }
        viewModelScope.launch {
            combine(
                state.map { it.workoutRecord }.distinctUntilChanged(),
                state.map { it.healthConnect.canExportWorkouts }.distinctUntilChanged(),
                state.map { it.programName }.distinctUntilChanged(),
                state.map { it.exerciseRecords }.distinctUntilChanged()
            ) { record, hasPermissions, programName, exerciseRecords ->
                if (record == null) return@combine
                // exercise records and program name are loaded together, wait for them
                if (exerciseRecords.isEmpty()) return@combine
                tryExportToHealthConnect(
                    record,
                    hasPermissions,
                    programName,
                    exerciseRecords
                )
            }.collect()
        }
    }

    fun onEvent(event: RecapEvent){
        when (event) {
            is RecapEvent.SelectGym -> {
                val workoutId = state.value.workoutId
                if (workoutId != 0L) viewModelScope.launch { repository.setWorkoutGym(workoutId, event.gymId) }
            }
            is RecapEvent.SetWorkoutId -> {
                if (event.workoutId != state.value.workoutId) {
                    _state.update { it.copy(
                        workoutId = event.workoutId,
                        healthConnectExportStatus = HealthConnectExportStatus.NOT_EXPORTED,
                        healthConnectExportError = null
                    ) }
                    retrieveAchievementsJob?.cancel()
                    retrieveAchievementsJob = viewModelScope.launch {
                        repository.getWorkoutAchievements(event.workoutId).collect { achievements ->
                            _state.update { it.copy(achievements = achievements) }
                        }
                    }
                    retrieveAiSummaryJob?.cancel()
                    retrieveAiSummaryJob = viewModelScope.launch {
                        launch {
                            combine(
                                repository.getWorkoutRecord(event.workoutId), onDeviceAi.missingModel
                            ) { record, missingModel ->
                                missingModel?.takeIf { record != null && onDeviceAi.lacksSummary(record) }
                            }.collect { missingModel -> _state.update { it.copy(missingAiModel = missingModel) } }
                        }
                        launch { onDeviceAi.modelArrived.collect { onDeviceAi.ensureWorkoutSummary(event.workoutId) } }
                        combine(
                            repository.getWorkoutRecord(event.workoutId)
                                .map { it?.aiSummary }
                                .distinctUntilChanged(),
                            onDeviceAi.generatingWorkoutIds,
                            onDeviceAi.enabled,
                            onDeviceAi.personality
                        ) { aiSummary, generatingIds, aiEnabled, personality ->
                            // hidden once the user turns the feature off
                            _state.update { it.copy(
                                aiSummary = aiSummary?.takeIf { aiEnabled }?.let(::cleanWorkoutAiSummary),
                                isGeneratingAiSummary = aiEnabled && event.workoutId in generatingIds,
                                aiPersonality = personality
                            ) }
                        }.collect()
                    }
                    retrieveWorkoutRecordJob?.cancel()
                    retrieveWorkoutRecordJob = viewModelScope.launch {
                        repository.getWorkoutRecord(event.workoutId).filterNotNull().collect{ workoutRecord ->
                            _state.update { it.copy(
                                workoutRecord = workoutRecord
                            ) }
                            retrieveInfoJob?.cancel()
                            retrieveInfoJob = viewModelScope.launch {
                                combine(
                                    repository.getWorkoutRecordsByProgram(state.value.workoutRecord!!.extProgramId),
                                    repository.getWorkoutExerciseRecordsAndInfo(event.workoutId),
                                    repository.getWorkoutRecord(event.workoutId).filterNotNull()
                                ) { olderRecords, exerciseRecords, workoutRecord ->
                                    // TODO: maybe limit max number of records?
                                    // TODO: also maybe get stats from similar workouts
                                    val sortedRecords = olderRecords
                                        .filter { it.durationSeconds > 0 }
                                        .sortedBy { it.startDate }
                                    val sortedDistinctExercises = exerciseRecords
                                        .distinct()
                                        .filter { it.reps.isNotEmpty() }  // only keep records with actual data inside
                                        .sortedBy { it.date }
                                    val index2date =
                                        sortedRecords.mapIndexed { index, workoutRecord ->
                                            index to (workoutRecord.startDate
                                                ?: (state.value.exerciseRecords.firstOrNull()?.date
                                                    ?: Clock.System.now()))
                                        }.toMap()
                                    state.value.volumeChartProducer.runTransaction {
                                        lineSeries {
                                            series(
                                                sortedRecords.indices.toList(),
                                                sortedRecords.map { it.volume })
                                            series(
                                                listOf(sortedRecords.indexOfFirst { it.workoutId == workoutRecord.workoutId }),
                                                listOf(workoutRecord.volume)
                                            )
                                        }
                                        extras {
                                            it[highlightSeriesKey] = listOf(1)
                                        }
                                    }
                                    state.value.intensityChartProducer.runTransaction {
                                        lineSeries {
                                            series(
                                                sortedRecords.indices.toList(),
                                                sortedRecords.map { it.intensityPercent }
                                            )
                                            series(
                                                listOf(sortedRecords.indexOfFirst { it.workoutId == workoutRecord.workoutId }),
                                                listOf(workoutRecord.intensityPercent)
                                            )
                                        }
                                        extras {
                                            it[highlightSeriesKey] = listOf(1)
                                        }
                                    }
                                    state.value.caloriesChartProducer.runTransaction {
                                        columnSeries {
                                            series(
                                                sortedRecords.indices.toList(),
                                                sortedRecords.map { it.calories })
                                        }
                                        extras {
                                            it[CurrentColumnKey] =
                                                sortedRecords.indexOfFirst { it.workoutId == workoutRecord.workoutId }
                                            it[highlightSeriesKey] =
                                                listOf(1)  // doesn't make sense but is used to compute legend
                                        }
                                    }
                                    state.value.timeChartProducer.runTransaction {
                                        lineSeries {
                                            series(
                                                sortedRecords.indices.toList(),
                                                sortedRecords.map { it.durationSeconds / 60.0 })
                                            series(
                                                sortedRecords.indices.toList(),
                                                sortedRecords.map { it.activeTimeSeconds / 60.0})
                                            series(
                                                listOf(sortedRecords.indexOfFirst { it.workoutId == workoutRecord.workoutId }),
                                                listOf(workoutRecord.durationSeconds / 60.0)
                                            )
                                            series(
                                                listOf(sortedRecords.indexOfFirst { it.workoutId == workoutRecord.workoutId }),
                                                listOf(workoutRecord.activeTimeSeconds / 60.0)
                                            )
                                        }
                                        extras {
                                            it[highlightSeriesKey] = listOf(2, 3)
                                        }
                                    }
                                    var maxHR = 0.0
                                    var minHR = 0.0
                                    var hasHRData = false
                                    var secondsToExercise: MutableMap<Int, ExerciseRecordAndInfo> = mutableMapOf()
                                    val exerciseHeartRates = mutableMapOf<Long, List<Int>>()
                                    if (workoutRecord.heartRates != null) {
                                        val hrMax = workoutRecord.heartRates.max()
                                        val hrMin = workoutRecord.heartRates.min()
                                        hasHRData = true
                                        maxHR = (hrMax + (10 - hrMax % 10)).toDouble()
                                        minHR = (hrMin - (hrMin % 10)).toDouble()
                                        state.value.hrChartProducer.runTransaction {
                                            lineSeries {
                                                series(
                                                    workoutRecord.heartRates.indices.toList(),
                                                    workoutRecord.heartRates
                                                )
                                            }
                                        }
                                        val workoutStart = workoutRecord.startDate
                                        if (workoutStart != null) {
                                            var recordsIndex = 0
                                            var currentRecord = sortedDistinctExercises.getOrNull(0)
                                            var nextOffsetSeconds = sortedDistinctExercises.getOrNull(1)?.date?.let {
                                                (it - workoutStart).inWholeSeconds
                                            }
                                            for (second in workoutRecord.heartRates.indices) {
                                                // second from watch's perspective + offset from
                                                // watch to phone + 20 seconds because exercise record
                                                // is recorded *after* the first set is done
                                                val secondWithOffset = second + (workoutRecord.watchOffsetSeconds ?: 0L) + FIRST_SET_ESTIMATE_SECONDS
                                                if (nextOffsetSeconds != null && secondWithOffset >= nextOffsetSeconds) {
                                                    currentRecord = sortedDistinctExercises.getOrNull(++recordsIndex)
                                                    nextOffsetSeconds = sortedDistinctExercises.getOrNull(recordsIndex + 1)?.date?.let {
                                                        (it - workoutStart).inWholeSeconds
                                                    }
                                                }
                                                if (currentRecord == null)
                                                    break
                                                secondsToExercise[second] = currentRecord
                                            }
                                            // slice heart rates for each exercise: from its (estimated)
                                            // start to the start of the next one, with some padding
                                            val heartRates = workoutRecord.heartRates
                                            val watchOffset = workoutRecord.watchOffsetSeconds ?: 0L
                                            val exerciseStarts = sortedDistinctExercises.map {
                                                (it.date - workoutStart).inWholeSeconds - FIRST_SET_ESTIMATE_SECONDS
                                            }
                                            sortedDistinctExercises.forEachIndexed { index, exercise ->
                                                val start = exerciseStarts[index] - EXERCISE_HR_PADDING_SECONDS
                                                val end = (exerciseStarts.getOrNull(index + 1)
                                                    ?: workoutRecord.durationSeconds) + EXERCISE_HR_PADDING_SECONDS
                                                // convert from phone time to watch sample index (1 sample per second)
                                                val from = (start - watchOffset).coerceAtLeast(0L).toInt()
                                                val to = (end - watchOffset).coerceAtMost(heartRates.size.toLong()).toInt()
                                                if (from < to)
                                                    exerciseHeartRates[exercise.recordId] = heartRates.subList(from, to).toList()
                                            }
                                        }
                                    }
                                    // Fetch program name for Health Connect export
                                    val programName = runCatching {
                                        repository.getProgram(workoutRecord.extProgramId)
                                            .first().name
                                    }.getOrDefault("")
                                    val currentIndex = sortedRecords.indexOfFirst { it.workoutId == workoutRecord.workoutId }
                                    // only set previous record workout if current is the last one
                                    // (i.e., the screen is the result of finishing a workout, not coming from history)

                                    val previousRecord = if (currentIndex < sortedRecords.size - 1) {
                                        null
                                    } else {
                                        sortedRecords.getOrNull(currentIndex - 1)
                                    }
                                    val previousWorkoutTotalSets = previousRecord?.let { prev ->
                                        repository.getWorkoutExerciseRecordsAndInfo(prev.workoutId)
                                            .first()
                                            .filter { it.reps.isNotEmpty() }
                                            .sumOf { it.reps.size }
                                    }
                                    _state.update {
                                        it.copy(
                                            olderRecords = sortedRecords,
                                            exerciseRecords = sortedDistinctExercises,
                                            workoutRecord = workoutRecord,
                                            previousRecord = previousRecord,
                                            previousWorkoutTotalSets = previousWorkoutTotalSets,
                                            programName = programName,
                                            index2date = index2date,
                                            hasHRData = hasHRData,
                                            maxHR = maxHR,
                                            minHR = minHR,
                                            secondsToExercise = secondsToExercise,
                                            exerciseHeartRates = exerciseHeartRates
                                        )
                                    }

                                }.collect()
                            }
                        }
                    }
                }
            }
            is RecapEvent.ExportToHealthConnect -> {
                tryExportToHealthConnect(
                    state.value.workoutRecord,
                    state.value.healthConnect.canExportWorkouts,
                    state.value.programName,
                    state.value.exerciseRecords
                )
            }
            is RecapEvent.RefreshHealthConnectPermissions -> {
                viewModelScope.launch {
                    val status = healthConnectRepository.getStatus()
                    _state.update { it.copy(healthConnect = status) }
                }
            }
            is RecapEvent.EnsureAiSummary -> {
                viewModelScope.launch { onDeviceAi.ensureWorkoutSummary(event.workoutId) }
            }
            is RecapEvent.RegenerateAiSummary -> {
                onDeviceAi.generateWorkoutSummary(state.value.workoutId, regenerate = true)
            }
            is RecapEvent.DownloadAiModel -> onDeviceAi.downloadModel()
            is RecapEvent.SetAiPersonality -> {
                viewModelScope.launch { onDeviceAi.setPersonality(event.personality) }
            }
            is RecapEvent.DisableAi -> {
                viewModelScope.launch { onDeviceAi.disable() }
            }
        }
    }

    private fun tryExportToHealthConnect(
        record: WorkoutRecord?,
        hasPermissions: Boolean,
        programName: String,
        exerciseRecords: List<ExerciseRecordAndInfo>
    ) {
        if (record == null) return
        // also if the permissions were revoked in the meantime
        if (record.healthRecordId != null) {
            _state.update { it.copy(healthConnectExportStatus = HealthConnectExportStatus.EXPORTED) }
            return
        }
        if (!hasPermissions) return
        // avoid exporting the same workout twice
        when (state.value.healthConnectExportStatus) {
            HealthConnectExportStatus.EXPORTING, HealthConnectExportStatus.EXPORTED -> return
            else -> Unit
        }
        _state.update {
            it.copy(
                healthConnectExportStatus = HealthConnectExportStatus.EXPORTING,
                healthConnectExportError = null
            )
        }
        viewModelScope.launch {
            healthConnectRepository.writeWorkout(
                record,
                programName,
                exerciseRecords
            ).onSuccess { healthRecordId ->
                _state.update { it.copy(healthConnectExportStatus = HealthConnectExportStatus.EXPORTED) }
                healthRecordId?.let { repository.updateWorkoutRecordHealthId(record.workoutId, it) }
            }.onFailure { e ->
                _state.update {
                    it.copy(
                        healthConnectExportStatus = HealthConnectExportStatus.ERROR,
                        healthConnectExportError = e.message ?: e.javaClass.simpleName
                    )
                }
            }
        }
    }
}
