package agdesigns.elevatefitness.ui.screens.statistics

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.PreferenceRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.data.db.entity.Exercise
import agdesigns.elevatefitness.data.db.entity.ExerciseRecordAndEquipment
import agdesigns.elevatefitness.data.db.entity.Exercise.Muscle
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord.WorkoutIntensity
import agdesigns.elevatefitness.ui.common.BestColumnKey
import agdesigns.elevatefitness.ui.common.MeanLineKey
import agdesigns.elevatefitness.utils.StreakWorkout
import agdesigns.elevatefitness.utils.VolumeComparison
import agdesigns.elevatefitness.utils.calculateWeeklyStreaks
import agdesigns.elevatefitness.utils.collectWhileObserved
import agdesigns.elevatefitness.utils.computeVolume
import agdesigns.elevatefitness.utils.generateVolumeProgressionData
import agdesigns.elevatefitness.utils.getVolumeComparison
import android.util.Log
import agdesigns.elevatefitness.shared.Equipment
import agdesigns.elevatefitness.shared.SetType
import agdesigns.elevatefitness.shared.maybeKgToLb
import agdesigns.elevatefitness.ui.common.WorkoutFrequencyLabelsKey
import agdesigns.elevatefitness.ui.common.chartColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import com.jaikeerthick.composable_graphs.composables.donut.model.DonutData
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.columnSeries
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.collections.filter
import kotlin.collections.indexOfLast
import kotlin.collections.indices
import kotlin.collections.map
import kotlin.collections.mapIndexed
import kotlin.collections.maxOfOrNull
import kotlin.collections.sum
import kotlin.collections.toList

// StatisticsState.kt
data class StatisticsState(
    val isLoading: Boolean = true,
    val useImperialSystem: Boolean = false,
    val totalWorkouts: Int = 0,
    val totalVolume: Double = 0.0,
    val avgWorkoutDuration: Long = 0L,
    val totalCalories: Double = 0.0,
    val avgCalories: Double = 0.0,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val volumeChartData: Map<Muscle, List<Pair<String, Float>>> = emptyMap(),
    val volumeChartProducer: CartesianChartModelProducer = CartesianChartModelProducer(),
    val frequencyChartProducer: CartesianChartModelProducer = CartesianChartModelProducer(),
    val muscleGroupDistribution: List<Pair<Int, Float>> = emptyList(),
    val topExercises: List<ExerciseStats> = emptyList(),
    val recentPRs: List<PersonalRecord> = emptyList(),
    val equipmentUsage: List<Pair<Int, DonutData>> = emptyList(),
    val selectedTimeFrame: TimeFrame = TimeFrame.MONTH,
    val volumeMuscleFilter: Muscle = Muscle.EVERYTHING,
    val progressTextRes: Int = R.string.stats_loading_generic,
    val volumeIndex2Date: Map<Int, String> = emptyMap(),
    val volumeComparison: VolumeComparison? = null,
    val nonEmptyWorkouts: Boolean = false
)

data class ExerciseStats(
    val exerciseId: Long,
    val exerciseName: String,
    val timesPerformed: Int,
    val totalVolume: Float,
    val maxWeight: Float
)

data class PersonalRecord(
    val exerciseId: Long,
    val exerciseName: String,
    val weight: Float,
    val reps: Int,
    val date: ZonedDateTime
)

enum class TimeFrame(val displayResKey: String) {
    WEEK("timeframes_week"),
    MONTH("timeframes_month"),
    YEAR("timeframes_year"),
    ALL_TIME("timeframes_all_time");

    val displayResource: Int
        get() = when (this) {
            WEEK -> R.string.timeframes_week
            MONTH -> R.string.timeframes_month
            YEAR -> R.string.timeframes_year
            ALL_TIME -> R.string.timeframes_all_time
        }
}

sealed class StatisticsEvent {
    data class OnTimeFrameChanged(val timeFrame: TimeFrame) : StatisticsEvent()
    data class OnVolumeMuscleFilterChanged(val muscle: Muscle) : StatisticsEvent()
}

