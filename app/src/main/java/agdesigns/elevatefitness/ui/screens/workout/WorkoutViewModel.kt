package agdesigns.elevatefitness.ui.screens.workout

import agdesigns.elevatefitness.utils.formatDuration
import agdesigns.elevatefitness.utils.imageResource
import agdesigns.elevatefitness.shared.grpc.Workout
import agdesigns.elevatefitness.data.PhoneWorkoutRepository
import agdesigns.elevatefitness.data.OnDeviceAiRepository
import agdesigns.elevatefitness.data.HealthConnectRepository
import agdesigns.elevatefitness.data.PreferenceRepository
import agdesigns.elevatefitness.data.GymLocator
import agdesigns.elevatefitness.data.db.entity.Gym
import agdesigns.elevatefitness.ui.common.GymSelectionReason
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.data.db.entity.ExerciseRecord
import agdesigns.elevatefitness.data.db.entity.ExerciseRecordAndEquipment
import agdesigns.elevatefitness.shared.SetType
import agdesigns.elevatefitness.shared.SmartRestParams
import agdesigns.elevatefitness.data.db.entity.Theme
import agdesigns.elevatefitness.data.db.entity.WorkoutExercise
import agdesigns.elevatefitness.data.db.entity.WorkoutExerciseReorder
import agdesigns.elevatefitness.data.db.entity.WorkoutExerciseUpdateSets
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanUpdateProgram
import agdesigns.elevatefitness.data.db.entity.WorkoutProgram
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import agdesigns.elevatefitness.data.db.entity.WorkoutRecordFinish
import agdesigns.elevatefitness.data.db.entity.WorkoutRecordStart
import agdesigns.elevatefitness.data.db.entity.toTrackingResult
import agdesigns.elevatefitness.service.NotificationService
import agdesigns.elevatefitness.service.WorkoutNotificationState
import agdesigns.elevatefitness.utils.computeVolume
import agdesigns.elevatefitness.utils.estimate1RM
import agdesigns.elevatefitness.utils.getMetFromIntensity
import agdesigns.elevatefitness.utils.loadsPerSet
import android.os.Build
import agdesigns.elevatefitness.utils.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import agdesigns.elevatefitness.shared.Equipment
import agdesigns.elevatefitness.shared.grpc.WorkoutWearServiceGrpcKt
import agdesigns.elevatefitness.shared.BarbellType
import agdesigns.elevatefitness.shared.barbellTypeFromWeight
import agdesigns.elevatefitness.shared.maybeKgToLb
import agdesigns.elevatefitness.shared.maybeLbToKg
import agdesigns.elevatefitness.shared.toProtoTimestamp
import agdesigns.elevatefitness.shared.toInstantOrNull
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.protobuf.Empty
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.*
import java.util.concurrent.CancellationException
import kotlin.collections.toList
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.Duration.Companion.seconds

// duration of the "get ready" countdown shown before a duration-based exercise's hold timer starts
private const val EXERCISE_TIMER_PREP_SECS = 3L
// same defaults as when adding an exercise
private const val DEFAULT_NEW_SET_REPS = 8
private const val DEFAULT_NEW_SET_REST = 90
private const val WATCH_HEALTH_DATA_TIMEOUT_MILLIS = 5_000L
private const val IMAGES_SYNC_DEBOUNCE_MS = 500L
// past executions of each exercise shown on the watch
private const val WATCH_HISTORY_SIZE = 2

// elements that change frequently e.g., current exercise, reps, timer, etc.
data class CurrentExerciseState(
    val isLoading: Boolean = true,
    val exerciseTitle: String? = null,  // if null, means we are on last recap page
    val repsBottomBar: String = "0", // reps to be displayed in bottom bar
    val repsIsValid: Boolean = true,
    val weightBottomBar: String = "0.0", // weight to be displayed in bottom bar
    val weightIsValid: Boolean = true,
    val workoutTimeFormatted: String = "",
    val restTimeSecs: Long? = null,
    val restProgress: Float = 0f,
    val restTimestamp: Instant? = null, // workout time of end of rest // FIXME: sometimes timer shows negative e.g., resume workout
    val currentExerciseRest: Long? = null, // useful to compute progress of rest
    val exercisePrepTimestamp: Instant? = null, // end of the "get ready" countdown before the hold timer starts
    val exercisePrepSecs: Long? = null,
    val exerciseTimerTimestamp: Instant? = null, // end of the duration-based exercise hold timer
    val exerciseTimerTotalSecs: Long? = null,
    val exerciseTimerSecs: Long? = null,
    val exerciseTimerProgress: Float = 0f,
    val exerciseStopwatchSecs: Long? = null, // seconds counted up once the hold timer reaches 0, in case user wants to hold longer
    val currentExerciseOngoingRecord: ExerciseRecordAndEquipment? = null,
    val currentExercise: WorkoutExercise? = null,
    val setsDone: Int = 0 // sets done in current exercise
)

@Target(
    AnnotationTarget.PROPERTY
)
@Retention(AnnotationRetention.BINARY)
@RequiresOptIn("This property is not necessarily updated, use WorkoutState instead.")
annotation class OutOfSyncProperty

@Target(
    AnnotationTarget.PROPERTY
)
@Retention(AnnotationRetention.BINARY)
@RequiresOptIn("This property is internal and should not be used.")
annotation class InternalProperty

data class SetDisplayRow(
    val reps: String,
    val weight: String,
    val toBeDone: Boolean,
    val setType: SetType = SetType.NORMAL,
    // expectations based on current session
    val projectedReps: String? = null,
    val projectedWeight: String? = null
)

data class ModificationSuggestion(
    val type: WorkoutRecord.ModificationType,
    // keep this reference so that we can remove it from the possible suggestions on acceptance
    val originalModification: WorkoutRecord.WorkoutModification,
    val newWorkoutExercise: WorkoutExercise? = null,
) {
    fun toProto(): Workout.ProtoSuggestedModification = Workout.ProtoSuggestedModification.newBuilder()
        .setType(type.toProto())
        .setHasSuggestion(true)
        .setTargetExerciseName(newWorkoutExercise?.name ?: "")
        .setSourceId(originalModification.sourceWorkoutExerciseId
            ?: originalModification.sourceProgramExerciseId
            ?: originalModification.sourceExerciseId
            ?: 0L
        )
        .setTargetId(
            originalModification.targetWorkoutExerciseId ?:
            originalModification.targetExerciseId ?: 0L
        )
        .build()
}

data class WorkoutPagesContent(
    val exercises: List<WorkoutExercise> = emptyList(),
    val exerciseRecords: List<List<ExerciseRecordAndEquipment>> = emptyList(),
    val ongoingRecords: List<ExerciseRecordAndEquipment?> = emptyList(),
    val modificationsSuggestions: List<ModificationSuggestion?> = emptyList(),
    // values to display in each exercise set card e.g., completed sets will show input from user,
    // incomplete sets will show **historic data** and have projected reps/weight
    val exerciseRepsWeightRows: List<List<SetDisplayRow>> = emptyList(),
    val exerciseSetsDone: List<Int> = emptyList(),
    @OutOfSyncProperty
    @InternalProperty
    val suggestedTares: List<Float> = emptyList(),
    @OutOfSyncProperty
    @InternalProperty
    val suggestedBarbellTypes: List<BarbellType?> = emptyList(),
    @InternalProperty
    val workoutId: Long = 0L,
    @InternalProperty
    val imperialSystem: Boolean = false,
)

/** Default increment of each equipment, in the user's unit. */
data class EquipmentIncrements(
    val bodyweight: Float = 0f,
    val barbell: Float = 0f,
    val dumbbell: Float = 0f,
    val machine: Float = 0f,
    val cable: Float = 0f,
) {
    companion object {
        fun of(gym: Gym) = EquipmentIncrements(
            bodyweight = gym.incrementBodyweight,
            barbell = gym.incrementBarbell,
            dumbbell = gym.incrementDumbbell,
            machine = gym.incrementMachine,
            cable = gym.incrementCable,
        )
    }
}

/**
 * Records to base suggestions on: the ones from [gymId] (equipment differs between gyms), or all of
 * them if no gym is selected or nothing was done there yet.
 */
fun List<ExerciseRecordAndEquipment>.forGym(gymId: Long?): List<ExerciseRecordAndEquipment> {
    if (gymId == null) return this
    val sameGym = filter { it.gymId == gymId }
    return if (sameGym.any { it.reps.isNotEmpty() }) sameGym else this
}

data class WorkoutState(
    val workoutStarted: Boolean = false,
    val otherEquipmentDialogOpen: Boolean = false,
    val enterIntensityDialogOpen: Boolean = false,
    val cantRequestOngoingWorkoutNotification: Boolean = true,
    val requestNotificationAccessDialogOpen: Boolean = false,
    val cantRequestNotificationAccess: Boolean = true,
    val programId: Long = 0L,
    val startDate: Instant? = null,
    val userTheme: Theme = Theme.SYSTEM,
    // increments from the preferences, used when the workout has no gym
    val defaultIncrements: EquipmentIncrements = EquipmentIncrements(),
    // gym of the workout, its increments override the default ones
    val gymId: Long? = null,
    val gyms: List<Gym> = emptyList(),
    val gymDialogOpen: Boolean = false,
    // why the gym of a new workout was picked, and whether the card telling it was dismissed
    val gymSelectionReason: GymSelectionReason = GymSelectionReason.NONE,
    val gymCardDismissed: Boolean = false,
    // effective increments, i.e., of the gym if any, otherwise the default ones
    val incrementBodyweight: Float = 0f,
    val incrementBarbell: Float = 0f,
    val incrementDumbbell: Float = 0f,
    val incrementMachine: Float = 0f,
    val incrementCable: Float = 0f,
    val hasRecordedExercise: Boolean = false, // used to add a flag in cancel workout
    val lastWorkoutIntensity: Float? = null,
    val workoutId: Long = 0L,
    val imperialSystem: Boolean = false,
    val lockHorizontalScroll: Boolean = false,
    val autoOpenWear: Boolean? = null, // set as null as we want to wait for the actual first value
    // TODO: really not happy about this. Belongs to WorkoutPagesContent but content there
    //  should not be updated directly by the user (while the tares are)
    val tares: List<Float> = emptyList(),
    val selectedBarbells: List<BarbellType?> = emptyList(),
    val canPostPromotedNotifications: Boolean = false,
    val lastWorkoutModifications: List<WorkoutRecord.WorkoutModification> = emptyList(),
    val suggestRepsWeight: Boolean = true,
    val suggestWorkoutModifications: Boolean = true,
    val lastBodyweightUpdate: Instant = Clock.System.now()
)

enum class WorkoutMessage {
    NO_PROGRAM_TO_START,
    NO_WORKOUT_TO_RESUME,
    INVALID_SET,
    COMPLETE_SET_ERROR,
    COMPLETE_SET_UNKNOWN_EXERCISE,
    ADD_SET_UNKNOWN_EXERCISE,
}

sealed class WorkoutEffect {
    data object NavigateBack: WorkoutEffect()
    data class ShowMessage(val message: WorkoutMessage): WorkoutEffect()
    data class ShowErrorAndBack(val message: WorkoutMessage): WorkoutEffect()
    data class AdvancePage(val page: Int): WorkoutEffect()
    data object ShutDown: WorkoutEffect()
}

sealed class WorkoutEvent{
    data class InitWorkout(
        val programId: Long?,
        val resumeWorkout: Boolean,
        val quickStart: Boolean
    ): WorkoutEvent()

    data object StartWorkout: WorkoutEvent()

    data class FinishWorkout(val workoutIntensity: Float): WorkoutEvent()

    data object CancelWorkout: WorkoutEvent()

    data object DeleteCurrentRecords: WorkoutEvent()

    data object ToggleOtherEquipmentDialog: WorkoutEvent()

    data object CompleteSet: WorkoutEvent()

    data object StartExerciseTimer: WorkoutEvent()

    data object StopExerciseTimer: WorkoutEvent()

    data object ResetExerciseTimer: WorkoutEvent()

    data object ToggleRequestNotificationAccessDialog : WorkoutEvent()

    data object ToggleEnterIntensityDialog : WorkoutEvent()

    data object DontRequestNotificationAgain : WorkoutEvent()

    data object DontRequestOngoingWorkoutNotification: WorkoutEvent()

    data class AcceptSuggestedModification(val exerciseInWorkout: Int): WorkoutEvent()
    data object ResetWaitingForExerciseAdd: WorkoutEvent()
    data class AddExercise(val exerciseInWorkout: Int, val originalSize: Int): WorkoutEvent()

    data class ReplaceExercise(val exerciseInWorkout: Int, val originalSize: Int): WorkoutEvent()

    data class RemoveExercise(val exerciseInWorkout: Int): WorkoutEvent()

    data object AddSetToCurrentExercise: WorkoutEvent()

    data object GoToNextExercise: WorkoutEvent()

    data class UpdateReps(val newValue: String): WorkoutEvent()

    data class UpdateWeight(val newValue: String): WorkoutEvent()

    data class UpdateSetType(val page: Int, val set: Int, val type: SetType): WorkoutEvent()

    // same as above but updates the weight based on the equipment's default de/increment value
    data class AutoStepWeight(
        val newValue: String,
        val equipment: Equipment,
        val subtract: Boolean
    ): WorkoutEvent()

    data class UpdateTare(val newValue: Float, val barbellType: BarbellType): WorkoutEvent()

    data class EditSetRecord(
        val reps: Int,
        val weight: Float,
        val exerciseInWorkout: Int,
        val set: Int
    ): WorkoutEvent()

    data class DeleteSetRecord(
        val exerciseInWorkout: Int,
        val set: Int
    ): WorkoutEvent()

    data class UpdateCurrentPage(val currentPage: Int) : WorkoutEvent()

    data object RefreshHasPromptedNotificationsAccess: WorkoutEvent()

    data class UpdateUserWeight(val weight: Float): WorkoutEvent()

    data object ToggleGymDialog: WorkoutEvent()

    data class SelectGym(val gymId: Long?): WorkoutEvent()

    data object DismissGymCard: WorkoutEvent()
}