@HiltViewModel
class StatisticsViewModel @Inject constructor(
    private val repository: Repository,
    private val preferences: PreferenceRepository
) : ViewModel() {
    private val _state = MutableStateFlow(StatisticsState())
    val state: StateFlow<StatisticsState> = _state.asStateFlow()

    // everything needed to compute the statistics, kept to skip useless computations
    private data class StatisticsSource(
        val useImperialSystem: Boolean,
        val workouts: List<WorkoutRecord>,
        val exerciseRecords: List<ExerciseRecordAndEquipment>,
        val exercises: List<Exercise>,
        val programToPlan: Map<Long, Long>,
        val planSizes: Map<Long, Int>,
        val currentPlanId: Long?
    )

    private val source = MutableStateFlow<StatisticsSource?>(null)

    var computeStatisticsJob: Job? = null
    var changeVolumeChartJob: Job? = null


    init {
        observeData()
    }

    fun onEvent(event: StatisticsEvent) {
        when (event) {
            is StatisticsEvent.OnTimeFrameChanged -> {
                _state.update {
                    it.copy(
                        selectedTimeFrame = event.timeFrame
                    )
                }
                computeStatistics()
            }
            is StatisticsEvent.OnVolumeMuscleFilterChanged -> {
                _state.update {
                    it.copy(volumeMuscleFilter = event.muscle)
                }
                updateVolumeChart(event.muscle, state.value.volumeChartData)
            }
        }
    }

    private fun observeData() {
        viewModelScope.launch {
            combine(
                preferences.getImperialSystem(),
                repository.getWorkoutHistory(),
                combine(
                    repository.getAllExerciseRecordsAndEquipment(),
                    repository.getExercises(Muscle.EVERYTHING),
                    ::Pair
                ),
                repository.getPlanMapPrograms(),
                preferences.getCurrentPlan()
            ) { useImperial, workouts, (exerciseRecords, exercises), planPrograms, currentPlanId ->
                val newSource = StatisticsSource(
                    useImperialSystem = useImperial,
                    workouts = workouts,
                    exerciseRecords = exerciseRecords,
                    exercises = exercises,
                    programToPlan = planPrograms.flatMap { (plan, programs) ->
                        programs.map { it.programId to plan.planId }
                    }.toMap(),
                    planSizes = planPrograms.entries.associate { it.key.planId to it.value.size },
                    currentPlanId = currentPlanId
                )
                // compared here (and not by the StateFlow) as it is slow with a long history
                newSource.takeIf { it != source.value }
            }
                .flowOn(Dispatchers.Default)
                .filterNotNull()
                .collectWhileObserved(_state) { newSource ->
                    source.value = newSource
                    _state.update { it.copy(useImperialSystem = newSource.useImperialSystem) }
                    computeStatistics()
                }
        }
    }


    private fun computeStatistics() {
        // not loaded yet, will be called again when it is
        val source = source.value ?: return
        computeStatisticsJob?.cancel()
        computeStatisticsJob = viewModelScope.launch(Dispatchers.Default) {
            val exercisesById = source.exercises.associateBy { it.exerciseId }
            _state.update { it.copy(isLoading = true) }
            val timeFrame = _state.value.selectedTimeFrame

            // Calculate date range based on selected time frame
            val endDate = ZonedDateTime.now()
            val startDate = when (timeFrame) {
                TimeFrame.WEEK -> endDate.minusWeeks(1)
                TimeFrame.MONTH -> endDate.minusMonths(1)
                TimeFrame.YEAR -> endDate.minusYears(1)
                TimeFrame.ALL_TIME -> ZonedDateTime.of(
                    2020,
                    1,
                    1,
                    0,
                    0,
                    0,
                    0,
                    ZoneId.systemDefault()
                )
            }
            _state.update { it.copy(progressTextRes = R.string.stats_loading_filtering) }
            val nonEmptyWorkouts = source.workouts.filter { it.startDate != null }
                .filter { it.durationSeconds > 0 }
            val recordList = source.exerciseRecords

            val workoutsDateFiltered = nonEmptyWorkouts.filter {
                it.startDate!!.isAfter(startDate) && it.startDate.isBefore(endDate)
            }
            val recordsDateFiltered = recordList.filter {
                it.date.isAfter(startDate) && it.date.isBefore(endDate)
            }

            // Calculate basic metrics
            _state.update { it.copy(progressTextRes = R.string.stats_loading_computing) }
            val totalWorkouts = workoutsDateFiltered.size
            val rawVolumeKg = recordsDateFiltered.sumOf {
                computeVolume(it.weights, it.reps, it.tare, it.equipment, it.nameResKey).toDouble()
            }
            val totalVolume = maybeKgToLb(rawVolumeKg, source.useImperialSystem)
            val volumeComparison = getVolumeComparison(rawVolumeKg, false)
            val avgDuration = if (workoutsDateFiltered.isNotEmpty()) {
                workoutsDateFiltered.map { it.durationSeconds }.average().toLong()
            } else 0L
            val totalCalories = workoutsDateFiltered.sumOf { it.calories.toDouble() }
            val avgCalories = if (workoutsDateFiltered.isNotEmpty()) {
                workoutsDateFiltered.sumOf { it.calories.toDouble() } / workoutsDateFiltered.size
            } else 0.0

            // Calculate streaks; they span the whole history, a time frame would cut them short
            _state.update { it.copy(progressTextRes = R.string.stats_loading_calculating) }
            val (currentStreak, longestStreak) = calculateWeeklyStreaks(
                workouts = nonEmptyWorkouts.map {
                    StreakWorkout(it.startDate!!.toLocalDate(), source.programToPlan[it.extProgramId])
                },
                planSizes = source.planSizes,
                currentPlanId = source.currentPlanId,
                firstDayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek
            )

            // Generate chart data
            _state.update { it.copy(progressTextRes = R.string.stats_loading_summing) }
            val volumeProgressions = Muscle.entries.associateWith { muscle ->
                val recordsForVolume = if (muscle == Muscle.EVERYTHING) {
                    recordsDateFiltered
                } else {
                    recordsDateFiltered.filter {
                        val ex = exercisesById[it.extExerciseId]
                        ex != null && (ex.primaryMuscle == muscle || ex.secondaryMuscles.contains(muscle))
                    }
                }
                generateVolumeProgressionData(
                    recordsForVolume,
                    timeFrame,
                    source.useImperialSystem
                )
            }
            withContext(Dispatchers.Main.immediate) {
                updateVolumeChart(state.value.volumeMuscleFilter, volumeProgressions)
            }
            _state.update { it.copy(progressTextRes = R.string.stats_loading_counting) }
            val monthlyWorkouts = generateMonthlyWorkoutData(nonEmptyWorkouts)
            viewModelScope.launch {
                if (monthlyWorkouts.isEmpty())
                    return@launch
                state.value.frequencyChartProducer.runTransaction {
                    columnSeries {
                        series(
                            monthlyWorkouts.indices.toList(),
                            monthlyWorkouts.map { it.second }
                        )

                    }
                    extras {
                        it[WorkoutFrequencyLabelsKey] = monthlyWorkouts.map { it.first }
                    }
                }
            }

            _state.update { it.copy(progressTextRes = R.string.stats_loading_computing_muscle) }
            val muscleDistribution = generateMuscleDistribution(recordsDateFiltered, exercisesById)
            _state.update { it.copy(progressTextRes = R.string.stats_loading_deriving) }
            val topExercises = generateTopExercises(recordsDateFiltered, exercisesById, source.useImperialSystem)
            _state.update { it.copy(progressTextRes = R.string.stats_loading_prs) }
            val recentPRs = generateRecentPRs(recordsDateFiltered, exercisesById, source.useImperialSystem)
            _state.update { it.copy(progressTextRes = R.string.stats_loading_equipment) }
            val equipmentUsage = generateEquipmentUsage(recordsDateFiltered, exercisesById)

            // on main, where this job gets cancelled: a stale result must not replace the new one
            withContext(Dispatchers.Main.immediate) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        totalWorkouts = totalWorkouts,
                        totalVolume = totalVolume,
                        avgWorkoutDuration = avgDuration,
                        totalCalories = totalCalories,
                        avgCalories = avgCalories,
                        currentStreak = currentStreak,
                        longestStreak = longestStreak,
                        muscleGroupDistribution = muscleDistribution,
                        topExercises = topExercises,
                        recentPRs = recentPRs,
                        equipmentUsage = equipmentUsage,
                        progressTextRes = R.string.stats_loading_done,
                        volumeChartData = volumeProgressions,
                        volumeComparison = volumeComparison,
                        nonEmptyWorkouts = nonEmptyWorkouts.isNotEmpty()
                    )
                }
            }
            Log.d("StatisticsViewModel", "Statistics computed successfully")
        }
    }

    private fun updateVolumeChart(muscle: Muscle, volumeProgressions: Map<Muscle, List<Pair<String, Float>>>) {
        val volumeProgression = volumeProgressions[muscle]
        if (volumeProgression != null) {
            val volumeIndex2Date =
                volumeProgression.mapIndexed { index, pair -> index to pair.first }.toMap()
            val maxVolume = volumeProgression.maxOfOrNull { it.second }
            val maxIndex = volumeProgression.indexOfLast { it.second == maxVolume }
            changeVolumeChartJob?.cancel()
            changeVolumeChartJob = viewModelScope.launch {
                if (volumeProgression.isEmpty())
                    return@launch
                state.value.volumeChartProducer.runTransaction {
                    columnSeries {
                        series(
                            volumeProgression.indices.toList(),
                            volumeProgression.map { it.second }
                        )
                    }
                    extras {
                        val nonZeroVolumeEntries =
                            volumeProgression.filter { it.second > 0 }.size
                        it[BestColumnKey] = maxIndex
                        if (nonZeroVolumeEntries == 0) return@extras
                        it[MeanLineKey] =
                            volumeProgression.map { it.second / nonZeroVolumeEntries }.sum()
                                .toDouble()
                    }
                }
                _state.update {
                    it.copy(
                        volumeIndex2Date = volumeIndex2Date
                    )
                }
            }
        }
    }

    private fun generateMonthlyWorkoutData(
        workouts: List<WorkoutRecord>
    ): List<Pair<String, Int>> {
        val formatter = DateTimeFormatter.ofPattern("MMM yyyy")

        var monthlyData = workouts.groupBy { it.startDate!!.format(formatter) }.toList()
            .sortedBy {
                it.second.firstOrNull()?.startDate?.toInstant()?.toEpochMilli() ?: 0L
            }
            .map {
                it.first to it.second.size
            }

        return monthlyData
    }

    private fun generateTopExercises(
        records: List<ExerciseRecordAndEquipment>,
        exercisesById: Map<Long, Exercise>,
        useImperialSystem: Boolean
    ): List<ExerciseStats> {
        val exerciseStats = mutableMapOf<Long, Triple<String, Int, Float>>()

        records.forEach { record ->
            exercisesById[record.extExerciseId]?.let {
                val volume = computeVolume(
                    record.weights,
                    record.reps,
                    record.tare,
                    record.equipment,
                    record.nameResKey
                )

                val current = exerciseStats[record.extExerciseId]
                exerciseStats[record.extExerciseId] = Triple(
                    it.name,
                    (current?.second ?: 0) + 1,
                    (current?.third ?: 0f) + volume
                )
            }
        }

        // by name: the same exercise may exist more than once
        val maxWeightByName = records
            .groupingBy { exercisesById[it.extExerciseId]?.name }
            .fold(0f) { max, record -> maxOf(max, record.weights.maxOrNull() ?: 0f) }

        return exerciseStats.entries.map { it ->
            val id = it.key
            val tripleData = it.value
            val name = tripleData.first
            val count = tripleData.second
            val totalVolume = maybeKgToLb(tripleData.third, useImperialSystem)
            val maxWeight = maybeKgToLb(
                maxWeightByName[name] ?: 0f,
                useImperialSystem
            )

            ExerciseStats(id, name, count, totalVolume, maxWeight)
        }.sortedByDescending { it.totalVolume }
        .take(5)
    }

    private fun generateEquipmentUsage(
        records: List<ExerciseRecordAndEquipment>,
        exercisesById: Map<Long, Exercise>
    ): List<Pair<Int, DonutData>> {
        val equipmentCount = mutableMapOf<Equipment, Int>()

        records.forEach { record ->
            exercisesById[record.extExerciseId]?.let {
                equipmentCount[it.equipment] = equipmentCount.getOrDefault(it.equipment, 0) + 1
            }
        }
        return equipmentCount.entries.mapIndexed { index, (equipment, count) ->
            Pair(
                equipment.equipmentNameResource,
                DonutData(
                    value = count.toFloat(),
                    color = chartColors[index % chartColors.size]
                )
            )
        }.sortedByDescending {
            it.second.value
        }
    }

    private fun generateMuscleDistribution(
        records: List<ExerciseRecordAndEquipment>,
        exercisesById: Map<Long, Exercise>
    ): List<Pair<Int, Float>> {
        val muscleCount = mutableMapOf<Exercise.Muscle, Int>()

        records.forEach { record ->
            exercisesById[record.extExerciseId]?.let {
                muscleCount[it.primaryMuscle] = muscleCount.getOrDefault(it.primaryMuscle, 0) + 1
            }
        }

        val totalCount = muscleCount.values.sum().toFloat()
        return muscleCount.entries.mapIndexed { index, (muscle, count) ->
            Pair(
                muscle.muscleNameResource,
                count.toFloat() / totalCount * 100f,
            )
        }.sortedByDescending {
            it.second
        }
    }

    private fun generateRecentPRs(
        records: List<ExerciseRecordAndEquipment>,
        exercisesById: Map<Long, Exercise>,
        useImperialSystem: Boolean
    ): List<PersonalRecord> {
        // filter records with no weights
        val filteredRecords = records.filter { it.weights.isNotEmpty() }

        return filteredRecords
            .filter { it.date.isAfter(ZonedDateTime.now().minusDays(30)) }
            .mapNotNull { record ->
                exercisesById[record.extExerciseId]?.let {
                    val maxWeight = record.weights.maxOrNull() ?: 0f
                    val repsAtMax = record.reps[record.weights.indexOf(maxWeight)]
                    val weight = maybeKgToLb(maxWeight + record.tare, useImperialSystem)
                    PersonalRecord(
                        exerciseId = record.extExerciseId,
                        exerciseName = it.name,
                        weight = weight,
                        reps = repsAtMax,
                        date = record.date
                    )
                }
            }
            .sortedByDescending { it.date }
            .take(5)
    }

    private fun getFakeExerciseRecords(): List<ExerciseRecordAndEquipment> {
        val now = ZonedDateTime.now()
        return listOf(
            // Recent - for PRs, streaks, weekly volume
            ExerciseRecordAndEquipment(
                recordId = 1L,
                extExerciseId = 1L,
                extWorkoutId = 1L,
                extWorkoutExerciseId = 0L,
                exerciseInWorkout = 0,
                date = now.minusDays(1),
                reps = listOf(10, 8),
                weights = listOf(60f, 65f),
                tare = 0f,
                variation = "Standard",
                variationResKey = "",
                rest = listOf(60, 90),
                equipment = Equipment.BARBELL,
                overriddenDurationBased = false,
                setTypes = listOf(SetType.WARMUP, SetType.NORMAL),
                trackingResults = List(2) { null }
            ),
            ExerciseRecordAndEquipment(
                recordId = 2L,
                extExerciseId = 2L,
                extWorkoutId = 2L,
                extWorkoutExerciseId = 0L,
                exerciseInWorkout = 0,
                date = now.minusDays(2),
                reps = listOf(12),
                weights = listOf(50f),
                tare = 2f,
                variation = "Incline",
                variationResKey = "",
                rest = listOf(90),
                equipment = Equipment.DUMBBELL,
                overriddenDurationBased = false,
                setTypes = listOf(SetType.NORMAL),
                trackingResults = List(1) { null }
            ),
            ExerciseRecordAndEquipment(
                recordId = 3L,
                extExerciseId = 3L,
                extWorkoutId = 3L,
                extWorkoutExerciseId = 0L,
                exerciseInWorkout = 0,
                date = now.minusDays(5),
                reps = listOf(4),
                weights = listOf(100f),
                tare = 5f,
                variation = "Wide grip",
                variationResKey = "",
                rest = listOf(120),
                equipment = Equipment.BARBELL,
                overriddenDurationBased = false,
                setTypes = listOf(SetType.NORMAL),
                trackingResults = List(1) { null }
            ),

            // This month
            ExerciseRecordAndEquipment(
                recordId = 4L,
                extExerciseId = 4L,
                extWorkoutId = 4L,
                extWorkoutExerciseId = 0L,
                exerciseInWorkout = 0,
                date = now.minusDays(10),
                reps = listOf(6),
                weights = listOf(70f),
                tare = 2.5f,
                variation = "Standard",
                variationResKey = "",
                rest = listOf(90),
                equipment = Equipment.DUMBBELL,
                overriddenDurationBased = false,
                setTypes = listOf(SetType.NORMAL),
                trackingResults = List(1) { null }
            ),
            ExerciseRecordAndEquipment(
                recordId = 5L,
                extExerciseId = 5L,
                extWorkoutId = 5L,
                extWorkoutExerciseId = 0L,
                exerciseInWorkout = 0,
                date = now.minusDays(15),
                reps = listOf(5, 5),
                weights = listOf(80f, 85f),
                tare = 0f,
                variation = "Paused",
                variationResKey = "",
                rest = listOf(90, 120),
                equipment = Equipment.BARBELL,
                overriddenDurationBased = false,
                setTypes = listOf(SetType.WARMUP, SetType.NORMAL),
                trackingResults = List(2) { null }
            ),
            ExerciseRecordAndEquipment(
                recordId = 6L,
                extExerciseId = 6L,
                extWorkoutId = 5L,
                extWorkoutExerciseId = 0L,
                exerciseInWorkout = 0,
                date = now.minusDays(20),
                reps = listOf(15),
                weights = listOf(40f),
                tare = 0f,
                variation = "Tempo",
                variationResKey = "",
                rest = listOf(60),
                equipment = Equipment.MACHINE,
                overriddenDurationBased = false,
                setTypes = listOf(SetType.WARMUP),
                trackingResults = List(1) { null }
            ),

            // Older but still relevant
            ExerciseRecordAndEquipment(
                recordId = 7L,
                extExerciseId = 7L,
                extWorkoutId = 6L,
                extWorkoutExerciseId = 0L,
                exerciseInWorkout = 0,
                date = now.minusMonths(1).plusDays(3),
                reps = listOf(6),
                weights = listOf(90f),
                tare = 0f,
                variation = "Standard",
                variationResKey = "",
                rest = listOf(90),
                equipment = Equipment.BARBELL,
                overriddenDurationBased = false,
                setTypes = listOf(SetType.NORMAL),
                trackingResults = List(1) { null }
            ),
            ExerciseRecordAndEquipment(
                recordId = 8L,
                extExerciseId = 8L,
                extWorkoutId = 7L,
                extWorkoutExerciseId = 0L,
                exerciseInWorkout = 0,
                date = now.minusMonths(2).plusDays(6),
                reps = listOf(8),
                weights = listOf(55f),
                tare = 0f,
                variation = "Close grip",
                variationResKey = "",
                rest = listOf(75),
                equipment = Equipment.DUMBBELL,
                overriddenDurationBased = false,
                setTypes = listOf(SetType.NORMAL),
                trackingResults = List(1) { null }
            ),
            ExerciseRecordAndEquipment(
                recordId = 9L,
                extExerciseId = 9L,
                extWorkoutId = 8L,
                extWorkoutExerciseId = 0L,
                exerciseInWorkout = 0,
                date = now.minusMonths(3).plusDays(1),
                reps = listOf(6, 6),
                weights = listOf(60f, 65f),
                tare = 2f,
                variation = "Standard",
                variationResKey = "",
                rest = listOf(90, 90),
                equipment = Equipment.CABLES,
                overriddenDurationBased = false,
                setTypes = listOf(SetType.NORMAL, SetType.NORMAL),
                trackingResults = List(2) { null }
            ),

            // Variety / Distribution
            ExerciseRecordAndEquipment(
                recordId = 10L,
                extExerciseId = 10L,
                extWorkoutId = 4L,
                extWorkoutExerciseId = 0L,
                exerciseInWorkout = 0,
                date = now.minusDays(3),
                reps = listOf(3),
                weights = listOf(100f),
                tare = 0f,
                variation = "PR attempt",
                variationResKey = "",
                rest = listOf(150),
                equipment = Equipment.BARBELL,
                overriddenDurationBased = false,
                setTypes = listOf(SetType.NORMAL),
                trackingResults = List(1) { null }
            ),
            ExerciseRecordAndEquipment(
                recordId = 11L,
                extExerciseId = 11L,
                extWorkoutId = 4L,
                extWorkoutExerciseId = 0L,
                exerciseInWorkout = 0,
                date = now.minusDays(7),
                reps = listOf(3, 3, 2),
                weights = listOf(120f, 130f, 140f),
                tare = 0f,
                variation = "Max volume",
                variationResKey = "",
                rest = listOf(120, 150, 180),
                equipment = Equipment.BARBELL,
                overriddenDurationBased = false,
                setTypes = listOf(SetType.NORMAL, SetType.NORMAL, SetType.NORMAL),
                trackingResults = List(3) { null }
            ),

            // Edge case: old record
            ExerciseRecordAndEquipment(
                recordId = 12L,
                extExerciseId = 12L,
                extWorkoutId = 10L,
                extWorkoutExerciseId = 0L,
                exerciseInWorkout = 0,
                date = now.minusYears(1).minusDays(5),
                reps = listOf(10),
                weights = listOf(45f),
                tare = 1f,
                variation = "Standard",
                variationResKey = "",
                rest = listOf(90),
                equipment = Equipment.MACHINE,
                overriddenDurationBased = false,
                setTypes = listOf(SetType.NORMAL),
                trackingResults = List(1) { null }
            ),

            // Invalid edge cases (included for filtering tests)
            ExerciseRecordAndEquipment(
                recordId = 13L,
                extExerciseId = 13L,
                extWorkoutId = 9L,
                extWorkoutExerciseId = 0L,
                exerciseInWorkout = 0,
                date = now.minusDays(4),
                reps = listOf(0),
                weights = listOf(75f),
                tare = 0f,
                variation = "Empty set",
                variationResKey = "",
                rest = listOf(90),
                equipment = Equipment.BARBELL,
                overriddenDurationBased = false,
                setTypes = listOf(SetType.DROP_SET),
                trackingResults = List(1) { null }
            ),
            ExerciseRecordAndEquipment(
                recordId = 14L,
                extExerciseId = 14L,
                extWorkoutId = 9L,
                extWorkoutExerciseId = 0L,
                exerciseInWorkout = 0,
                date = now.minusDays(4),
                reps = listOf(),
                weights = listOf(),
                tare = 0f,
                variation = "Missing data",
                variationResKey = "",
                rest = listOf(),
                equipment = Equipment.BARBELL,
                overriddenDurationBased = false,
                setTypes = listOf(),
                trackingResults = listOf()
            )
        )
    }

    private fun getFakeWorkoutRecords(): List<WorkoutRecord> {
        val now = ZonedDateTime.now()
        return listOf(
            // Current week
            WorkoutRecord(1, 101, now.minusDays(1), WorkoutIntensity.NORMAL_INTENSITY, 50f, 3600, 1000.0, 3200, 350f),
            WorkoutRecord(2, 101, now.minusDays(2), WorkoutIntensity.HIGH_INTENSITY, 100f, 4500, 1500.0, 4000, 450f),
            WorkoutRecord(3, 101, now.minusDays(5), WorkoutIntensity.LOW_INTENSITY, 0f, 3000, 700.0, 2500, 290f),

            // This month
            WorkoutRecord(4, 102, now.minusDays(10), WorkoutIntensity.NORMAL_INTENSITY, 50f, 3900, 1200.0, 3300, 400f),
            WorkoutRecord(5, 102, now.minusDays(18), WorkoutIntensity.HIGH_INTENSITY, 100f, 3600, 1300.0, 3000, 420f),

            // Last 3 months
            WorkoutRecord(6, 103, now.minusMonths(1).plusDays(2), WorkoutIntensity.LOW_INTENSITY, 0f, 2800, 800.0, 2300, 310f),
            WorkoutRecord(7, 103, now.minusMonths(1).plusDays(5), WorkoutIntensity.NORMAL_INTENSITY, 50f, 3500, 1000.0, 2900, 370f),
            WorkoutRecord(8, 104, now.minusMonths(2).plusDays(4), WorkoutIntensity.HIGH_INTENSITY, 100f, 4000, 1400.0, 3600, 460f),
            WorkoutRecord(9, 104, now.minusMonths(3).plusDays(3), WorkoutIntensity.NORMAL_INTENSITY, 50f, 3000, 700.0, 2600, 300f),

            // Edge of year cutoff
            WorkoutRecord(10, 105, now.minusYears(1).plusDays(1), WorkoutIntensity.HIGH_INTENSITY, 100f, 4200, 1350.0, 3700, 440f),

            // Ancient workouts
            WorkoutRecord(11, 105, now.minusYears(2), WorkoutIntensity.NORMAL_INTENSITY, 50f, 3600, 1000.0, 3100, 340f),

            // Invalid
            WorkoutRecord(12, 106, null, WorkoutIntensity.LOW_INTENSITY, 0f, 3600, 800.0, 3000, 300f), // null date
            WorkoutRecord(13, 106, now.minusDays(4), WorkoutIntensity.LOW_INTENSITY, 0f, 0, 800.0, 3000, 300f) // zero duration
        )
    }
}