@OptIn(InternalProperty::class, OutOfSyncProperty::class, ExperimentalHorologistApi::class, FlowPreview::class)
@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class WorkoutViewModel(
    private val repository: Repository,
    private val preferences: PreferenceRepository,
    private val notificationService: NotificationService,
    private val phoneWorkoutRepository: PhoneWorkoutRepository,
    private val phoneToWatchService: WorkoutWearServiceGrpcKt.WorkoutWearServiceCoroutineStub,
    private val onDeviceAi: OnDeviceAiRepository,
    private val gymLocator: GymLocator,
    private val healthConnectRepository: HealthConnectRepository,
): ViewModel() {
    // set once the user picks a gym, so that the location lookup does not override their choice
    private var gymPickedByUser = false
    // when resuming workout, we want to scroll to latest exercise completed.
    // set this flag to do it
    private var resumeAndScrollToLatest = false
    private val workoutModifications: MutableList<WorkoutRecord.WorkoutModification> = mutableListOf()
    private var observeAddingExerciseJob: Job? = null

    // effects to happen in the UI
    private val _effects = Channel<WorkoutEffect>(capacity = Channel.BUFFERED)

    val effects: Flow<WorkoutEffect> = _effects.receiveAsFlow()

    private val _workoutState = MutableStateFlow(WorkoutState())
    val workoutState: StateFlow<WorkoutState> = _workoutState.asStateFlow()

    private val _currentExerciseState = MutableStateFlow(CurrentExerciseState())
    val currentExerciseState: StateFlow<CurrentExerciseState> = _currentExerciseState.asStateFlow()

    // Core state flows
    private val _currentPage = MutableStateFlow(0)
    private val _workoutExercises = MutableStateFlow<List<WorkoutExercise>>(emptyList())
    private val _allRecords =
        MutableStateFlow<Map<Long, List<ExerciseRecordAndEquipment>>>(emptyMap())
    // workout exercises (i.e., what was planned) of the latest records, by workoutExerciseId
    private val _recordsWorkoutExercises = MutableStateFlow<Map<Long, WorkoutExercise>>(emptyMap())

    // Static content to be in the horizontalPager
    val pagesContent: StateFlow<WorkoutPagesContent> = combine(
        _workoutExercises,
        _allRecords,
        workoutState.map{ it.imperialSystem }.distinctUntilChanged(),
        workoutState.map { it.workoutId }.distinctUntilChanged(),
        workoutState.map { it.tares }.distinctUntilChanged(),
        workoutState.map { it.lastWorkoutModifications }.distinctUntilChanged(),
        workoutState.map { it.suggestRepsWeight }.distinctUntilChanged(),
        workoutState.map { it.suggestWorkoutModifications }.distinctUntilChanged(),
        _recordsWorkoutExercises,
        workoutState.map { it.gymId }.distinctUntilChanged(),
        // increments are read from the state below, recompute when they change (e.g., new gym)
        workoutState.map {
            listOf(it.incrementBodyweight, it.incrementBarbell, it.incrementDumbbell, it.incrementMachine, it.incrementCable)
        }.distinctUntilChanged(),
    ) { values ->
        /**
         * Glocal stuff for pages, precompute all so that pager can cache stuff
         * Should be recomputed if exercises, records, imperialSystem, or workoutId changes
         * Should NOT be recomputed if the only change is current page
         */
        var exercises = values[0] as List<WorkoutExercise>
        val records = values[1] as Map<Long, List<ExerciseRecordAndEquipment>>
        val imperialSystem = values[2] as Boolean
        val workoutId = values[3] as Long
        val tares = values[4] as List<Float>
        val modifications = values[5] as List<WorkoutRecord.WorkoutModification>
        val suggestRepsWeight = values[6] as Boolean
        val suggestWorkoutModifications = values[7] as Boolean
        val recordsWorkoutExercises = values[8] as Map<Long, WorkoutExercise>
        val gymId = values[9] as Long?
        val recordsAndOngoingForAllExercises = exercises.mapIndexed { index, exercise ->
            getUpdatedRecords(exercise, records, index, workoutId)
        }
        // displayed regardless of the gym
        val recordsForAllExercises = recordsAndOngoingForAllExercises.map { it.first }
            // filter out empty records
            .map {
                it.filter { it.reps.isNotEmpty() }
            }
        // suggestions instead are based on the latest records of the same gym
        val suggestionRecordsAndOngoing = recordsAndOngoingForAllExercises.map { (records, ongoing) ->
            records.forGym(gymId) to ongoing
        }
        val suggestionRecordsForAllExercises = recordsForAllExercises.map { it.forGym(gymId) }
        if (resumeAndScrollToLatest) {
            val index = recordsAndOngoingForAllExercises.map { it.second }.indexOfLast {
                it != null && it.reps.isNotEmpty()
            }

            if (index != -1) {
                _effects.trySend(
                    WorkoutEffect.AdvancePage(index)
                )
                resumeAndScrollToLatest = false
            }
        }
        val exerciseSetsDone = recordsAndOngoingForAllExercises.map {
            it.second?.reps?.size ?: 0
        }
        // whether program (exercise) changed since last record, if so history should not be copied
        val programChangedForAllExercises = exercises.zip(suggestionRecordsForAllExercises).map { (ex, records) ->
            val lastRecord = records.firstOrNull()
            hasProgramChanged(ex, lastRecord?.let { recordsWorkoutExercises[it.extWorkoutExerciseId] })
        }
        // check if we can "auto-add" sets to exercises (when user added one last time, re-propose)
        exercises = exercises.zip(suggestionRecordsForAllExercises).mapIndexed { index, (ex, records) ->
            val lastRecord = records.firstOrNull()
            if (
                !programChangedForAllExercises[index] &&
                lastRecord?.reps?.size?.let { it > ex.reps.size } == true
            ) {
                val additionalReps = lastRecord.reps.slice(ex.reps.size until lastRecord.reps.size)
                val additionalRest = lastRecord.rest.slice(ex.rest.size until lastRecord.rest.size)
                val additionalSetTypes = List(additionalReps.size) { SetType.AWESOME }
                ex.copy(
                    reps = ex.reps.plus(additionalReps),
                    rest = ex.rest.plus(additionalRest),
                    setTypes = (ex.setTypes ?: List(ex.reps.size) { SetType.NORMAL })
                        .plus(additionalSetTypes)
                )

            } else {
                ex
            }
        }
        val exerciseRepsWeights =
            exercises.zip(suggestionRecordsAndOngoing).mapIndexed { index, (exercise, records) ->
                val ongoingRecord = records.second
                val allRecords = records.first
                var lastOne: SetDisplayRow? = null
                val tare = tares.getOrNull(index) ?: 0f
                val programChanged = programChangedForAllExercises[index]
                val isPyramid = exercise.reps
                    .zip(exercise.setTypes ?: List(exercise.reps.size) { SetType.NORMAL})
                    .filter {
                        it.second == SetType.NORMAL
                    }.distinctBy { it.first }.size != 1
                val exerciseIncrement = when (exercise.equipment) {
                    Equipment.BARBELL -> _workoutState.value.incrementBarbell
                    Equipment.DUMBBELL -> _workoutState.value.incrementDumbbell
                    Equipment.MACHINE -> _workoutState.value.incrementMachine
                    Equipment.CABLES -> _workoutState.value.incrementCable
                    else -> _workoutState.value.incrementBodyweight
                }
                exercise.reps.mapIndexed { setCount, reps ->
                    val toBeDone =
                        (ongoingRecord?.reps?.size ?: 0) <= setCount  // setsDone <= setCount
                    val isUpcomingSet = ongoingRecord?.reps?.size == setCount
                    var projectedWeight: String? = null
                    var projectedReps: String? = null
                    val repsInRow: String
                    val weightInRow: String
                    var barbellDiff = 0f
                    if (toBeDone) {
                        // user has not done this set
                        repsInRow = reps.toString()
                        val historicRecord = allRecords.firstOrNull()
                        barbellDiff = if (historicRecord != null && exercise.equipment == Equipment.BARBELL) {
                            // tares are stored in kg, weights are displayed in the user's unit
                            val halfDiff = maybeKgToLb(tare - historicRecord.tare, imperialSystem) / 2
                            // the compensation is per side: round it to the nearest increment
                            // (and to 2 decimals to avoid float artifacts)
                            val roundedHalfDiff = if (exerciseIncrement > 0f)
                                ((halfDiff / exerciseIncrement).roundToInt() * exerciseIncrement * 100).roundToInt() / 100f
                            else
                                halfDiff
                            roundedHalfDiff * 2
                        } else
                            0f
                        weightInRow =
                            if (historicRecord != null && historicRecord.weights.isNotEmpty()) {
                                // user has done this exercise in the past, place historic values
                                maybeKgToLb(
                                    historicRecord.weights.getOrNull(setCount) ?: historicRecord.weights.last(),
                                    imperialSystem
                                ).toString()
                            } else {
                                "..."
                            }
                        if (suggestRepsWeight) {
                            projectedReps = computeNextRep(
                                exercise,
                                allRecords,
                                (lastOne?.projectedReps ?: lastOne?.reps)?.toIntOrNull(),
                                setCount,
                                programChanged
                            )?.toString()
                            projectedWeight = computeNextWeight(
                                recordsToDisplay = allRecords,
                                plannedReps = exercise.reps,
                                // reps are seconds for duration based exercises, cannot estimate from them
                                estimateFromHistory = programChanged && !exercise.overriddenDurationBased,
                                ongoingRecordWeightPreviousSet = (lastOne?.projectedWeight ?: lastOne?.weight)?.toFloatOrNull(),
                                setsDone = setCount,
                                barbellDiff = barbellDiff,
                                imperialSystem = imperialSystem,
                                setTypes = exercise.setTypes,
                                isUpcomingSet = isUpcomingSet,
                                isPyramid = isPyramid,
                                increment = exerciseIncrement
                            )?.toString()
                        }
                    } else {
                        // if ongoingRecord is null, it should go in the other branch anyway
                        repsInRow =
                            ongoingRecord?.reps?.getOrNull(setCount)
                                ?.toString() ?: "0"
                        weightInRow = maybeKgToLb(
                            ongoingRecord?.weights?.getOrNull(setCount)
                                ?: 0f, imperialSystem
                        ).toString()
                    }
                    if (projectedWeight == weightInRow)
                        projectedWeight = null
                    if (projectedReps == repsInRow)
                        projectedReps = null
                    lastOne = SetDisplayRow(
                        reps = repsInRow,
                        weight = weightInRow,
                        toBeDone = toBeDone,
                        projectedReps = projectedReps,
                        projectedWeight = projectedWeight,
                        setType = exercise.setTypes?.getOrNull(setCount) ?: SetType.NORMAL
                    )
                    // result of mapping
                    if (barbellDiff == 0f) {
                        lastOne // no changes needed
                    } else {
                        lastOne.copy(
                            projectedWeight = (lastOne
                                .projectedWeight
                                ?.toFloatOrNull() ?: lastOne.weight.toFloatOrNull())
                                // split by two as it is barbell
                                ?.minus(barbellDiff / 2)
                                ?.let { (it * 100).roundToInt() / 100f }
                                ?.toString()
                        )
                    }
                }
            }
        val exercisesTares = suggestionRecordsAndOngoing.map {
            computeExerciseTare(
                it.first,
                it.second,
            ) ?: 0f
        }
        val exercisesBarbellTypes = suggestionRecordsAndOngoing.map {
            computeExerciseBarbellType(it.first, it.second)
        }
        // compute modifications, this is a bit slow
        val newSuggestions = List<ModificationSuggestion?>(exercises.size) { null }.toMutableList()
        if (suggestWorkoutModifications) {
            val modificationsByProgramExercise = modifications.groupBy { it.sourceProgramExerciseId }
            val modificationsByExercise = modifications.groupBy { it.sourceExerciseId }
            for (i in exercises.indices) {
                val exercise = exercises.getOrNull(i)
                if (exercise == null) {
                    newSuggestions[i] = null
                    continue
                }
                if (exercise.extProgramExerciseId != null) {
                    modificationsByProgramExercise[exercise.extProgramExerciseId]
                        ?.firstOrNull()
                        ?.let {
                            val newWorkoutExercise = it.targetWorkoutExerciseId?.let {
                                repository.getWorkoutExercise(it).first()
                            }
                            newSuggestions[i] = ModificationSuggestion(
                                type = it.modificationType,
                                originalModification = it,
                                newWorkoutExercise = newWorkoutExercise
                            )
                            continue
                        }
                }
                if (exercise.extProgramExerciseId == null) {
                    modificationsByExercise[exercise.extExerciseId]
                        ?.firstOrNull()
                        ?.let {
                            newSuggestions[i] = ModificationSuggestion(
                                type = it.modificationType,
                                originalModification = it,
                                newWorkoutExercise = it.targetWorkoutExerciseId?.let {
                                    repository.getWorkoutExercise(it).first()
                                }
                            )
                        }
                }
            }
        }
        _currentExerciseState.update {
            it.copy(
                // very bad proxy to make sure we have just processed the real values
                isLoading = exercises.isEmpty()
            )
        }
        WorkoutPagesContent(
            exercises = exercises,
            exerciseRecords = recordsForAllExercises,
            exerciseRepsWeightRows = exerciseRepsWeights,
            exerciseSetsDone = exerciseSetsDone,
            suggestedTares = exercisesTares,
            suggestedBarbellTypes = exercisesBarbellTypes,
            imperialSystem = imperialSystem,
            workoutId = workoutId,
            ongoingRecords = recordsAndOngoingForAllExercises.map { it.second },
            modificationsSuggestions = newSuggestions
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        WorkoutPagesContent()
    )

    private var retrieveExercisesRecords: Job? = null
    private var timerJob: Job? = null
    private var startWorkoutJob: Job? = null
    private var pageChangeJob: Job? = null
    private var retrieveExercisesJob: Job? = null
    // guards against double taps on the phone's complete set button
    private var phoneCompleteSetJob: Job? = null
    private val completeSetMutex = Mutex()

    // set once the workout is saved: from then on nothing must reach the watch or the notification,
    // even if this view model lives on (e.g., the phone is locked and the screen cannot be left)
    @Volatile
    private var workoutFinished = false

    override fun onCleared() {
        super.onCleared()
        shutDownOngoingWorkout()
    }

    /** Ends the ongoing workout (watch, notification), unless a newer workout took over. */
    private fun shutDownOngoingWorkout() {
        timerJob?.cancel()
        // the notification service is shared too: only the owner of the workout may stop it
        if (phoneWorkoutRepository.stopOngoingWorkout(this))
            notificationService.stop()
    }

    init {
        phoneWorkoutRepository.startOngoingWorkout(this)

        observeUserPreferences()
        observeGyms()

        // listens to relevant changes and sends them to wear
        checkWorkoutDataChangesForWear()
        observeSetCompletionsFromWear()
        observeWorkoutCompletionsFromWear()
        observeAcceptedModificationsFromWear()
        observeAddSetFromWear()
        observeEditSetFromWear()
        observeExtendRestFromWear()

        /*
          Compute stuff specific to current exercise (should be recomputed if any value changes)
         */
        viewModelScope.launch {
            combine(
                _currentPage,
                pagesContent,
            ) { page, pagesContent ->
                val currentExercise = pagesContent.exercises.getOrNull(page)
                if (currentExercise == null) {
                    // last page, reset values
                    _currentExerciseState.update {
                        it.copy(
                            exerciseTitle = null,
                            currentExercise = null,
                            currentExerciseOngoingRecord = null,
                        )
                    }
                } else {
                    val variation = if ((currentExercise.variation).isNotBlank())
                        " (${currentExercise.variation})"
                    else ""
                    val title = currentExercise.name.plus(variation)
                    val recordsToDisplay =
                        pagesContent.exerciseRecords.getOrNull(page) ?: emptyList()
                    val currentExerciseOngoingRecord =
                        pagesContent.ongoingRecords.getOrNull(page)
                    val setsDone = currentExerciseOngoingRecord?.reps?.size ?: 0
                    val repsWeight = pagesContent.exerciseRepsWeightRows
                        .getOrNull(page)
                        ?.getOrNull(setsDone)
                    val repsToShow = repsWeight?.let { it.projectedReps ?: it.reps }
                    var weightToShow = repsWeight?.let { it.projectedWeight ?: it.weight }
                    if (weightToShow == "...") {
                        // TODO: it would be cool to infer this value from other exercises
                        weightToShow = null
                    }
                    _currentExerciseState.update {
                        it.copy(
                            exerciseTitle = title,
                            repsBottomBar = repsToShow ?: it.repsBottomBar,
                            repsIsValid = true,
                            weightBottomBar = weightToShow ?: "0.0",
                            weightIsValid = true,
                            currentExerciseOngoingRecord = currentExerciseOngoingRecord,
                            currentExercise = currentExercise,
                            setsDone = setsDone
                        )
                    }
                }
            }.collect()
        }
        viewModelScope.launch {
            // navigating away from the current exercise cancels any ongoing hold timer
            _currentPage.drop(1).collect {
                _currentExerciseState.update {
                    it.copy(
                        exercisePrepTimestamp = null,
                        exercisePrepSecs = null,
                        exerciseTimerTimestamp = null,
                        exerciseTimerTotalSecs = null,
                        exerciseTimerSecs = null,
                        exerciseTimerProgress = 0f,
                        exerciseStopwatchSecs = null
                    )
                }
            }
        }
        viewModelScope.launch {
            combine(
                pagesContent.map { it.suggestedTares }.distinctUntilChanged(),
                pagesContent.map { it.suggestedBarbellTypes }.distinctUntilChanged(),
            ) { tares, barbellTypes -> Pair(tares, barbellTypes) }.distinctUntilChanged().collect { (tares, barbellTypes) ->
                // We only want to use suggested values as init
                _workoutState.update { state ->
                    state.copy(
                        tares = tares,
                        selectedBarbells = tares.mapIndexed { index, tare ->
                            // prefer stored type; fall back to weight-based lookup for old records
                            barbellTypes.getOrNull(index) ?: barbellTypeFromWeight(tare)
                        }
                    )
                }
            }
        }
        // gather stuff for notification
        viewModelScope.launch {
            combine(
                pagesContent.map { it.exercises }.distinctUntilChanged(),
                pagesContent.map { it.exerciseSetsDone }.distinctUntilChanged(),
                _currentPage,
                currentExerciseState.map { it.restTimeSecs }.distinctUntilChanged(),
                currentExerciseState.map { it.restTimestamp }.distinctUntilChanged(),
                currentExerciseState.map { it.currentExerciseRest }.distinctUntilChanged(),
                workoutState.map { it.workoutStarted }.distinctUntilChanged(),
            ) { values ->
                val exercises = values[0] as List<WorkoutExercise>
                val exerciseSetsDone = values[1] as List<Int>
                val currentPage = values[2] as Int
                val restTime = values[3] as Long?
                val restTimestamp = values[4] as Instant?
                val totalRest = values[5] as Long?
                val workoutStarted = values[6] as Boolean

                WorkoutNotificationState(
                    setsPerExercise = exercises.map { it.reps.size },
                    setsDonePerExercise = exerciseSetsDone,
                    currentExercise = currentPage,
                    restTimeSecs = restTime,
                    restTimestamp = restTimestamp?.toEpochMilliseconds() ?:
                        (Date().time + (restTime ?: 0L) * 1000L),
                    totalRest = totalRest,
                    workoutStarted = workoutStarted,
                    currentExerciseImage = exercises.getOrNull(currentPage)?.imageResource
                )
            }.collect {
                if (it.workoutStarted && !workoutFinished) {
                    it.currentExerciseImage?.let { image -> notificationService.preloadExerciseImage(image) }
                    notificationService.updateNotification(it)
                }
            }
        }
        // if android 16+ get promoted notification state once (and then manually refresh)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            _workoutState.update {
                it.copy(
                    canPostPromotedNotifications = notificationService.canPostPromotedNotifications()
                )
            }
        }
        startTimer()
    }

    fun onEvent(event: WorkoutEvent) {
        when (event) {
            is WorkoutEvent.InitWorkout -> {
                viewModelScope.launch {
                    if (workoutState.value.workoutId != 0L) {
                        Log.d("WorkoutViewModel", "Trying to re-init workout!")
                        return@launch
                    }
                    if (event.resumeWorkout) {
                        resumeWorkout()
                    } else {
                        // 0L is no program, try to infer next program from db data
                        val programId = if (event.programId == 0L)
                            inferProgramId()
                        else event.programId
                            ?: repository.addProgram(
                                WorkoutProgram(
                                    extPlanId = null,
                                    orderInWorkoutPlan = 0,
                                    name = "[Unbound Workout]",  // FIXME: put in constant instead
                                )
                            )

                        if (programId == null) {
                            _effects.trySend(
                                WorkoutEffect.ShowErrorAndBack(WorkoutMessage.NO_PROGRAM_TO_START)
                            )
                            return@launch
                        }

                        _workoutState.update { it.copy(programId = programId) }
                        // get workout id
                        var workoutId = 0L
                        // until the location (if any) is known, assume the gym of the last workout
                        val gyms = repository.getGyms().first()
                        val lastGymId = repository.getLastUsedGymId()
                            ?.takeIf { id -> gyms.any { it.gymId == id } }
                        _workoutState.update {
                            workoutId = repository.addWorkoutRecord(
                                WorkoutRecord(extProgramId = programId, extGymId = lastGymId)
                            )
                            it.copy(
                                workoutId = workoutId,
                                gymId = lastGymId,
                                gymSelectionReason = if (lastGymId != null) GymSelectionReason.LAST_WORKOUT
                                    else GymSelectionReason.NONE
                            )
                        }
                        selectNearbyGym(gyms)
                        // once we have workout id, retrieve program exercises
                        val exercises = repository.getProgramExercisesAndInfo(programId)
                            .first().sortedBy { it.orderInProgram }
                        // and create the relative workout exercises
                        val workoutExercises = exercises.map {
                            WorkoutExercise(
                                extExerciseId = it.extExerciseId,
                                extWorkoutId = workoutId,
                                extProgramExerciseId = it.programExerciseId,
                                orderInProgram = it.orderInProgram,
                                variation = it.variation,
                                variationResKey = it.variationResKey,
                                name = it.name,
                                nameResKey = it.nameResKey,
                                image = it.image,
                                imageResKey = it.imageResKey,
                                description = it.description,
                                descriptionResKey = it.descriptionResKey,
                                equipment = it.equipment,
                                note = it.note,
                                reps = it.reps.toList(),
                                rest = it.rest,
                                supersetExercise = it.supersetExercise,
                                userDefined = it.userDefined,
                                overriddenDurationBased = it.overriddenDurationBased,
                                setTypes = it.setTypes,
                                wearRepTrackable = it.wearRepTrackable,
                                firstPhase = it.firstPhase,
                            )
                        }
                        // add workout exercises to db
                        repository.addWorkoutExercises(workoutExercises)
                    }
                    if (event.quickStart) {
                        startWorkout()
                    }
                    // get records to gather last workout's intensity
                    val records =
                        repository.getWorkoutRecordsByProgram(workoutState.value.programId).first()
                    if (records.isNotEmpty()) {
                        _workoutState.update { state ->
                            val lastRecord = records
                                // only consider workouts that were completed
                                .filter{ it.durationSeconds > 0L }
                                .sortedBy { it.startDate }
                                .lastOrNull()
                            if (lastRecord == null)
                                return@update state
                            state.copy(
                                lastWorkoutIntensity = lastRecord.intensityPercent,
                                lastWorkoutModifications = lastRecord.workoutModifications
                            )
                        }
                    }
                    startRetrievingExercises()
                }
            }
            is WorkoutEvent.StartWorkout -> {
                startWorkout()
            }
            is WorkoutEvent.ToggleGymDialog -> {
                _workoutState.update { it.copy(gymDialogOpen = !it.gymDialogOpen) }
            }
            is WorkoutEvent.SelectGym -> {
                gymPickedByUser = true
                _workoutState.update {
                    it.copy(gymId = event.gymId, gymDialogOpen = false, gymCardDismissed = true)
                }
                viewModelScope.launch { saveWorkoutGym(event.gymId) }
            }
            is WorkoutEvent.DismissGymCard -> {
                _workoutState.update { it.copy(gymCardDismissed = true) }
            }
            is WorkoutEvent.ToggleRequestNotificationAccessDialog -> {
                _workoutState.update {
                    it.copy(
                        requestNotificationAccessDialogOpen = !workoutState.value.requestNotificationAccessDialogOpen
                    )
                }
            }
            is WorkoutEvent.ToggleEnterIntensityDialog -> {
                _workoutState.update {
                    it.copy(
                        enterIntensityDialogOpen = !workoutState.value.enterIntensityDialogOpen
                    )
                }
            }
            is WorkoutEvent.DontRequestNotificationAgain -> {
                viewModelScope.launch {
                    preferences.setDontWantNotificationAccess(true)
                }
            }
            is WorkoutEvent.DontRequestOngoingWorkoutNotification -> {
                viewModelScope.launch {
                    preferences.setDontWantOngoingWorkoutNotification(true)
                }
            }
            is WorkoutEvent.StartExerciseTimer -> {
                val currentExIdx = _currentPage.value
                val currentSet = pagesContent.value.exerciseSetsDone.getOrNull(currentExIdx) ?: 0
                val exerciseRow= pagesContent.value.exerciseRepsWeightRows
                    .getOrNull(currentExIdx)
                    ?.getOrNull(currentSet)
                val durationSecs = (exerciseRow?.projectedReps ?: exerciseRow?.reps)?.toLongOrNull()
                if (durationSecs == null ||
                    durationSecs <= 0L ||
                    currentExerciseState.value.exercisePrepTimestamp != null ||
                    currentExerciseState.value.exerciseTimerTimestamp != null
                ) return
                _currentExerciseState.update {
                    it.copy(
                        exercisePrepTimestamp = Clock.System.now() + EXERCISE_TIMER_PREP_SECS.seconds,
                        exerciseTimerTotalSecs = durationSecs,
                        restTimestamp = null
                    )
                }
            }
            is WorkoutEvent.StopExerciseTimer -> {
                if ((currentExerciseState.value.exercisePrepSecs ?: 0L) > 0L) return
                val stopwatchSecs = currentExerciseState.value.exerciseStopwatchSecs ?: 0L
                val totalHeldSecs = (currentExerciseState.value.exerciseTimerTotalSecs ?: 0L) + stopwatchSecs - (currentExerciseState.value.exerciseTimerSecs ?: 0L)
                _currentExerciseState.update {
                    it.copy(
                        repsBottomBar = totalHeldSecs.toString(),
                        repsIsValid = totalHeldSecs > 0L,
                        exercisePrepTimestamp = null,
                        exercisePrepSecs = null,
                        exerciseTimerTimestamp = null,
                        exerciseTimerTotalSecs = null,
                        exerciseTimerSecs = null,
                        exerciseTimerProgress = 0f,
                        exerciseStopwatchSecs = null
                    )
                }
            }
            is WorkoutEvent.ResetExerciseTimer -> {
                _currentExerciseState.update {
                    it.copy(
                        exercisePrepTimestamp = null,
                        exercisePrepSecs = null,
                        exerciseTimerTimestamp = null,
                        exerciseTimerTotalSecs = null,
                        exerciseTimerSecs = null,
                        exerciseTimerProgress = 0f,
                        exerciseStopwatchSecs = null
                    )
                }
            }
            is WorkoutEvent.CompleteSet -> {
                if (phoneCompleteSetJob?.isActive == true)
                    return
                _currentExerciseState.update {
                    it.copy(
                        exercisePrepTimestamp = null,
                        exercisePrepSecs = null,
                        exerciseTimerTimestamp = null,
                        exerciseTimerTotalSecs = null,
                        exerciseTimerSecs = null,
                        exerciseTimerProgress = 0f,
                        exerciseStopwatchSecs = null
                    )
                }
                phoneCompleteSetJob = viewModelScope.launch {
                    startWorkoutJob?.join()
                    if (currentExerciseState.value.repsBottomBar.toUIntOrNull() == null ||
                        currentExerciseState.value.weightBottomBar.toFloatOrNull() == null) {
                        // should not happen
                        Log.d("WorkoutViewModel", "Tried to complete a set with invalid weight or reps: $currentExerciseState")
                        _effects.trySend(WorkoutEffect.ShowMessage(WorkoutMessage.INVALID_SET))
                        return@launch
                    }

                    val exercise = currentExerciseState.value.currentExercise
                    var exerciseRest = exercise
                        ?.rest
                        ?.getOrNull(currentExerciseState.value.setsDone)
                        ?.toLong() ?: 0L
                    val nextExercise = pagesContent.value.exercises.getOrNull(
                        _currentPage.value + 1
                    )
                    val prevExercise = pagesContent.value.exercises.getOrNull(
                        _currentPage.value - 1
                    )
                    // if superset with next exercise, skip rest
                    if (exercise?.supersetExercise != null && exercise.supersetExercise == nextExercise?.extProgramExerciseId) {
                        exerciseRest = 0L
                    }
                    val restTimestamp = Clock.System.now() + exerciseRest.seconds
                    // if sets done == total sets, scroll to next if any
                    val setsDone = currentExerciseState.value.setsDone
                    val totalSets = currentExerciseState.value.currentExercise?.reps?.size ?: 0
                    val shouldAdvanceEx = false
                    // the logic below scrolls to next exercise when completing one but I don't like it
                    // imagine e.g., user wants to add a set
//                    val shouldAdvanceEx = setsDone == totalSets - 1 && (_currentPage.value+1 < pagesContent.value.exercises.size)
                    // check if superset
                    val exerciseToScrollTo = if (exercise?.supersetExercise != null && exercise.supersetExercise == prevExercise?.extProgramExerciseId) {
                        if (shouldAdvanceEx)
                            _currentPage.value + 1
                        else
                            _currentPage.value - 1
                    } else if (exercise?.supersetExercise != null && exercise.supersetExercise == nextExercise?.extProgramExerciseId) {
                        _currentPage.value + 1
                    } else if (shouldAdvanceEx) {
                        _currentPage.value + 1
                    } else
                        _currentPage.value
                    // complete first, then send to watch (will take time)
                    completeSet(
                        exercise = exercise,
                        exerciseRest = exerciseRest,
                        restTimestamp = restTimestamp,
                        reps = currentExerciseState.value.repsBottomBar.toInt(),
                        weight = currentExerciseState.value.weightBottomBar.toFloat(),
                    ).join()
                    _effects.trySend(
                        WorkoutEffect.AdvancePage(exerciseToScrollTo)
                    )
                    try {
                        if (phoneWorkoutRepository.apiIsAvailable()) {
                            phoneToWatchService.scrollToExercise(
                                Workout.ExerciseToScrollTo.newBuilder()
                                    .setExerciseIndex(exerciseToScrollTo)
                                    .setWorkoutId(workoutState.value.workoutId)
                                    .build()
                            )
                            phoneToWatchService.setRest(
                                Workout.RestPhone2Watch.newBuilder()
                                    .setRest(exerciseRest)
                                    .setRestTimestamp(restTimestamp.toProtoTimestamp())
                                    .setWorkoutId(workoutState.value.workoutId)
                                    .build()
                            )
                        }
                    } catch (e: Exception) {
                        Log.e("WorkoutViewModel", "Failed to set rest/scroll to exercise on watch", e)
                    }
                }
            }
            is WorkoutEvent.FinishWorkout -> {
                viewModelScope.launch {
                    val healthData = try {
                        // don't let an unreachable watch prevent the workout from being saved
                        if (phoneWorkoutRepository.apiIsAvailable())
                            withTimeoutOrNull(WATCH_HEALTH_DATA_TIMEOUT_MILLIS) {
                                phoneToWatchService.getHealthData(Empty.newBuilder().build())
                            }
                        else null
                    } catch (e: Exception) {
                        Log.e("WorkoutViewModel", "Failed to get health data from watch", e)
                        null
                    } ?: Workout.CompleteWorkout.newBuilder()
                        .setCalories(0f)
                        .setAvgHeartRate(0)
                        .setMaxHeartRate(0)
                        .setMinHeartRate(0)
                        .build()
                    finishWorkout(
                        intensity = event.workoutIntensity,
                        calories = if (healthData.calories != 0f) healthData.calories else null,
                        maxHeartRate = if (healthData.maxHeartRate != 0) healthData.maxHeartRate else null,
                        minHeartRate = if (healthData.minHeartRate != 0) healthData.minHeartRate else null,
                        avgHeartRate = if (healthData.avgHeartRate != 0) healthData.avgHeartRate else null,
                        heartRates = if (healthData.heartRatesCount > 0) healthData.heartRatesList.toList() else null,
                        watchExerciseStartEpochMillis = if (healthData.watchExerciseStartEpochMillis != 0L) healthData.watchExerciseStartEpochMillis else null
                    )
                }
            }
            is WorkoutEvent.CancelWorkout -> {
                // the screen is left right away, which cancels the scope
                viewModelScope.launch(NonCancellable) {
                    preferences.setCurrentWorkout(null)
                }
            }
            is WorkoutEvent.DeleteCurrentRecords -> {
                viewModelScope.launch {
                    repository.deleteWorkoutExerciseRecords(workoutState.value.workoutId)
                }
            }
            is WorkoutEvent.GoToNextExercise -> {
                // skip exercises already completed (e.g. done out of order: 1 -> 3 -> 2 goes to 4),
                // or go to the final page if every exercise is done
                val page = nextUnfinishedExerciseIndex(_currentPage.value)
                    ?: pagesContent.value.exercises.size
                _effects.trySend(WorkoutEffect.AdvancePage(page))
            }
            is WorkoutEvent.AddSetToCurrentExercise -> {
                // FIXME: check that other internals are not indirectly updated
                val exercise = currentExerciseState.value.currentExercise
                if (exercise == null) {
                    Log.e("WorkoutViewModel", "Tried to add a set to a null current exercise")
                    _effects.trySend(WorkoutEffect.ShowMessage(WorkoutMessage.ADD_SET_UNKNOWN_EXERCISE))
                    return
                }
                viewModelScope.launch {
                    addSetToExercise(exercise)
                }
            }
            is WorkoutEvent.UpdateReps -> {
                _currentExerciseState.update {
                    it.copy(
                        repsBottomBar = event.newValue,
                        repsIsValid = event.newValue.toUIntOrNull()?.let { it > 0U } == true
                    )
                }
            }
            is WorkoutEvent.UpdateWeight -> {
                _currentExerciseState.update {
                    it.copy(
                        weightBottomBar = event.newValue,
                        weightIsValid = event.newValue.toFloatOrNull() != null
                    )
                }
            }
            is WorkoutEvent.AutoStepWeight -> {
                var increment = when (event.equipment) {
                    Equipment.EVERYTHING -> throw Exception("Was asked about the increment of 'everything' equipment. This should not happen.")  // should never happen
                    Equipment.BARBELL -> workoutState.value.incrementBarbell
                    Equipment.BODY_WEIGHT -> workoutState.value.incrementBodyweight
                    Equipment.CABLES -> workoutState.value.incrementCable
                    Equipment.DUMBBELL -> workoutState.value.incrementDumbbell
                    Equipment.MACHINE -> workoutState.value.incrementMachine
                }
                if (event.subtract)
                    increment *= -1f
                val newValue = (event.newValue.toFloatOrNull() ?: 0f) + increment
                _currentExerciseState.update { it.copy(weightBottomBar = newValue.toString()) }
            }
            is WorkoutEvent.UpdateTare -> {
                val page = _currentPage.value
                val tares = workoutState.value.tares.toMutableList()
                val selectedBarbells = workoutState.value.selectedBarbells.toMutableList()
                // recap page, or tares not populated yet
                if (page !in tares.indices || page !in selectedBarbells.indices)
                    return
                tares[page] = event.newValue
                selectedBarbells[page] = event.barbellType
                _workoutState.update { it.copy(tares = tares, selectedBarbells = selectedBarbells) }
            }
            is WorkoutEvent.UpdateSetType -> {
                val exercise = pagesContent.value.exercises
                    .getOrNull(event.page)
                // legacy exercises may have no set types, treat them as all normal
                val newTypes = exercise?.setTypes?.toMutableList()
                    ?: MutableList(exercise?.reps?.size ?: 0) { SetType.NORMAL }
                val currentType = newTypes.getOrElse(event.set) { SetType.NORMAL }
                var setToChange = event.set
                if (currentType == SetType.WARMUP && event.type != SetType.WARMUP) {
                    // if trying to remove a warmup set that is followed by warmup sets, change the last one instead
                    val lastIndex = newTypes.lastIndexOf(SetType.WARMUP)
                    if (lastIndex != -1) {
                        setToChange = lastIndex
                    }
                }
                while (newTypes.size <= setToChange) {
                    newTypes.add(SetType.NORMAL)
                }
                newTypes[setToChange] = event.type
                if (exercise != null) {
                    val ongoingRecord = pagesContent.value.ongoingRecords.getOrNull(event.page)
                    viewModelScope.launch {
                        repository.updateWorkoutExerciseSetTypes(
                            workoutExerciseId = exercise.workoutExerciseId,
                            setTypes = newTypes
                        )
                        // keep already completed sets in sync
                        if (ongoingRecord != null) {
                            repository.updateExerciseRecordSetTypes(
                                recordId = ongoingRecord.recordId,
                                setTypes = newTypes
                            )
                        }
                    }
                }
            }
            is WorkoutEvent.EditSetRecord -> {
                viewModelScope.launch {
                    editSetRecord(event.exerciseInWorkout, event.set, event.reps, event.weight)
                }
            }
            is WorkoutEvent.DeleteSetRecord -> {
                viewModelScope.launch {
                    val record = pagesContent.value.ongoingRecords.getOrNull(event.exerciseInWorkout)

                    if (record == null) {
                        // There is a problem
                        Log.e("WorkoutViewModel", "Tried to edit a record that does not exist")
                        return@launch
                    }
                    val reps = record.reps.toMutableList()
                    val weights = record.weights.toMutableList()
                    if (event.set >= reps.size || event.set >= weights.size) {
                        Log.e("WorkoutViewModel", "Tried to delete a set that does not exist")
                        return@launch
                    }
                    // keep all the per-set lists aligned (older records may have shorter ones)
                    fun <T> List<T>.withoutSet() =
                        if (event.set < size) toMutableList().apply { removeAt(event.set) } else this
                    reps.removeAt(event.set)
                    weights.removeAt(event.set)
                    val rest = record.rest.withoutSet()
                    val setTypes = record.setTypes?.withoutSet()
                    val trackingResults = record.trackingResults.withoutSet()
                    if (reps.isEmpty()) {
                        // delete record instead
                        repository.deleteExerciseRecord(record.recordId)
                    } else {
                        repository.addExerciseRecord(
                            ExerciseRecord(
                                recordId = record.recordId,
                                extExerciseId = record.extExerciseId,
                                extWorkoutId = record.extWorkoutId,
                                extWorkoutExerciseId = record.extWorkoutExerciseId,
                                exerciseInWorkout = record.exerciseInWorkout,
                                date = record.date,
                                reps = reps,
                                weights = weights,
                                variation = record.variation,
                                variationResKey = record.variationResKey,
                                rest = rest,
                                tare = record.tare,
                                barbellTypeResKey = record.barbellTypeResKey,
                                overriddenDurationBased = record.overriddenDurationBased,
                                setTypes = setTypes,
                                trackingResults = trackingResults
                            )
                        )
                    }
                }
            }
            is WorkoutEvent.AcceptSuggestedModification -> {
                acceptModification(event.exerciseInWorkout)
            }
            is WorkoutEvent.ResetWaitingForExerciseAdd -> {
                /*
                This is used to check if user added an exercise to the workout; flow is:
                - user taps add and navigates to adding exercise
                - observeAddingExerciseJob checks if db gets updated
                - once screen is resumed, ResetWaitingForExerciseAdd gets called
                - wait for db to write and possibly observeAddingExerciseJob to finish
                    - if doesn't finish in 2000ms we assume the user did not add an exercise
                      (and just went back), thus terminate job
                 */
                viewModelScope.launch {
                    // FIXME: currently waiting for db to update but can be variable
                    //  should change overall logic to navigating back with result
                    delay(2000)
                    observeAddingExerciseJob?.cancel()
                    observeAddingExerciseJob = null
                }
            }
            is WorkoutEvent.AddExercise -> {
                observeAddingExerciseJob?.cancel()
                val ex = pagesContent.value.exercises.getOrNull(event.exerciseInWorkout)
                observeAddingExerciseJob = viewModelScope.launch {
                    val pendingModification = ex?.let {
                        WorkoutRecord.WorkoutModification(
                            sourceProgramExerciseId = it.extProgramExerciseId,
                            sourceExerciseId = it.extExerciseId,
                            sourceWorkoutExerciseId = it.workoutExerciseId,
                            targetWorkoutExerciseId = null,
                            targetExerciseId = null,
                            modificationType = WorkoutRecord.ModificationType.EXERCISE_ADDED
                        )
                    }
                    // wait for exercise to be added to possible scroll position
                    pagesContent.mapNotNull { stateFlow ->
                        if (stateFlow.exercises.size > event.originalSize) {
                            stateFlow.exercises.getOrNull(event.exerciseInWorkout+1)
                        } else {
                            null
                        }
                    }
                    .first()
                    .let { exercise ->
                        _effects.trySend(
                            WorkoutEffect.AdvancePage(
                                event.exerciseInWorkout+1
                            )
                        )
                        pendingModification?.let {
                            workoutModifications.add(
                                it.copy(
                                    targetWorkoutExerciseId = exercise.workoutExerciseId,
                                    targetExerciseId = exercise.extExerciseId
                                )
                            )
                        }

                    }

                }
            }
            is WorkoutEvent.ReplaceExercise -> {
                observeAddingExerciseJob?.cancel()
                val ex = pagesContent.value.exercises.getOrNull(event.exerciseInWorkout)
                val oldWorkoutExerciseIds = pagesContent.value.exercises
                    .map { it.workoutExerciseId }
                    .toSet()
                // wait for exercise to be added, then remove old one
                observeAddingExerciseJob = viewModelScope.launch {
                    val pendingModification = ex?.let {
                        WorkoutRecord.WorkoutModification(
                            sourceProgramExerciseId = it.extProgramExerciseId,
                            sourceExerciseId = it.extExerciseId,
                            sourceWorkoutExerciseId = it.workoutExerciseId,
                            targetWorkoutExerciseId = null,
                            targetExerciseId = null,
                            modificationType = WorkoutRecord.ModificationType.EXERCISE_REPLACED
                        )
                    }
                    pagesContent.mapNotNull { stateFlow ->
                            if (stateFlow.exercises.size > event.originalSize) {
                                // the new exercise is not necessarily the last one
                                stateFlow.exercises.firstOrNull {
                                    it.workoutExerciseId !in oldWorkoutExerciseIds
                                }
                            } else {
                                null
                            }
                        }
                        .first() // Get the first non-null emission (meaning the condition is met)
                        .let { newEx ->
                            // Now that the condition is met, perform repository operations
                            if (ex == null) {
                                Log.w("WorkoutViewModel", "Tried to replace an exercise that does not exist")
                                return@let
                            }
                            repository.deleteWorkoutExercise(ex.workoutExerciseId)
                            repository.updateWorkoutExerciseNumber(
                                WorkoutExerciseReorder(
                                    newEx.workoutExerciseId,
                                    event.exerciseInWorkout
                                )
                            )
                            pendingModification?.let {
                                workoutModifications.add(
                                    it.copy(
                                        targetWorkoutExerciseId = newEx.workoutExerciseId,
                                        targetExerciseId = newEx.extExerciseId
                                    )
                                )
                            }
                        }
                }
            }
            is WorkoutEvent.RemoveExercise -> {
                val ex = pagesContent.value.exercises.getOrNull(event.exerciseInWorkout)
                viewModelScope.launch {
                    if (ex == null) {
                        Log.w("WorkoutViewModel", "Tried to remove an exercise that does not exist")
                        return@launch
                    }
                    workoutModifications.add(
                        WorkoutRecord.WorkoutModification(
                            sourceProgramExerciseId = ex.extProgramExerciseId,
                            sourceExerciseId = ex.extExerciseId,
                            sourceWorkoutExerciseId = ex.workoutExerciseId,
                            targetWorkoutExerciseId = null,
                            targetExerciseId = null,
                            modificationType = WorkoutRecord.ModificationType.EXERCISE_SKIPPED
                        )
                    )
                    repository.deleteWorkoutExercise(
                        ex.workoutExerciseId
                    )
                    repository.shiftWorkoutExercisesToLeft(
                        workoutState.value.workoutId,
                        event.exerciseInWorkout
                    )
                }
            }
            is WorkoutEvent.ToggleOtherEquipmentDialog -> {
                _workoutState.update { it.copy(
                    otherEquipmentDialogOpen = !workoutState.value.otherEquipmentDialogOpen
                ) }
            }

            is WorkoutEvent.UpdateCurrentPage -> {
                pageChangeJob?.cancel()

                // Debounce rapid page changes (e.g., during fast swiping)
                pageChangeJob = viewModelScope.launch {
                    delay(50) // 50ms debounce - adjust as needed
                    if (event.currentPage != _currentPage.value) {
                        _currentPage.update { event.currentPage }
                    }
                }
            }
            is WorkoutEvent.RefreshHasPromptedNotificationsAccess -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                    _workoutState.update {
                        it.copy(
                            canPostPromotedNotifications = notificationService.canPostPromotedNotifications()
                        )
                    }
                }
            }
            is WorkoutEvent.UpdateUserWeight -> {
                viewModelScope.launch {
                    // also stores the date and sends it to health connect, like the profile does
                    healthConnectRepository.updateUserWeight(event.weight)
                }
            }
        }
    }

    private fun acceptModification(index: Int) {
        val modification = pagesContent.value.modificationsSuggestions.getOrNull(
            index
        )
        if (modification == null) {
            Log.e("WorkoutViewModel", "Tried to accept a modification that does not exist with index: $index")
            return
        }
        if (
            modification.type != WorkoutRecord.ModificationType.EXERCISE_SKIPPED &&
            modification.newWorkoutExercise == null
        ) {
            Log.e("WorkoutViewModel", "Tried to accept a modification ${modification.type} but newWorkoutExercise is null")
            return
        }

        val sourceEx = pagesContent.value.exercises.getOrNull(
            index
        )
        if (sourceEx == null) {
            Log.e("WorkoutViewModel", "Tried to modify from a workout exercise that does not exist")
            return
        }
        // when adding/replacing
        var targetWorkoutExerciseId: Long? = null
        viewModelScope.launch {
            when (modification.type) {
                WorkoutRecord.ModificationType.EXERCISE_ADDED -> {
                    repository.shiftWorkoutExercisesToRight(
                        workoutState.value.workoutId,
                        index+1
                    )
                    targetWorkoutExerciseId = repository.addWorkoutExercise(
                        modification.newWorkoutExercise!!.copy(
                            workoutExerciseId = 0L,
                            extWorkoutId = workoutState.value.workoutId,
                            orderInProgram = index+1
                        )
                    )
                    _effects.trySend(
                        WorkoutEffect.AdvancePage(
                            index+1
                        )
                    )
                }

                WorkoutRecord.ModificationType.EXERCISE_REPLACED -> {
                    repository.deleteWorkoutExercise(sourceEx.workoutExerciseId)
                    targetWorkoutExerciseId = repository.addWorkoutExercise(
                        modification.newWorkoutExercise!!.copy(
                            workoutExerciseId = 0L,
                            extWorkoutId = workoutState.value.workoutId,
                            orderInProgram = index
                        )
                    )
                }
                WorkoutRecord.ModificationType.EXERCISE_SKIPPED -> {
                    repository.deleteWorkoutExercise(sourceEx.workoutExerciseId)
                    repository.shiftWorkoutExercisesToLeft(
                        workoutState.value.workoutId,
                        index
                    )
                }
            }
            _workoutState.update {
                it.copy(
                    lastWorkoutModifications = it.lastWorkoutModifications.minus(
                        modification.originalModification
                    )
                )
            }
            workoutModifications.add(
                modification.originalModification.copy(
                    sourceWorkoutExerciseId = sourceEx.workoutExerciseId,
                    targetWorkoutExerciseId = targetWorkoutExerciseId,
                )
            )
        }
    }

    /**
     * Index of the first exercise after [currentIndex] (wrapping around) that still has sets left,
     * or null if every other exercise is complete.
     */
    private fun nextUnfinishedExerciseIndex(currentIndex: Int): Int? {
        val exercises = pagesContent.value.exercises
        val setsDone = pagesContent.value.exerciseSetsDone
        return (((currentIndex + 1) until exercises.size) + (0 until currentIndex)).firstOrNull {
            (setsDone.getOrNull(it) ?: 0) < exercises[it].reps.size
        }
    }

    private fun getUpdatedRecords(
        currentExercise: WorkoutExercise?,
        records: Map<Long, List<ExerciseRecordAndEquipment>>,
        currentPage: Int,
        workoutId: Long
    ): Pair<List<ExerciseRecordAndEquipment>, ExerciseRecordAndEquipment?> {
        if (currentExercise == null) {
            return emptyList<ExerciseRecordAndEquipment>() to null
        }

        val currentExerciseRecords = records[currentExercise.extExerciseId] ?: emptyList()

        // record being set right now for current exercise
        val ongoingRecord = currentExerciseRecords.find {
            it.extWorkoutId == workoutId && it.extWorkoutExerciseId == currentExercise.workoutExerciseId
        }

        // records for current exercise minus ongoingRecord
        val recordsToDisplay = if (ongoingRecord != null)
            currentExerciseRecords.minus(ongoingRecord).sortedByDescending { it.date }
        else
            currentExerciseRecords.sortedByDescending { it.date }

        return recordsToDisplay to ongoingRecord
    }

    /**
     * True if the exercise has been planned differently than the last time it was recorded,
     * e.g., it comes from a different program (exercise) or the reps have been edited.
     * In this case, reps/weights from the last record should not be copied as-is.
     */
    private fun hasProgramChanged(
        currentExercise: WorkoutExercise,
        lastOldWorkoutExercise: WorkoutExercise?
    ): Boolean {
        // no history (or legacy record not linked to a workout exercise): nothing to compare with
        if (lastOldWorkoutExercise == null) return false
        // different program exercise, e.g., different program or exercise added during workout
        if (currentExercise.extProgramExerciseId != lastOldWorkoutExercise.extProgramExerciseId)
            return true
        // same program exercise, check if reps were edited since. Only compare the common sets,
        // as user may have added sets during the last workout.
        // Set types are not compared as they can be changed during the workout
        val commonSets = min(currentExercise.reps.size, lastOldWorkoutExercise.reps.size)
        return currentExercise.reps.take(commonSets) != lastOldWorkoutExercise.reps.take(commonSets)
    }

    /**
     * Estimate the weight for [targetReps] from the best estimated 1RM of the most recent records,
     * rounded to the nearest [increment]. Returned weight is in the same space as the records
     * (e.g., per side for barbell/dumbbell, without tare), converted to lb if [imperialSystem].
     */
    private fun estimateWeightFromHistory(
        recordsToDisplay: List<ExerciseRecordAndEquipment>,
        targetReps: Int,
        imperialSystem: Boolean,
        increment: Float,
    ): Float? {
        if (targetReps <= 0) return null
        // best of last few records, so that a single bad (or deload) workout does not drag it down
        val bestRecord = recordsToDisplay
            .filter { it.weights.isNotEmpty() }
            .take(3)
            .maxByOrNull { estimate1RM(it) } ?: return null
        // total load, invert it (Epley) and go back to per side without tare
        val totalOneRepMax = estimate1RM(bestRecord)
        val sides = loadsPerSet(bestRecord.equipment, bestRecord.nameResKey)
        val totalWeight = totalOneRepMax / (1 + targetReps / 30f)
        val weight = maybeKgToLb(
            max(0f, (totalWeight - bestRecord.tare) / sides),
            imperialSystem
        )
        if (increment <= 0f) return weight
        // round to nearest increment (and to 2 decimals to avoid float artifacts)
        return ((weight / increment).roundToInt() * increment * 100).roundToInt() / 100f
    }

    private fun computeNextWeight(
        recordsToDisplay: List<ExerciseRecordAndEquipment>,
        plannedReps: List<Int>,
        estimateFromHistory: Boolean, // true if weights should not be copied from last record
        ongoingRecordWeightPreviousSet: Float?,
        setsDone: Int,
        barbellDiff: Float,
        imperialSystem: Boolean,
        setTypes: List<SetType>?,
        isUpcomingSet: Boolean, // true if is the very next set user will do
        isPyramid: Boolean, // true if pyramid exercise e.g., reps = 2, 4, 6 (or reverse)
        increment: Float,
    ): Float? {
        /*
         weight is taken in this order:
         0. If first set (or first set of a new set type), take from last record
         0a. If not pyramid and normal set, will average over the weight of old records;
             and take ceil following default increment
         1. If not first set, check last set weight:
         1a. If equals to the same set from last record, take from last record
         2. Otherwise, check whether the weight also changed between sets in last record (e.g., pyramid)
         2a. If not, keep weight from previous set
         (not used rn)
         ~3. Otherwise, take last record increased/decreased by same amount as previous set~

         If estimateFromHistory (i.e., program changed since last record), working sets instead:
         E1. If not first set and planned reps are the same as previous set, keep previous set weight
         E2. Otherwise, estimate weight for planned reps from the 1RM of the latest records
         */

        // do not propagate ongoing weight across set type boundaries (e.g., warmup -> normal)
        val previousSetType = setTypes?.getOrNull(setsDone - 1) ?: SetType.NORMAL
        val currentSetType = setTypes?.getOrNull(setsDone) ?: SetType.NORMAL
        // detect set type boundary. Boundary should not count if new type is "suggested set"
        val setTypeBoundary = setsDone > 0 && previousSetType != currentSetType && currentSetType != SetType.AWESOME

        // this is the record of the last record before current workout
        val lastOldRecord = recordsToDisplay.firstOrNull()

        var weightCandidate: Float?
        // warmups and drop sets do not relate to the planned reps, fallback to normal logic for them
        if (
            estimateFromHistory &&
            currentSetType in listOf(SetType.NORMAL, SetType.FAILURE, SetType.AWESOME)
        ) {
            val targetReps = plannedReps.getOrNull(setsDone)
            val carryOver = setsDone > 0 && !setTypeBoundary &&
                ongoingRecordWeightPreviousSet != null &&
                targetReps == plannedReps.getOrNull(setsDone - 1)
            weightCandidate = if (carryOver) {
                ongoingRecordWeightPreviousSet
            } else {
                targetReps?.let {
                    estimateWeightFromHistory(recordsToDisplay, it, imperialSystem, increment)
                } ?: ongoingRecordWeightPreviousSet
            }
            if (isUpcomingSet) {
                weightCandidate = weightCandidate?.plus(barbellDiff / 2)
            }
            return weightCandidate
        }

        var oldRecordWeightCurrentSet: Float? = null
        var oldRecordWeightPreviousSet: Float? = null
        var avgOldRecordWeight: Float? = null
        // try to copy from last old record
        if (lastOldRecord != null) {
            oldRecordWeightCurrentSet = lastOldRecord.weights.getOrNull(setsDone)?.let {
                maybeKgToLb(
                    it,
                    imperialSystem
                )
            }
            oldRecordWeightPreviousSet = lastOldRecord.weights.getOrNull(setsDone-1)?.let {
                maybeKgToLb(
                    it,
                    imperialSystem
                )
            }
            val relevantOldRecords = lastOldRecord.weights.zip(
                lastOldRecord.setTypes ?: List(lastOldRecord.weights.size) { SetType.NORMAL }
            ).filter { it.second == SetType.NORMAL }.map { maybeKgToLb(it.first, imperialSystem) }
            if (
                (currentSetType == SetType.NORMAL || currentSetType == SetType.AWESOME) &&
                !isPyramid &&
                relevantOldRecords.isNotEmpty()
            ) {
                relevantOldRecords.average().let {
                    avgOldRecordWeight = it.toFloat()
                }
                // when we average we also want to have the weight rounded up to the next increment,
                // but only if it is different from the current and previous set weights
                // i.e., suppose user is doing an exercise where increments are different from the
                // default, and they are doing the same weight as last time,
                // we don't want to round it up to the nearest (wrong) increment
                if (
                    avgOldRecordWeight != oldRecordWeightCurrentSet &&
                    avgOldRecordWeight != oldRecordWeightPreviousSet &&
                    avgOldRecordWeight != null
                ) {
                    // now round it up to the next increment (and to 2 decimals to avoid float
                    // artifacts). The tolerance avoids rounding up values already on an increment
                    if (increment > 0f) {
                        val steps = ceil(avgOldRecordWeight / increment - 1e-4f)
                        avgOldRecordWeight = (steps * increment * 100).roundToInt() / 100f
                    }
                }
            }
        }
        if (setsDone == 0 || setTypeBoundary) {
            weightCandidate = avgOldRecordWeight ?: oldRecordWeightCurrentSet
        } else if (ongoingRecordWeightPreviousSet != null) {
            if (ongoingRecordWeightPreviousSet == oldRecordWeightPreviousSet) {
                weightCandidate = oldRecordWeightCurrentSet
            } else {
                weightCandidate = ongoingRecordWeightPreviousSet
            }
        } else {
            weightCandidate = avgOldRecordWeight ?: oldRecordWeightCurrentSet
        }

        // I am not particularly convinced by this 'delta' logic. For now, let's comment it out
//        } else if (oldRecordWeightCurrentSet != null && oldRecordWeightPreviousSet != oldRecordWeightCurrentSet) {
//            var delta = oldRecordWeightPreviousSet?.let { ongoingRecordWeightPreviousSet?.minus(it) }
//            weightCandidate = oldRecordWeightCurrentSet.plus(delta ?: 0f)

        if (isUpcomingSet) {
            weightCandidate = weightCandidate?.plus(barbellDiff / 2)
        }
        return weightCandidate
    }

    fun computeNextRep(
        currentExercise: WorkoutExercise,
        recordsToDisplay: List<ExerciseRecordAndEquipment>,
        ongoingLastRep: Int?,
        setsDone: Int,
        programChanged: Boolean, // if true, reps from last record are not relevant anymore
    ): Int? {
        val setTypes = currentExercise.setTypes

        // do not propagate ongoing reps across set type boundaries (e.g., warmup -> normal)
        val previousSetType = setTypes?.getOrNull(setsDone - 1) ?: SetType.NORMAL
        val currentSetType = setTypes?.getOrNull(setsDone) ?: SetType.NORMAL
        val setTypeBoundary = setsDone > 0 && previousSetType != currentSetType

        val lastOldRecord = recordsToDisplay.firstOrNull()
        val oldRecordRepCurrentSet = lastOldRecord?.reps?.getOrNull(setsDone)
        val oldRecordRepPreviousSet = lastOldRecord?.reps?.getOrNull(setsDone - 1)

        // reps user should do per program
        val upcomingReps = currentExercise.reps.getOrNull(setsDone)

        if (setsDone == 0 || setTypeBoundary) {
            // first set (or first set of a new type): prefer what user actually did last time
            // unless program changed since then
            return if (programChanged) upcomingReps else oldRecordRepCurrentSet ?: upcomingReps
        }

        // reps done last set
        val lastRepsDone = ongoingLastRep
        val lastRepsThatShouldHaveBeenDone = currentExercise.reps.getOrNull(setsDone - 1)
        if (!programChanged && oldRecordRepPreviousSet == lastRepsDone) {
            // user is on track with history: follow historical reps for current set
            return oldRecordRepCurrentSet ?: upcomingReps
        }
        if (lastRepsThatShouldHaveBeenDone == lastRepsDone) {
            // user is following program
            return upcomingReps
        }
        if (lastRepsThatShouldHaveBeenDone == upcomingReps) {
            // user is not following the program and is in a situation like this:
            // (reps to be done -> reps done)
            // set 1: 10 -> 11
            // set 2: 10 -> ??
            // here, we suggest 11
            return lastRepsDone
        }
        // here, additional heuristics can be added. For now, we fall back to the program
        return upcomingReps
    }

    fun computeExerciseTare(
        recordsToDisplay: List<ExerciseRecordAndEquipment>,
        ongoingRecord: ExerciseRecordAndEquipment?
    ): Float? {
        // heuristic: tare is taken from previous set if available, otherwise from previous record


        // this is the record of the last record before current workout
        val lastOldRecord = recordsToDisplay.firstOrNull()

        var tareCandidate: Float? = null
        if (lastOldRecord != null) {
            tareCandidate = lastOldRecord.tare
        }
        if (ongoingRecord != null) {
            tareCandidate = ongoingRecord.tare
        }
        return tareCandidate
    }

    fun computeExerciseBarbellType(
        recordsToDisplay: List<ExerciseRecordAndEquipment>,
        ongoingRecord: ExerciseRecordAndEquipment?
    ): BarbellType? {
        val lastOldRecord = recordsToDisplay.firstOrNull()
        var typeCandidate: BarbellType? = lastOldRecord?.barbellTypeResKey
            ?.takeIf { it.isNotEmpty() }
            ?.let { key -> BarbellType.entries.find { it.barbellResKey == key } }
        if (ongoingRecord != null) {
            typeCandidate = ongoingRecord.barbellTypeResKey
                .takeIf { it.isNotEmpty() }
                ?.let { key -> BarbellType.entries.find { it.barbellResKey == key } }
                ?: typeCandidate
        }
        return typeCandidate
    }

    private fun startRetrievingExercises() {
        // should not called more than once
        if (retrieveExercisesJob != null) {
            Log.w("WorkoutViewModel", "Tried to start retrieving exercises more than once")
            return
        }
        retrieveExercisesJob = viewModelScope.launch {
            repository.getWorkoutExercises(workoutState.value.workoutId).collect{ exs ->
                val sortedExs = exs.sortedBy { it.orderInProgram }
                _workoutExercises.update { sortedExs }
                retrieveExercisesRecords?.cancel()
                retrieveExercisesRecords = this.launch {
                    repository.getExerciseRecordsAndEquipment(
                        sortedExs.map { it.extExerciseId },
                        trackingWorkoutId = workoutState.value.workoutId
                    ).collect { records ->
                        val allRecords = records.groupBy { it.extExerciseId }
                        // fetch what was planned for the latest records (i.e., up to the most
                        // recent one from a past workout) to know whether program has changed
                        val workoutId = workoutState.value.workoutId
                        val workoutExerciseIds = allRecords.values.flatMap { exRecords ->
                            val sorted = exRecords
                                .filter { it.reps.isNotEmpty() }
                                .sortedByDescending { it.date }
                            val lastPastIndex = sorted.indexOfFirst { it.extWorkoutId != workoutId }
                            if (lastPastIndex == -1) sorted else sorted.take(lastPastIndex + 1)
                        }.map { it.extWorkoutExerciseId }.filter { it != 0L }.distinct()
                        val recordsWorkoutExercises = repository
                            .getWorkoutExercisesByIds(workoutExerciseIds)
                            .associateBy { it.workoutExerciseId }
                        _recordsWorkoutExercises.update { recordsWorkoutExercises }
                        // TODO: sort by date before putting in
                        _allRecords.update { allRecords }
                    }
                }
            }
        }
        viewModelScope.launch {
            repository.getWorkoutExerciseRecordsAndInfo(workoutState.value.workoutId).collect { exs ->
                _workoutState.update { it.copy(hasRecordedExercise = exs.isNotEmpty()) }
            }
        }
    }

    private fun startWorkout() {
        if (workoutState.value.startDate == null) {
            startWorkoutJob = viewModelScope.launch {
                val currentDateTime = Clock.System.now()
                // possibly blocking
                val workoutId = workoutState.mapNotNull {
                    if (it.workoutId != 0L) it.workoutId else null
                }.first()
                repository.startWorkout(
                    WorkoutRecordStart(
                        workoutId = workoutId,
                        startDate = currentDateTime
                    )
                )
                preferences.setCurrentWorkout(workoutId)

                val autoOpenWear = workoutState.mapNotNull { it.autoOpenWear }.first()
                if (autoOpenWear) {
                    phoneWorkoutRepository.openWearWorkout()
                }
                _workoutState.update {
                    it.copy(
                        startDate = currentDateTime,
                        workoutStarted = true
                    )
                }
                phoneWorkoutRepository.setOngoingWorkoutStarted(this@WorkoutViewModel)
            }
        }
    }

    private suspend fun resumeWorkout() {
        val workoutId = preferences.getCurrentWorkout().first()
        if (workoutId != null) {
            // the id is only set below, together with the start date: requests from the watch wait
            // for it, and must not find a workout that looks like it has not started
            // the record may have been deleted (e.g. restored backup)
            val workout = repository.getWorkoutRecord(
                workoutId
            ).first()
            if (workout == null || workout.isFinished) {
                Log.e("WorkoutViewModel", "Tried to resume workout $workoutId that does not exist or is finished.")
                preferences.setCurrentWorkout(null)
                _effects.trySend(
                    WorkoutEffect.ShowErrorAndBack(
                        WorkoutMessage.NO_WORKOUT_TO_RESUME
                    )
                )
                return
            }
            _workoutState.update {
                it.copy(
                    startDate = workout.startDate,
                    programId = workout.extProgramId,
                    workoutStarted = true,
                    workoutId = workoutId,
                    gymId = workout.extGymId,
                    // the gym was already confirmed when the workout started
                    gymCardDismissed = true
                )
            }
            phoneWorkoutRepository.setOngoingWorkoutStarted(this@WorkoutViewModel)
            val autoOpenWear = workoutState.mapNotNull { it.autoOpenWear }.first()
            if (autoOpenWear) {
                phoneWorkoutRepository.openWearWorkout()
            }
            // set flag to scroll to last exercise completed when records are available
            resumeAndScrollToLatest = true
        } else {
            Log.e(
                "WorkoutViewModel",
                "Tried to resume workout but current workout id is null."
            )
            _effects.trySend(
                WorkoutEffect.ShowErrorAndBack(
                    WorkoutMessage.NO_WORKOUT_TO_RESUME
                )
            )
        }
    }

    private suspend fun inferProgramId(): Long? {
        Log.d("WorkoutViewModel", "Inferring program id")
        val currentPlanId = preferences.getCurrentPlan().first()
        if (currentPlanId == null) {
            Log.e("WorkoutViewModel", "Tried to auto start workout but current plan is null.")
            _effects.trySend(WorkoutEffect.ShowErrorAndBack(WorkoutMessage.NO_PROGRAM_TO_START))
            return null
        }
        val currentPlan = repository.getPlan(currentPlanId).first()
        val programs = repository.getPrograms(currentPlanId).first()
        if (programs.isEmpty()) {
            Log.e("WorkoutViewModel", "Tried to auto start workout but current plan has no programs.")
            _effects.trySend(WorkoutEffect.ShowErrorAndBack(WorkoutMessage.NO_PROGRAM_TO_START))
            return null
        }
        // currentProgram is the position in the plan, not in the (unsorted) list from the db
        val sortedPrograms = programs.sortedBy { it.orderInWorkoutPlan }
        val upcomingProgram = sortedPrograms[min(
            currentPlan?.currentProgram ?: (sortedPrograms.size - 1), sortedPrograms.size-1)]
        Log.d("WorkoutViewModel", "Inferred program id: ${upcomingProgram.programId}")
        return upcomingProgram.programId
    }

    private fun completeSet(
        exercise: WorkoutExercise?,
        exerciseRest: Long,
        restTimestamp: Instant?,
        reps: Int,
        weight: Float,
        tare: Float? = null,
        barbellType: BarbellType? = null,
        trackingResult: Workout.ProtoSetTrackingResult? = null
    ): Job {
        // sets (e.g., from phone and watch) are queued instead of dropped: each completion must
        // read the record written by the previous one
        return viewModelScope.launch {
            completeSetMutex.withLock {
                doCompleteSet(exercise, exerciseRest, restTimestamp, reps, weight, tare, barbellType, trackingResult)
            }
        }
    }

    private suspend fun doCompleteSet(
        exercise: WorkoutExercise?,
        exerciseRest: Long,
        restTimestamp: Instant?,
        reps: Int,
        weight: Float,
        tare: Float?,
        barbellType: BarbellType?,
        trackingResult: Workout.ProtoSetTrackingResult?
    ) {
        _currentExerciseState.update {
            it.copy(
                restTimestamp = restTimestamp ?: Clock.System.now() + exerciseRest.seconds,
                currentExerciseRest = exerciseRest
            )
        }
        if (exercise == null) {
            Log.e("WorkoutViewModel", "Tried to complete a set but something went wrong")
            _effects.trySend(WorkoutEffect.ShowMessage(WorkoutMessage.COMPLETE_SET_ERROR))
            return
        }
        val exerciseIndex = pagesContent.value.exercises.indexOfFirst {
            it.workoutExerciseId == exercise.workoutExerciseId
        }
        var oldTare = tare ?: workoutState.value.tares.getOrNull(exerciseIndex) ?: 0f
        val record = pagesContent.value.ongoingRecords.getOrNull(exerciseIndex)
        // when first set completed, we need to create the record
        // a tare passed explicitly (from the watch) comes with its own barbell type
        val selectedBarbellType = if (tare != null)
            barbellType ?: barbellTypeFromWeight(tare)
        else
            workoutState.value.selectedBarbells.getOrNull(exerciseIndex)
        val barbellTypeResKey = selectedBarbellType?.barbellResKey ?: ""
        if (exercise.equipment == Equipment.BODY_WEIGHT)
            oldTare = preferences.getUserWeight().first()
        if (record == null) {
            repository.addExerciseRecord(
                ExerciseRecord(
                    extWorkoutId = workoutState.value.workoutId,
                    extExerciseId = exercise.extExerciseId,
                    extWorkoutExerciseId = exercise.workoutExerciseId,
                    exerciseInWorkout = exerciseIndex,
                    date = Clock.System.now(),  // FIXME? if completed from watch, this may be a few secs off
                    reps = listOf(reps),
                    weights = listOf(
                        maybeLbToKg(weight, pagesContent.value.imperialSystem)
                    ),
                    variation = exercise.variation,
                    variationResKey = exercise.variationResKey,
                    rest = listOf(exerciseRest.toInt()),
                    tare = oldTare,
                    barbellTypeResKey = barbellTypeResKey,
                    overriddenDurationBased = exercise.overriddenDurationBased,
                    setTypes = exercise.setTypes,
                    trackingResults = listOf(trackingResult?.toTrackingResult())
                )
            )
        } else {
            // update exercise record with new set
            repository.addExerciseRecord(
                ExerciseRecord(
                    recordId = record.recordId,
                    extExerciseId = record.extExerciseId,
                    extWorkoutId = record.extWorkoutId,
                    extWorkoutExerciseId = record.extWorkoutExerciseId,
                    exerciseInWorkout = record.exerciseInWorkout,
                    date = record.date,
                    reps = record.reps.plus(reps),
                    weights = record.weights.plus(
                        maybeLbToKg(weight, pagesContent.value.imperialSystem)
                    ),
                    variation = record.variation,
                    variationResKey = record.variationResKey,
                    record.rest.plus(exerciseRest.toInt()),
                    tare = oldTare,  // allow user to change the initial tare, in case they selected wrong one
                    barbellTypeResKey = barbellTypeResKey,
                    overriddenDurationBased = record.overriddenDurationBased,
                    setTypes = record.setTypes,
                    trackingResults = record.trackingResults.plus(trackingResult?.toTrackingResult())
                )
            )
        }
        // wait for the write to reach pagesContent, otherwise a queued set would read a stale record
        val expectedSets = (record?.reps?.size ?: 0) + 1
        withTimeoutOrNull(2_000L) {
            pagesContent.first { content ->
                val idx = content.exercises.indexOfFirst {
                    it.workoutExerciseId == exercise.workoutExerciseId
                }
                (content.ongoingRecords.getOrNull(idx)?.reps?.size ?: 0) >= expectedSets
            }
        } ?: Log.w("WorkoutViewModel", "Timed out waiting for completed set to be reflected")
    }

    private fun checkWorkoutDataChangesForWear() {
        viewModelScope.launch {
            combine(
                workoutState.map { it.workoutId }.distinctUntilChanged(),
                workoutState.map { it.startDate }.distinctUntilChanged(),
                pagesContent.map { it.exercises }.distinctUntilChanged(),
                pagesContent.map { it.suggestedTares }.distinctUntilChanged(),
                workoutState.map { it.incrementBarbell }.distinctUntilChanged(),
                workoutState.map { it.incrementBodyweight }.distinctUntilChanged(),
                workoutState.map { it.incrementCable }.distinctUntilChanged(),
                workoutState.map { it.incrementDumbbell }.distinctUntilChanged(),
                workoutState.map { it.incrementMachine }.distinctUntilChanged(),
                workoutState.map { it.imperialSystem }.distinctUntilChanged(),
                workoutState.map { it.lastWorkoutIntensity }.distinctUntilChanged(),
                pagesContent.map { it.modificationsSuggestions }.distinctUntilChanged(),
                preferences.getInRestHints().distinctUntilChanged(),
                preferences.getTempoRomTracking().distinctUntilChanged(),
                preferences.getWearKeepScreenOn().distinctUntilChanged(),
                preferences.getSmartRest().distinctUntilChanged(),
                preferences.getSmartRestParams().distinctUntilChanged(),
                // only a developer option, do not record if developer mode was turned off
                combine(
                    preferences.getRecordSensorData(),
                    preferences.getDeveloperMode()
                ) { record, developer -> record && developer }.distinctUntilChanged(),
                pagesContent.map { it.suggestedBarbellTypes }.distinctUntilChanged(),
            ) { values: Array<Any?> ->
                val workoutId = values[0] as Long
                val startDate = values[1] as Instant?
                val exercises = values[2] as List<WorkoutExercise>
                val suggestedTares = values[3] as List<Float>
                val incrementBarbell = values[4] as Float
                val incrementBodyweight = values[5] as Float
                val incrementCable = values[6] as Float
                val incrementDumbbell = values[7] as Float
                val incrementMachine = values[8] as Float
                val imperialSystem = values[9] as Boolean
                val lastWorkoutIntensity = values[10] as Float?
                val suggestedModifications = values[11] as List<ModificationSuggestion?>
                val inRestHintsEnabled = values[12] as Boolean
                val tempoRomTrackingEnabled = values[13] as Boolean
                val keepScreenOn = values[14] as Boolean
                val smartRestEnabled = values[15] as Boolean
                val smartRestParams = values[16] as SmartRestParams
                val recordSensorData = values[17] as Boolean
                val suggestedBarbellTypes = values[18] as List<BarbellType?>

                val startDateTimestamp = startDate.toProtoTimestamp()
                if (workoutFinished) return@combine
                try {
                    phoneWorkoutRepository.wearWorkoutStores()?.static?.urgentUpdateData { _ ->
                        Workout.WorkoutStaticData.newBuilder()
                            .setWorkoutId(workoutId)
                            .setStartDate(startDateTimestamp)
                            .addAllExercises(exercises.map { it.toProto() })
                            .addAllSuggestedTares(suggestedTares)
                            .addAllSuggestedBarbellTypes(suggestedBarbellTypes.map { it?.barbellResKey ?: "" })
                            .setDefaultIncrements(
                                Workout.DefaultIncrements.newBuilder()
                                    .setBarbell(incrementBarbell)
                                    .setBodyweight(incrementBodyweight)
                                    .setCable(incrementCable)
                                    .setDumbbell(incrementDumbbell)
                                    .setMachine(incrementMachine)
                                    .build()
                            )
                            .setImperialSystem(imperialSystem)
                            .setActiveWorkout(true)
                            .setPreviousIntensity(lastWorkoutIntensity ?: -1f)
                            .addAllSuggestedModifications(
                                suggestedModifications.map {
                                    it?.toProto() ?: Workout.ProtoSuggestedModification.newBuilder()
                                        .setHasSuggestion(false)
                                        .build()
                                }
                            )
                            .setSmartFeaturesInRestHints(inRestHintsEnabled)
                            .setSmartFeaturesTempoRomTracking(tempoRomTrackingEnabled)
                            .setKeepScreenOn(keepScreenOn)
                            .setSmartFeaturesSmartRest(smartRestEnabled)
                            .setSmartRestParams(smartRestParams.toProto())
                            .setRecordSensorData(recordSensorData)
                            .build()
                    }
                } catch (e: Exception) {
                    Log.e("WorkoutViewModel", "Failed to sync static data to wear", e)
                }
            }.collect()
        }
        viewModelScope.launch {
            combine(
                pagesContent.map { it.exerciseRepsWeightRows }.distinctUntilChanged(),
                pagesContent.map { it.exerciseSetsDone }.distinctUntilChanged(),
                pagesContent.map { content ->
                    // latest past records of each exercise (records are sorted newest first)
                    content.exerciseRecords.map { it.take(WATCH_HISTORY_SIZE) } to content.imperialSystem
                }.distinctUntilChanged(),
                pagesContent.map { content ->
                    content.ongoingRecords.filterNotNull().sumOf {
                        computeVolume(it.weights, it.reps, it.tare, it.equipment, it.nameResKey).toDouble()
                    }.toFloat()
                }.distinctUntilChanged()
            ) { repsWeightRows, setsDone, (pastRecords, imperialSystem), volume ->
                if (workoutFinished) return@combine
                try {
                    phoneWorkoutRepository.wearWorkoutStores()?.dynamic?.urgentUpdateData { _ ->
                        Workout.WorkoutDynamicData.newBuilder()
                            .addAllSuggestedRepsWeight(
                                repsWeightRows.map { repsWeights ->
                                    Workout.SuggestedRepsWeight.newBuilder()
                                        .addAllReps(repsWeights.map {
                                            it.projectedReps ?: it.reps
                                        })
                                        .addAllWeight(repsWeights.map {
                                            it.projectedWeight ?: it.weight
                                        })
                                        .build()
                                }
                            )
                            .addAllSetsDone(setsDone)
                            .setVolumeKg(volume)
                            .addAllExerciseHistory(
                                pastRecords.map { records ->
                                    Workout.ExerciseHistory.newBuilder()
                                        .addAllExecutions(records.map { record ->
                                            Workout.PreviousPerformance.newBuilder()
                                                .addAllReps(record.reps)
                                                .addAllWeights(record.weights.map {
                                                    maybeKgToLb(it, imperialSystem)
                                                })
                                                .setDateEpochMillis(record.date.toEpochMilliseconds())
                                                .build()
                                        })
                                        .build()
                                }
                            )
                            .build()
                    }
                } catch (e: Exception) {
                    Log.e("WorkoutViewModel", "Failed to sync dynamic data to wear", e)
                }
            }.collect()
        }
        viewModelScope.launch {
            pagesContent.map { it.exercises }.map { it.map{ it.image } }
                // replacing or reordering an exercise is a burst of DB updates (insert, delete,
                // reorder): only send the images once the list settles
                .debounce(IMAGES_SYNC_DEBOUNCE_MS.milliseconds)
                .distinctUntilChanged().collect {
                images ->
                    if (workoutFinished) return@collect
                    try {
                        phoneWorkoutRepository.wearWorkoutStores()?.images?.setBitmaps(
                            withContext(Dispatchers.IO) {
                                images.map { repository.getBitmapFromResId(it) }
                            }
                        )
                    } catch (e: Exception) {
                        Log.e("WorkoutViewModel", "Failed to sync images to wear", e)
                    }
            }
        }
    }

    private suspend fun addSetToExercise(exercise: WorkoutExercise) {
        // copy the last set, fall back to the add-exercise defaults if there is none
        repository.updateWorkoutExerciseSets(
            WorkoutExerciseUpdateSets(
                exercise.workoutExerciseId,
                exercise.reps.plus(exercise.reps.lastOrNull() ?: DEFAULT_NEW_SET_REPS),
                exercise.rest.plus(exercise.rest.lastOrNull() ?: DEFAULT_NEW_SET_REST)
            )
        )
        // legacy exercises without set types are all normal anyway
        exercise.setTypes?.let { setTypes ->
            repository.updateWorkoutExerciseSetTypes(
                workoutExerciseId = exercise.workoutExerciseId,
                setTypes = setTypes.plus(SetType.NORMAL)
            )
        }
    }

    private fun observeSetCompletionsFromWear() {
        viewModelScope.launch {
            for (pending in phoneWorkoutRepository.setCompletions) {
                // timed out: watch was told it failed and will retry it
                if (!pending.tryClaim())
                    continue
                try {
                    handleSetCompletionFromWear(pending.request)
                } finally {
                    pending.markProcessed()
                }
            }
        }
    }

    private suspend fun handleSetCompletionFromWear(setCompletion: Workout.SetCompleted) {
        if (setCompletion.workoutId != workoutState.value.workoutId) {
            Log.e("WorkoutViewModel", "Received set completion from wear for wrong workout")
            return
        }
        if (workoutState.value.startDate == null) {
            // user completed set from watch before starting workout
            startWorkout()
            // StartWorkout is async, need to wait for it to finish
            startWorkoutJob?.join()
        }
        if (setCompletion.reps > 0) {
            val exerciseIndex =
                pagesContent.value.exercises.indexOfFirst { it.workoutExerciseId == setCompletion.exerciseId }
            if (exerciseIndex == -1) {
                Log.e(
                    "WorkoutViewModel",
                    "Tried to complete a set from watch with no current exercise"
                )
                _effects.trySend(
                    WorkoutEffect.ShowMessage(WorkoutMessage.COMPLETE_SET_UNKNOWN_EXERCISE)
                )
                return
            }
            val exercise = pagesContent.value.exercises.getOrNull(exerciseIndex)
            if (exercise == null) {
                // Should never happen, but just in case...
                Log.e(
                    "WorkoutViewModel",
                    "Tried to complete a set from watch with no current exercise set"
                )
                _effects.trySend(
                    WorkoutEffect.ShowMessage(WorkoutMessage.COMPLETE_SET_UNKNOWN_EXERCISE)
                )
                return
            }

            val setsDone = pagesContent.value.exerciseSetsDone.getOrNull(exerciseIndex) ?: 0
            if (setsDone >= exercise.rest.size) {
                // user has done all sets and is adding another one from watch
                addSetToExercise(exercise)
            }


            val nextExercise = pagesContent.value.exercises.getOrNull(
                exerciseIndex + 1
            )
            val prevExercise = pagesContent.value.exercises.getOrNull(
                exerciseIndex - 1
            )
            // if sets done == total sets, scroll to the next unfinished exercise if any
            // (exercises may have been done out of order, e.g. 1 -> 3 -> 2 should go to 4)
            val totalSets = exercise.reps.size
            val nextUnfinishedIndex = if (setsDone == totalSets - 1)
                nextUnfinishedExerciseIndex(exerciseIndex)
            else null
            // check if superset
            val exerciseToScrollTo =
                if (exercise.supersetExercise != null && exercise.supersetExercise == prevExercise?.extProgramExerciseId) {
                    nextUnfinishedIndex ?: (exerciseIndex - 1)
                } else if (exercise.supersetExercise != null && exercise.supersetExercise == nextExercise?.extProgramExerciseId) {
                    exerciseIndex + 1
                } else if (nextUnfinishedIndex != null) {
                    nextUnfinishedIndex
                } else
                    exerciseIndex
            if (exerciseToScrollTo != _currentPage.value) {
                // index of exercise completed from watch is different than exercise currently
                // being shown to user, scroll to that index.
                // Update the page here too: with the phone locked/in background the pager can't
                // animate (no frames), so it wouldn't report the new page and anything derived
                // from it (e.g. the notification image) would keep showing the old exercise
                pageChangeJob?.cancel()
                _currentPage.update { exerciseToScrollTo }
                _effects.trySend(
                    WorkoutEffect.AdvancePage(exerciseToScrollTo)
                )
            }
            // wait for it to be written, the next set from watch needs the updated sets done
            completeSet(
                exercise = exercise,
                exerciseRest = setCompletion.rest,
                restTimestamp = setCompletion.restTimestamp.toInstantOrNull(),
                reps = setCompletion.reps,
                // weight from watch is in lb
                weight = setCompletion.weight,
                tare = if (setCompletion.tare != 0f)
                    maybeLbToKg(setCompletion.tare, pagesContent.value.imperialSystem)
                else null,
                // empty from older watch builds, the type is then inferred from the tare
                barbellType = BarbellType.entries.find {
                    it.barbellResKey == setCompletion.barbellTypeResKey
                },
                trackingResult = if (setCompletion.setTracking.dataAvailable) setCompletion.setTracking else null
            ).join()
        } else {
            Log.d(
                "WorkoutViewModel",
                "Tried to complete a set from watch with no or negative reps"
            )
        }
    }

    private fun observeWorkoutCompletionsFromWear() {
        viewModelScope.launch {
            for (pending in phoneWorkoutRepository.workoutCompletions) {
                val workout = pending.request
                // the request may have been waiting since before this screen was opened
                val workoutId = workoutState.map { it.workoutId }.first { it != 0L }
                if (workout.workoutId != 0L && workout.workoutId != workoutId) {
                    Log.e("WorkoutViewModel", "Received completion from wear for wrong workout")
                    pending.respond(Workout.WorkoutSummary.getDefaultInstance())
                    continue
                }
                if (workoutState.value.startDate == null) {
                    // user completed workout from watch before starting workout, weird but anyway
                    startWorkout()
                    // StartWorkout is async, need to wait for it to finish
                    startWorkoutJob?.join()
                }
                val summary = finishWorkout(
                    intensity = workout.intensity,
                    calories = if (workout.calories != 0f) workout.calories else null,
                    maxHeartRate = if (workout.maxHeartRate != 0) workout.maxHeartRate else null,
                    minHeartRate = if (workout.minHeartRate != 0) workout.minHeartRate else null,
                    avgHeartRate = if (workout.avgHeartRate != 0) workout.avgHeartRate else null,
                    heartRates = if (workout.heartRatesCount > 0) workout.heartRatesList.toList() else null,
                    watchExerciseStartEpochMillis = if (workout.watchExerciseStartEpochMillis != 0L) workout.watchExerciseStartEpochMillis else null
                )
                pending.respond(summary)
            }
        }
    }


    private fun observeAcceptedModificationsFromWear() {
        viewModelScope.launch {
            for (modification in phoneWorkoutRepository.acceptedModifications) {
                acceptModification(modification)
            }
        }
    }

    private fun observeAddSetFromWear() {
        viewModelScope.launch {
            for (request in phoneWorkoutRepository.addSetRequests) {
                val exercise = pagesContent.value.exercises.find {
                    it.workoutExerciseId == request.exerciseId
                }
                if (exercise != null) {
                    addSetToExercise(exercise)
                } else {
                    Log.e("WorkoutViewModel", "Add set from watch: exercise not found (id=${request.exerciseId})")
                }
            }
        }
    }

    private fun observeExtendRestFromWear() {
        viewModelScope.launch {
            for (additionalSeconds in phoneWorkoutRepository.extendRestRequests) {
                val currentRestTimestamp = _currentExerciseState.value.restTimestamp ?: continue
                val newTimestamp = currentRestTimestamp + additionalSeconds.seconds
                val newRestTotal = (_currentExerciseState.value.currentExerciseRest ?: 0L) + additionalSeconds
                _currentExerciseState.update {
                    it.copy(
                        restTimestamp = newTimestamp,
                        currentExerciseRest = newRestTotal
                    )
                }
                try {
                    if (phoneWorkoutRepository.apiIsAvailable()) {
                        phoneToWatchService.setRest(
                            Workout.RestPhone2Watch.newBuilder()
                                .setRest(newRestTotal)
                                .setRestTimestamp(newTimestamp.toProtoTimestamp())
                                .setWorkoutId(workoutState.value.workoutId)
                                .build()
                        )
                    }
                } catch (e: Exception) {
                    Log.e("WorkoutViewModel", "Failed to send extended rest to watch", e)
                }
            }
        }
    }

    /**
     * Replaces reps and weight (kg) of a set already recorded. [exerciseInWorkout] is the index
     * of the exercise, not the current page's: the page may have changed in the meantime.
     * Returns false if the set does not exist.
     */
    private suspend fun editSetRecord(exerciseInWorkout: Int, set: Int, reps: Int, weight: Float): Boolean {
        val record = pagesContent.value.ongoingRecords.getOrNull(exerciseInWorkout)
        if (record == null) {
            Log.e("WorkoutViewModel", "Tried to edit a record that does not exist")
            return false
        }
        val newReps = record.reps.toMutableList()
        val newWeights = record.weights.toMutableList()
        if (set !in newReps.indices || set !in newWeights.indices) {
            Log.e("WorkoutViewModel", "Tried to edit a set that does not exist")
            return false
        }
        newReps[set] = reps
        newWeights[set] = weight
        repository.addExerciseRecord(
            ExerciseRecord(
                recordId = record.recordId,
                extExerciseId = record.extExerciseId,
                extWorkoutId = record.extWorkoutId,
                extWorkoutExerciseId = record.extWorkoutExerciseId,
                exerciseInWorkout = record.exerciseInWorkout,
                date = record.date,
                reps = newReps,
                weights = newWeights,
                variation = record.variation,
                variationResKey = record.variationResKey,
                rest = record.rest,
                tare = record.tare,
                barbellTypeResKey = record.barbellTypeResKey,
                overriddenDurationBased = record.overriddenDurationBased,
                setTypes = record.setTypes,
                trackingResults = record.trackingResults
            )
        )
        return true
    }

    private fun observeEditSetFromWear() {
        viewModelScope.launch {
            for (pending in phoneWorkoutRepository.editSetRequests) {
                val request = pending.request
                val exerciseIndex = pagesContent.value.exercises.indexOfFirst {
                    it.workoutExerciseId == request.exerciseId
                }
                val success = request.workoutId == workoutState.value.workoutId &&
                        exerciseIndex != -1 && request.reps > 0 &&
                        editSetRecord(
                            exerciseInWorkout = exerciseIndex,
                            set = request.setIndex,
                            reps = request.reps,
                            // weight from watch is in the user's unit
                            weight = maybeLbToKg(request.weight, pagesContent.value.imperialSystem)
                        )
                if (!success)
                    Log.e("WorkoutViewModel", "Could not edit set from watch: $request")
                pending.respond(success)
            }
        }
    }

    /**
     * Finishes the workout and returns what was recorded, for the recap on the watch.
     */
    private suspend fun finishWorkout(
        intensity: Float,
        calories: Float? = null,
        maxHeartRate: Int? = null,
        minHeartRate: Int? = null,
        avgHeartRate: Int? = null,
        heartRates: List<Int>? = emptyList(),
        watchExerciseStartEpochMillis: Long? = null
    ): Workout.WorkoutSummary {
        val exercises = repository.getWorkoutExerciseRecordsAndInfo(workoutState.value.workoutId).first().distinct()
        // add all exercises with no records to modifications as skipped
        val skippedExs = pagesContent.value.exercises.filter { original ->
            exercises.find { it.extWorkoutExerciseId == original.workoutExerciseId } == null
        }
        workoutModifications.addAll(
            skippedExs.map {
                WorkoutRecord.WorkoutModification(
                    sourceProgramExerciseId = it.extProgramExerciseId,
                    sourceExerciseId = it.extExerciseId,
                    sourceWorkoutExerciseId = it.workoutExerciseId,
                    targetWorkoutExerciseId = null,
                    targetExerciseId = null,
                    modificationType = WorkoutRecord.ModificationType.EXERCISE_SKIPPED
                )
            }
        )
        val workoutTimeMillis = System.currentTimeMillis() - workoutState.value.startDate!!.toEpochMilliseconds()
        val workoutTimeSeconds = workoutTimeMillis / 1000
        // intensity is 0-100, need to convert within reasonable met values
        val intensityMet = getMetFromIntensity(intensity)

        // Align watch data to phone workout start if the watch started later
        val phoneStartEpochMillis = workoutState.value.startDate!!.toEpochMilliseconds()
        val watchOffsetSeconds = if (watchExerciseStartEpochMillis != null && watchExerciseStartEpochMillis > 0L) {
            (watchExerciseStartEpochMillis - phoneStartEpochMillis) / 1000L
        } else 0L

        // Extrapolate calories for the period before the watch started tracking
        val adjustedCalories = if (calories != null && watchOffsetSeconds > 0L) {
            val watchDurationSeconds = workoutTimeSeconds - watchOffsetSeconds
            if (watchDurationSeconds > 0L) {
                val ratePerSecond = calories / watchDurationSeconds
                calories + ratePerSecond * watchOffsetSeconds
            } else calories
        } else calories

        val volume = exercises.sumOf {
            computeVolume(
                it.weights,
                it.reps,
                it.tare,
                it.equipment,
                it.nameResKey
            ).toDouble()
        }
        repository.completeWorkoutRecord(
            WorkoutRecordFinish(
                workoutId = workoutState.value.workoutId,
                intensity = WorkoutRecord.WorkoutIntensity.NORMAL_INTENSITY, // deprecated
                intensityPercent = intensity,
                durationSeconds = workoutTimeSeconds,
                volume = volume,
                activeTimeSeconds = max(0L, workoutTimeSeconds -
                        exercises.sumOf { it.rest.sum() }),
                calories = adjustedCalories ?: (intensityMet *
                        preferences.getUserWeight().first() *
                        workoutTimeSeconds / 3600),
                workoutModifications = workoutModifications,
                heartRates = heartRates,
                maxHeartRate = maxHeartRate,
                minHeartRate = minHeartRate,
                avgHeartRate = avgHeartRate,
                watchOffsetSeconds = watchOffsetSeconds
            )
        )
        // it is saved: what follows may be slow or interrupted, do not offer to resume it meanwhile
        preferences.setCurrentWorkout(null)
        try {
            repository.computeWorkoutAchievements(
                workoutState.value.workoutId,
                preferences.getCurrentPlan().first()
            )
        } catch (e: Exception) {
            // achievements are a nice-to-have, never prevent the workout from being finished
            Log.e("WorkoutViewModel", "Failed to compute workout achievements", e)
        }
        val achievements = try {
            repository.getWorkoutAchievements(workoutState.value.workoutId).first()
        } catch (e: Exception) {
            Log.e("WorkoutViewModel", "Failed to read workout achievements", e)
            emptyList()
        }
        // the screen may not be left until the phone is unlocked: end the workout right away
        workoutFinished = true
        shutDownOngoingWorkout()
        val summary = Workout.WorkoutSummary.newBuilder()
            .setAvailable(true)
            .setDurationSeconds(workoutTimeSeconds)
            .setSets(exercises.sumOf { it.reps.size })
            .setVolumeKg(volume.toFloat())
            .addAllAchievements(
                // records first, the same order as the recap on the phone
                achievements.sortedByDescending { it.type.isPersonalRecord }.map {
                    Workout.AchievementSummary.newBuilder()
                        .setTitle(repository.getAchievementTitle(it.type))
                        .setSubtitle(it.name ?: "")
                        .setIsPersonalRecord(it.type.isPersonalRecord)
                        .build()
                }
            )
            .build()
        // written in the background (if on-device AI is on), shown in the recap when ready
        onDeviceAi.generateWorkoutSummary(workoutState.value.workoutId)
        val planPrograms = repository.getPlanMapPrograms().first().entries.find {
            it.value.find { it1 -> it1.programId == workoutState.value.programId } != null
        }
        val currentProgram = planPrograms?.value?.find {
            it.programId == workoutState.value.programId
        }
        /*
        scenario: user does not do the upcoming workout, does another one instead
            Now, after he finishes, should the next workout be the old upcoming one
            or the one following the workout the user actually do?

            Currently the latter
         */
        if (planPrograms != null && currentProgram != null) {
            // if starting an unbound workout, these will be null
            repository.updateCurrentPlan(
                WorkoutPlanUpdateProgram(
                    planId = planPrograms.key.planId,
                    currentProgram = (currentProgram.orderInWorkoutPlan + 1) % planPrograms.value.size
                )
            )
        }
        _effects.trySend(WorkoutEffect.ShutDown)
        return summary
    }


    private fun observeUserPreferences() {
        viewModelScope.launch {
            combine(
                preferences.getTheme(),
                preferences.getImperialSystem(),
                preferences.getBodyweightIncrement(),
                preferences.getBarbellIncrement(),
                preferences.getDumbbellIncrement(),
                preferences.getMachineIncrement(),
                preferences.getCableIncrement(),
                preferences.getDontWantNotificationAccess(),
                preferences.getLockHorizontalScroll(),
                preferences.getAutoOpenWear(),
                preferences.getDontWantOngoingWorkoutNotification(),
                preferences.getSuggestRepsWeight(),
                preferences.getSuggestWorkoutModifications(),
                preferences.getWeightRecordDate(),
            ) { values: Array<Any?> ->
                _workoutState.update {
                    it.copy(
                        userTheme = values[0] as Theme,
                        imperialSystem = values[1] as Boolean,
                        defaultIncrements = EquipmentIncrements(
                            bodyweight = values[2] as Float,
                            barbell = values[3] as Float,
                            dumbbell = values[4] as Float,
                            machine = values[5] as Float,
                            cable = values[6] as Float,
                        ),
                        cantRequestNotificationAccess = values[7] as Boolean,
                        lockHorizontalScroll = values[8] as Boolean,
                        autoOpenWear = values[9] as Boolean,
                        cantRequestOngoingWorkoutNotification = values[10] as Boolean,
                        suggestRepsWeight = values[11] as Boolean,
                        suggestWorkoutModifications = values[12] as Boolean,
                        lastBodyweightUpdate = values[13] as Instant
                    )
                }
            }.collect()
        }
    }

    private fun observeGyms() {
        viewModelScope.launch {
            repository.getGyms().collect { gyms ->
                _workoutState.update { state ->
                    // the selected gym may have been deleted in the meantime
                    val gymId = state.gymId?.takeIf { id -> gyms.any { it.gymId == id } }
                    state.copy(gyms = gyms, gymId = gymId)
                }
            }
        }
        viewModelScope.launch {
            workoutState
                .map { state ->
                    state.gyms.find { it.gymId == state.gymId }?.let { EquipmentIncrements.of(it) }
                        ?: state.defaultIncrements
                }
                .distinctUntilChanged()
                .collect { increments ->
                    _workoutState.update {
                        it.copy(
                            incrementBodyweight = increments.bodyweight,
                            incrementBarbell = increments.barbell,
                            incrementDumbbell = increments.dumbbell,
                            incrementMachine = increments.machine,
                            incrementCable = increments.cable,
                        )
                    }
                }
        }
    }

    /** Selects the saved gym the user is at, if location permission was granted. */
    private fun selectNearbyGym(gyms: List<Gym>) {
        if (gyms.none { it.hasLocation } || !gymLocator.hasPermission()) return
        viewModelScope.launch {
            val nearbyGym = gymLocator.findNearbyGym(gyms) ?: return@launch
            // don't override a gym the user picked or confirmed in the meantime
            if (gymPickedByUser || workoutState.value.gymCardDismissed) return@launch
            if (nearbyGym.gymId == workoutState.value.gymId) {
                _workoutState.update { it.copy(gymSelectionReason = GymSelectionReason.NEARBY) }
                return@launch
            }
            _workoutState.update {
                it.copy(gymId = nearbyGym.gymId, gymSelectionReason = GymSelectionReason.NEARBY)
            }
            saveWorkoutGym(nearbyGym.gymId)
        }
    }

    private suspend fun saveWorkoutGym(gymId: Long?) {
        val workoutId = workoutState.mapNotNull { it.workoutId.takeIf { id -> id != 0L } }.first()
        repository.setWorkoutGym(workoutId, gymId)
    }

    private fun startTimer(){
        timerJob?.cancel(CancellationException("Duplicate call"))
        timerJob = flow {
            var counter = 0
            while (true) {
                emit(counter++)
                delay(500)
            }
        }.onEach {
            val startDate = workoutState.value.startDate ?: return@onEach
            val now = Clock.System.now()
            // a single update, as the whole screen observes this state
            _currentExerciseState.update { it.tick(now, startDate) }
        }.launchIn(viewModelScope)
    }

    /** Updates all the timers to [now]. */
    private fun CurrentExerciseState.tick(now: Instant, startDate: Instant): CurrentExerciseState {
        val nowMillis = now.toEpochMilliseconds()
        fun millisUntil(timestamp: Instant) = timestamp.toEpochMilliseconds() - nowMillis

        val restMillis = restTimestamp
            ?.takeIf { currentExercise != null }
            ?.let { max(0L, millisUntil(it)) }
        val ticked = copy(
            workoutTimeFormatted = formatDuration(-millisUntil(startDate) / 1000),
            restTimeSecs = restMillis?.div(1000),
            restProgress = restMillis?.toFloat()?.div(secsToDivisor(currentExerciseRest?.toLong())) ?: 0f
        )
        return when {
            exercisePrepTimestamp != null -> {
                val prepMillis = millisUntil(exercisePrepTimestamp)
                if (prepMillis <= 0L) {
                    // prep finished, start the actual hold timer
                    ticked.copy(
                        exercisePrepTimestamp = null,
                        exercisePrepSecs = null,
                        exerciseTimerTimestamp = now + (exerciseTimerTotalSecs ?: 0L).seconds
                    )
                } else {
                    // ceiling so the countdown reads 3, 2, 1 and never touches 0
                    ticked.copy(exercisePrepSecs = (prepMillis + 999) / 1000)
                }
            }
            exerciseTimerTimestamp != null -> {
                val timerDiffMillis = millisUntil(exerciseTimerTimestamp)
                val timerMillis = max(0L, timerDiffMillis)
                ticked.copy(
                    exerciseTimerSecs = timerMillis / 1000,
                    exerciseTimerProgress = timerMillis.toFloat() / secsToDivisor(exerciseTimerTotalSecs),
                    // once the hold timer reaches 0, keep counting up (stopwatch) instead of stopping
                    exerciseStopwatchSecs = if (timerDiffMillis <= 0L) -timerDiffMillis / 1000 else null
                )
            }
            else -> ticked.copy(
                exercisePrepSecs = null,
                exerciseTimerSecs = null,
                exerciseTimerProgress = 0f,
                exerciseStopwatchSecs = null
            )
        }
    }

    // total duration in millis, never 0 as progress gets divided by it
    private fun secsToDivisor(secs: Long?): Float =
        secs?.times(1000L)?.toFloat()?.takeIf { it != 0f } ?: 1f
}
