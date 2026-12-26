package agdesigns.elevatefitness.presentation.screens.workout

import agdesigns.elevatefitness.shared.PairedPhone
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.WearRepository
import agdesigns.elevatefitness.presentation.screens.common.MediaPlayingState
import agdesigns.elevatefitness.service.WorkoutService
import agdesigns.elevatefitness.service.WorkoutNotificationState
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import agdesigns.elevatefitness.shared.BarbellType
import agdesigns.elevatefitness.shared.Equipment
import agdesigns.elevatefitness.shared.MEDIA_IMAGES_PATH
import agdesigns.elevatefitness.shared.SmartRestParams
import agdesigns.elevatefitness.shared.WORKOUT_IMAGES_PATH
import agdesigns.elevatefitness.shared.barbellIndexFromWeight
import agdesigns.elevatefitness.shared.bitmapFlow
import agdesigns.elevatefitness.shared.getPlates
import agdesigns.elevatefitness.shared.maybeKgToLb
import agdesigns.elevatefitness.shared.grpc.Media
import agdesigns.elevatefitness.shared.grpc.MediaServiceGrpcKt
import agdesigns.elevatefitness.shared.grpc.Workout
import agdesigns.elevatefitness.shared.grpc.WorkoutServiceGrpcKt
import agdesigns.elevatefitness.shared.toProtoTimestamp
import agdesigns.elevatefitness.shared.toZonedDateTime
import agdesigns.elevatefitness.utils.HeartRateRecovery
import agdesigns.elevatefitness.utils.RepAndTempoCounter
import android.os.Build
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.data.ProtoDataStoreHelper.protoFlow
import com.google.android.horologist.data.WearDataLayerRegistry
import com.google.protobuf.Empty
import dagger.hilt.android.lifecycle.HiltViewModel
import io.grpc.StatusException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.CancellationException
import javax.inject.Inject
import kotlin.math.max

data class ExercisesState(
    val workoutId: Long = 0L,
    val startDate: ZonedDateTime? = null,
    val exercises: List<Workout.Exercise> = emptyList(),
    val images: List<Bitmap> = emptyList(),
    val defaultIncrements: Workout.DefaultIncrements = Workout.DefaultIncrements.getDefaultInstance(),
    val exercisesSetsDone: List<Int> = emptyList(),
    val suggestedRepsWeight: List<Workout.SuggestedRepsWeight> = emptyList(),
    // by exercise, its latest executions in past workouts, newest first
    val exerciseHistory: List<Workout.ExerciseHistory> = emptyList(),
    // volume of the sets done so far, from the phone (0 with phone apps that do not send it)
    val volumeKg: Float = 0f,
    val suggestedTare: List<Float> = emptyList(),
    val suggestedBarbellTypes: List<String> = emptyList(),
    val imperialSystem: Boolean = false,
    val activeWorkout: Boolean = true,
    val lastIntensity: Float? = null,
    val suggestedModifications: List<Workout.ProtoSuggestedModification?> = emptyList(),
    val inRestHintsEnabled: Boolean = true,
    val tempoRomTrackingEnabled: Boolean = false,
    val keepScreenOn: Boolean = false,
    val smartRestEnabled: Boolean = false,
    val recordSensorData: Boolean = false,
    val heartRateRecovery: HeartRateRecovery = HeartRateRecovery(),
)

data class InRestHint(
    @param:StringRes val titleResId: Int,
    @param:StringRes val descResId: Int = 0,
    val descVarArgs: List<Any>,
    // when set, used instead of descResId, with the first of descVarArgs as quantity
    @param:PluralsRes val descPluralsResId: Int? = null
)

// smart rest: heart rate recovery of the last completed set, see HeartRateRecovery
data class RecoveryState(
    // second on the heartRateBySecond timeline at which the rest started
    val startSecs: Long,
    val baseline: Int,
    val peak: Int? = null,
    // second on the heartRateBySecond timeline of the latest new peak
    val peakSecs: Long? = null,
    val target: Int? = null,
    val smoothedHeartRate: Int? = null,
    val recovered: Boolean = false,
    // last second of the heart rate timeline already scanned for recovery; heart rates can arrive
    // in delayed batches (e.g., screen off), so every second is evaluated, not just the latest one
    val evaluatedSecs: Long? = null,
    // second on the heartRateBySecond timeline at which the rest ended, null while resting
    val endSecs: Long? = null,
    // rest is over but heart rate is not recovered yet
    val showWarning: Boolean = false,
) {
    val progress: Float?
        get() = if (peak != null && target != null && smoothedHeartRate != null)
            HeartRateRecovery.progress(peak, target, smoothedHeartRate)
        else null
}

/** The latest set completed from the watch, which can still be corrected during the rest. */
data class LastSentSet(
    val exerciseIndex: Int,
    val workoutExerciseId: Long,
    val setIndex: Int,
    val reps: Int,
    // in the user's unit, without tare
    val weight: Float,
    val isDurationBased: Boolean,
    // the phone recorded it: it can only be edited then
    val confirmed: Boolean = false,
)

/**
 * Shown once the workout is ended from the watch. Watch metrics are known right away, what the
 * phone recorded (volume, records) arrives with [summary].
 */
data class WorkoutRecap(
    val workoutId: Long,
    val durationSecs: Long?,
    val calories: Double?,
    val averageHeartRate: Int?,
    val maxHeartRate: Int?,
    // one value per second
    val heartRates: List<Int>,
    // as known by the watch, used until the phone answers
    val setsDone: Int,
    val exercisesDone: Int,
    val imperialSystem: Boolean,
    // as last synced from the phone, replaced by the saved workout's when the phone answers
    val volumeKg: Float,
    // null while waiting for the phone
    val summary: Workout.WorkoutSummary? = null,
) {
    val waitingForPhone: Boolean get() = summary == null
    val phoneSummary: Workout.WorkoutSummary? get() = summary?.takeIf { it.available }
}

data class WorkoutState(
    val currentExerciseIndex: Int = 0,
    // index of the exercise whose set was just completed from watch; currentExerciseIndex
    // is advanced as soon as a set is completed, so it may point to the next exercise already
    val lastCompletedExerciseIndex: Int? = null,
    val currentWeight: Float = 0f,
    val currentExercise: Workout.Exercise? = null,
    val restTimestamp: ZonedDateTime? = null,
    val currentExerciseRest: Long? = null,
    val ongoingRestSecs: Long? = null,
    val ongoingRestProgression: Float? = null,
    // 3, 2, 1 countdown for timer for "hold" exercises e.g., plank
    val exercisePrepTimestamp: ZonedDateTime? = null,
    val ongoingExercisePrepSecs: Long? = null,
    val exerciseTimerTimestamp: ZonedDateTime? = null,
    val exerciseTimerTotalSecs: Long? = null,
    val ongoingExerciseTimerSecs: Long? = null,
    val ongoingExerciseTimerProgression: Float? = null,
    val ongoingExerciseStopwatchSecs: Long? = null, // seconds counted up once the hold timer reaches 0, in case user wants to hold longer
    val currentReps: Int = 0,
    val tareBarbell: Float = 0f,
    val tareIndex: Int = 0,
    // true when user completed a set from watch but has not yet set reps and weight values
    val settingSetValues: Boolean = false,
    // true when user navigated to SelectValuesScreen and completed (instead of going back)
    val successfullySetValues: Boolean = false,
    // hints to show to the user when they are in rest e.g., move to X exercise, change weight, etc.
    val inRestHints: List<InRestHint> = emptyList(),
    val showHintDialog: Boolean = false,
    val nextSetExerciseName: String = "",
    val isLastSet: Boolean = false,
    val totalCalories: Double? = null,
    val currentHeartRate: Int? = null,
    val maxHeartRate: Int? = null,
    val averageHeartRate: Int? = null,
    val minHeartRate: Int? = null,
    val heartRateBySecond: Map<Long, Int> = emptyMap(),
    val workoutTime: String? = null,
    val modificationIsDismissed: Map<Workout.ProtoSuggestedModification, Boolean> = emptyMap(),
    val showOtherAppExerciseDialog: Boolean = false,
    val autoRepsCount: Int? = null, // null if not available
    val needsCalibration: Boolean = false,
    val calibrationInProgress: Boolean = false,
    val calibrationProgress: Float = 0f,
    val calibrationComplete: Boolean = false,
    val calibrationStarted: ZonedDateTime? = null,
    val lastSetResult: RepAndTempoCounter.SetResult? = null,
    // metrics from watch (e.g., calories and HR) will arrive with an offset from start of workout, record that offset to align metrics with exercises and sets
    val exerciseStartEpochMillis: Long? = null,
    val firstHRTimeSinceBootSecs: Long? = null,
    // latest second with a heart rate sample in heartRateBySecond
    val lastHeartRateSecs: Long? = null,
    // non-null while tracking heart rate recovery between sets
    val recovery: RecoveryState? = null,
    val lastSentSet: LastSentSet? = null,
    // non-null once the workout has been ended from the watch
    val recap: WorkoutRecap? = null,
)

sealed class WorkoutEvent {
    data object ResetRest: WorkoutEvent()
    data class ChangeReps(val change: Int): WorkoutEvent()
    data class ChangeWeight(val change: Int): WorkoutEvent()
    data class FineGrainedChangeWeight(val change: Int): WorkoutEvent()
    data object CompleteSet: WorkoutEvent()
    data object StopActivity: WorkoutEvent()
    data class EndWorkout(val workoutIntensity: Float): WorkoutEvent()
    data class ChangeTare(val change: Int): WorkoutEvent()
    data object StartRest: WorkoutEvent()
    data object StartExerciseTimer: WorkoutEvent()
    data object StopExerciseTimer: WorkoutEvent()
    data object NextExercise: WorkoutEvent()
    data object PreviousExercise: WorkoutEvent()
    data class GoToExercise(val index: Int): WorkoutEvent()
    // weight in the user's unit, without tare
    data class EditLastSet(val reps: Int, val weight: Float): WorkoutEvent()
    data object RetrySendSetCompleted: WorkoutEvent()

    data object PlayPauseMedia: WorkoutEvent()
    data object NextMedia: WorkoutEvent()
    data object PreviousMedia: WorkoutEvent()
    data object RaiseVolume: WorkoutEvent()
    data object LowerVolume: WorkoutEvent()

    data object DismissHint: WorkoutEvent()
    data object CancelSetValues: WorkoutEvent()
    data object ConfirmKillOtherApp: WorkoutEvent()
    data object DismissOtherAppDialog: WorkoutEvent()

    data class AcceptModification(val index: Int): WorkoutEvent()
    data class DismissModification(val index: Int): WorkoutEvent()

    data object AddSetToCurrentExercise: WorkoutEvent()
    data class ExtendRest(val additionalSeconds: Long = 5L): WorkoutEvent()
    data object StartCalibration: WorkoutEvent()
    data object DismissCalibration: WorkoutEvent()
    data object DismissRecoveryWarning: WorkoutEvent()
}

// effects that should be propagated to the UI
sealed class WorkoutEffect {
    data object RetriableError: WorkoutEffect()
    data object NonRetriableError: WorkoutEffect()
    data object NavigateToSelectValues: WorkoutEffect()
    data object HeartRateRecovered: WorkoutEffect()
    data object LastSetEdited: WorkoutEffect()
}

/**
 * A set needs at least one rep (or second, for duration-based exercises), as the phone discards
 * the others. Negative weights are allowed, as on the phone (e.g. assisted bodyweight exercises).
 */
fun isValidSet(reps: Int, weight: Float): Boolean = reps > 0 && weight.isFinite()

@OptIn(ExperimentalHorologistApi::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class WorkoutViewModel
@Inject constructor(
    private val repository: WearRepository,
    private val registry: WearDataLayerRegistry,
    private val workoutService: WorkoutServiceGrpcKt.WorkoutServiceCoroutineStub,
    private val mediaService: MediaServiceGrpcKt.MediaServiceCoroutineStub
): ViewModel() {
    private var retryJob: Job? = null
    private var calibrationDismissedThisSession = false
    val exercisesState = combine(
        registry.protoFlow<Workout.WorkoutStaticData>(PairedPhone).distinctUntilChanged(),
        registry.protoFlow<Workout.WorkoutDynamicData>(PairedPhone).distinctUntilChanged(),
        registry.bitmapFlow(PairedPhone, WORKOUT_IMAGES_PATH).distinctUntilChanged()
    ) { staticData, dynamicData, images ->
        val startDate = staticData.startDate.toZonedDateTime()
        ExercisesState(
            workoutId = staticData.workoutId,
            startDate = startDate,
            exercises = staticData.exercisesList,
            images = images,
            defaultIncrements = staticData.defaultIncrements,
            exercisesSetsDone = dynamicData.setsDoneList,
            suggestedRepsWeight = dynamicData.suggestedRepsWeightList,
            exerciseHistory = dynamicData.exerciseHistoryList,
            volumeKg = dynamicData.volumeKg,
            imperialSystem = staticData.imperialSystem,
            activeWorkout = staticData.activeWorkout,
            suggestedTare = staticData.suggestedTaresList,
            suggestedBarbellTypes = staticData.suggestedBarbellTypesList,
            lastIntensity = if (staticData.previousIntensity == -1f) null else staticData.previousIntensity / 100f,
            suggestedModifications = staticData.suggestedModificationsList.map { if (!it.hasSuggestion) null else it },
            inRestHintsEnabled = staticData.smartFeaturesInRestHints,
            tempoRomTrackingEnabled = staticData.smartFeaturesTempoRomTracking,
            keepScreenOn = staticData.keepScreenOn,
            smartRestEnabled = staticData.smartFeaturesSmartRest,
            recordSensorData = staticData.recordSensorData,
            // older phone apps do not send the params, fall back to defaults
            heartRateRecovery = HeartRateRecovery(
                if (staticData.hasSmartRestParams())
                    SmartRestParams.fromProto(staticData.smartRestParams)
                else
                    SmartRestParams()
            ),
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
    ExercisesState()
    )

    private val _state = MutableStateFlow(WorkoutState())
    val state: StateFlow<WorkoutState> = _state.asStateFlow()

    // This should always be empty unless there is an error communicating with the phone
    private val setCompletedQueue = mutableListOf<Workout.SetCompleted>()
    // request of state.lastSentSet, to know when the phone has recorded it
    private var lastSentSetRequest: Workout.SetCompleted? = null

    // effects to happen in the UI
    private val _effects = Channel<WorkoutEffect>(capacity = Channel.BUFFERED)

    val effects: Flow<WorkoutEffect> = _effects.receiveAsFlow()

    val mediaState: StateFlow<MediaPlayingState> = combine(
        registry.protoFlow<Media.MediaPlaying>(PairedPhone).distinctUntilChanged(),
        registry.bitmapFlow(PairedPhone, MEDIA_IMAGES_PATH).distinctUntilChanged()
    ) { media, image ->
        MediaPlayingState(
            isPlaying = media.isPlaying,
            title = media.title.ifEmpty { null },
            artist = media.artist.ifEmpty { null },
            artwork = image.getOrNull(0)
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
    MediaPlayingState()
    )
    private var timerJob: Job? = null
    // the workout that state refers to, 0 until known
    private var stateWorkoutId = 0L

    /**
     * This view model belongs to the activity, which should be closed after a workout. It may
     * still be around when the next one starts (e.g., started right after the previous one was
     * left, or while showing a recap): then start from scratch.
     */
    private suspend fun onActiveWorkout(workoutId: Long) {
        if (workoutId == 0L || workoutId == stateWorkoutId) return
        val isNewWorkout = stateWorkoutId != 0L
        stateWorkoutId = workoutId
        if (!isNewWorkout) return
        Log.w("WorkoutViewModel", "Workout $workoutId started while still on another one")
        val hadEnded = _state.value.recap != null
        setCompletedQueue.clear()
        lastSentSetRequest = null
        repository.cancelRestAlarm()
        repository.cancelHintAlarm()
        repository.cancelExerciseTimerAlarm()
        _state.update {
            // keep what is not about the workout, it is only set when it changes
            WorkoutState(
                needsCalibration = it.needsCalibration,
                showOtherAppExerciseDialog = it.showOtherAppExerciseDialog,
                autoRepsCount = it.autoRepsCount,
            )
        }
        // otherwise the tracking of the previous workout was never stopped
        if (hadEnded) repository.startWorkout()
    }

    /** Suspends until [workoutId] is the ongoing workout. Older phone apps do not send it (0). */
    private suspend fun awaitWorkout(workoutId: Long) {
        if (workoutId == 0L) return
        exercisesState.first { it.activeWorkout && it.workoutId == workoutId }
        // make sure a reset for the new workout comes before the request, not after
        onActiveWorkout(workoutId)
    }

    init {
        viewModelScope.launch {
            repository.repCountFlow.collect { count ->
                _state.update { it.copy(autoRepsCount = count) }
            }
        }
        viewModelScope.launch {
            repository.startWorkout()
        }
        viewModelScope.launch {
            exercisesState.map { it.workoutId to it.activeWorkout }.distinctUntilChanged()
                .collect { (workoutId, active) -> if (active) onActiveWorkout(workoutId) }
        }
        viewModelScope.launch {
            // feed the ongoing workout notification. Only changes on set completion, exercise
            // change, and rest start/end (the rest countdown is done by the notification itself)
            combine(exercisesState, _state) { exercises, state ->
                val resting = (state.ongoingRestSecs ?: 0L) > 0L
                WorkoutNotificationState(
                    exerciseName = exercises.exercises
                        .getOrNull(state.currentExerciseIndex)?.name?.ifEmpty { null },
                    setsPerExercise = exercises.exercises.map { it.repsCount },
                    setsDonePerExercise = exercises.exercisesSetsDone,
                    restEndMillis = if (resting)
                        state.restTimestamp?.toInstant()?.toEpochMilli()
                    else null,
                )
            }.distinctUntilChanged().collect {
                repository.workoutNotificationState.value = it
            }
        }
        viewModelScope.launch {
            observeUpdateRepsWeightExercises()
        }
        viewModelScope.launch {
            // listen for scroll to exercise requests from phone
            // latest: a request for a workout that is over waits forever, until a newer one arrives
            repository.scrollToExerciseChannel.receiveAsFlow().collectLatest { event ->
                awaitWorkout(event.workoutId)
                _state.update {
                    it.copy(
                        currentExerciseIndex = event.exerciseIndex,
                        lastCompletedExerciseIndex = null
                    )
                }
            }
        }
        viewModelScope.launch {
            // listen for set rest requests from phone
            repository.setRestChannel.receiveAsFlow().collectLatest { event ->
                awaitWorkout(event.workoutId)
                repository.markSensorRecording(
                    "phone_set_rest",
                    JSONObject().put("rest_secs", event.rest)
                )
                // TODO: superset case
                repository.stopSetTracking()
                _state.update {
                    // the phone also echoes rest extensions, keep tracking the ongoing rest then
                    val isOngoingRest = it.recovery != null && !it.recovery.showWarning &&
                        (it.ongoingRestSecs ?: 0L) > 0L
                    (if (isOngoingRest) it else startRecoveryTracking(it, event.rest)).copy(
                        // an echo of a set from the watch keeps it editable, a set from the phone does not
                        lastSentSet = if (isOngoingRest) it.lastSentSet else null,
                        currentExerciseRest = event.rest,
                        restTimestamp = event.restTimestamp.toZonedDateTime(),
                        successfullySetValues = true
                    )
                }
                val restFromNow = event.restTimestamp.toZonedDateTime()?.let {
                    it.toInstant().toEpochMilli() - ZonedDateTime.now().toInstant().toEpochMilli()
                }?.div(1000L)
                val restForVibration = (restFromNow ?: event.rest) - 2
                repository.scheduleRestAlarm(restForVibration * 1000L)
            }
        }
        viewModelScope.launch {
            observeChangesForInRestHints()
        }
        viewModelScope.launch {
            repository.hintAlarmFiredFlow.collect {
                if (
                    _state.value.inRestHints.isNotEmpty() &&
                    _state.value.ongoingRestSecs?.let { it > 0L } == true
                ) {
                    _state.update {
                        it.copy(showHintDialog = true)
                    }
                }
            }
        }
        viewModelScope.launch {
            // FIXME: do not user service directly
            repository.service
                .flatMapLatest {
                    it?.exerciseMetricsFlow() ?: flowOf(null)
                }
                .filterNotNull()
                .collect {
                    _state.update { state ->
                        val secondsToHR = state.heartRateBySecond.toMutableMap()
                        val firstHeartRateTime = it.heartRates.firstOrNull()?.first?.toMillis()
                        val estimatedWorkoutStartEpochTime = state.exerciseStartEpochMillis ?:
                            // this is the first emission, get the time of the first heart rate data
                            // point and use that as the start time of the workout to align future metrics with exercises and sets
                            if (firstHeartRateTime != null) {
                                val currentTimeSinceBoot = SystemClock.elapsedRealtime()
                                val currentEpochTime = System.currentTimeMillis()
                                currentEpochTime - currentTimeSinceBoot + firstHeartRateTime
                            } else null
                        val firstHRTimeSinceBoot = state.firstHRTimeSinceBootSecs ?: firstHeartRateTime?.div(1000L)

                        var lastHeartRateSecs = state.lastHeartRateSecs
                        it.heartRates.forEach {
                            // this is time since boot
                            val timeInSeconds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                it.first.toSeconds()
                            } else {
                                it.first.toMillis() / 1000L
                            }
                            val secs = timeInSeconds-(firstHRTimeSinceBoot ?: 0L)
                            secondsToHR[secs] = it.second.toInt()
                            lastHeartRateSecs = max(lastHeartRateSecs ?: secs, secs)
                        }
                        state.copy(
                            totalCalories = it.totalCalories ?: state.totalCalories,
                            currentHeartRate = it.heartRates
                                .getOrNull(it.heartRates.size-1)?.second?.toInt()
                                ?: state.currentHeartRate,
                            maxHeartRate = it.maxHeartRate?.toInt() ?: state.maxHeartRate,
                            averageHeartRate = it.averageHeartRate?.toInt() ?: state.averageHeartRate,
                            minHeartRate = it.minHeartRate?.toInt() ?: state.minHeartRate,
                            heartRateBySecond = secondsToHR.toMap(),
                            exerciseStartEpochMillis = estimatedWorkoutStartEpochTime,
                            firstHRTimeSinceBootSecs = firstHRTimeSinceBoot,
                            lastHeartRateSecs = lastHeartRateSecs,
                        ).let { updated -> updateRecovery(updated) }
                    }
                    val wasShowingWarning = _state.value.recovery?.showWarning == true
                    _state.update { resolveRecovery(it) }
                    if (wasShowingWarning && _state.value.recovery == null) {
                        // heart rate recovered while the warning was shown
                        _effects.trySend(WorkoutEffect.HeartRateRecovered)
                    }
                }
        }
        viewModelScope.launch {
            // FIXME: do not use service directly
            repository.service
                .flatMapLatest { it?.otherAppInProgress ?: flowOf(false) }
                .collect { inProgress ->
                    _state.update { it.copy(showOtherAppExerciseDialog = inProgress) }
                }
        }
        viewModelScope.launch {
            exercisesState.map { it.recordSensorData }.distinctUntilChanged().collect {
                repository.setSensorRecording(it)
            }
        }
        viewModelScope.launch {
            state.map { it.currentExerciseIndex }.distinctUntilChanged().collect {
                repository.markSensorRecording("exercise_index", JSONObject().put("index", it))
            }
        }
        viewModelScope.launch {
            exercisesState.map { it.tempoRomTrackingEnabled }.distinctUntilChanged().collect {
                repository.tempoRomTrackingEnabled = it
                if (it) {
                    repository.startSetTracking()
                }
            }
        }
        viewModelScope.launch {
            combine(
                exercisesState.map { it.exercises }.distinctUntilChanged(),
                state.map { it.currentExerciseIndex }.distinctUntilChanged(),
                exercisesState.map { it.tempoRomTrackingEnabled }.distinctUntilChanged(),
                repository.calibrationDataStore.isCalibrated.distinctUntilChanged()
            ) { exercises, index, tempoEnabled, calibrated ->
                Pair(exercises.getOrNull(index), tempoEnabled && calibrated)
            }
            .distinctUntilChanged()
            .collect { (exercise, canTrack) ->
                if (exercise != null && canTrack) {
                    repository.initSetTracking(
                        exercise.exerciseId,
                        exercise.wearRepTrackable,
                        exercise.firstPhase
                    )
                }
            }
        }
        viewModelScope.launch {
            combine(
                exercisesState.map { it.tempoRomTrackingEnabled }.distinctUntilChanged(),
                repository.calibrationDataStore.isCalibrated.distinctUntilChanged(),
            ) { enabled, calibrated -> enabled && !calibrated }
            .collect { needed ->
                if (needed && !calibrationDismissedThisSession) {
                    _state.update { it.copy(needsCalibration = true) }
                }
            }
        }
        repository.getHealthData = {
            Workout.CompleteWorkout.newBuilder()
                .setIntensity(0f)
                .setAvgHeartRate(state.value.averageHeartRate ?: 0)
                .setMaxHeartRate(state.value.maxHeartRate ?: 0)
                .setMinHeartRate(state.value.minHeartRate ?: 0)
                .setCalories(state.value.totalCalories?.toFloat() ?: 0f)
                .addAllHeartRates(
                    state.value.heartRateBySecond.toList().sortedBy {
                        it.first
                    }.interpolateMissingValues().map { it.second }
                )
                .setWatchExerciseStartEpochMillis(
                    state.value.exerciseStartEpochMillis ?: 0L
                )
                .build()
        }
        startTimer()
    }

    override fun onCleared() {
        Log.d("WorkoutViewModel", "onCleared")
        repository.cancelRestAlarm()
        repository.cancelHintAlarm()
        repository.cancelExerciseTimerAlarm()
        repository.stopWorkout()
        super.onCleared()
    }

    fun onEvent(event: WorkoutEvent){
        // every UI interaction can help segmenting the recorded sensor data
        repository.markSensorRecording("ui_event", JSONObject().put("event", event.toString()))
        when (event) {
            is WorkoutEvent.ResetRest -> {
                repository.cancelRestAlarm()
                repository.cancelHintAlarm()
                if (exercisesState.value.tempoRomTrackingEnabled) {
                    repository.startSetTracking()
                }

                viewModelScope.launch {
                    // rest was skipped on purpose, do not warn about recovery
                    _state.update { it.copy(restTimestamp = ZonedDateTime.now(), recovery = null) }
                }
            }
            is WorkoutEvent.ChangeReps -> {
                _state.update { it.copy(currentReps = (it.currentReps + event.change).coerceAtLeast(0)) }
            }
            is WorkoutEvent.CancelSetValues -> {
                _state.update {
                    it.copy(
                        settingSetValues = false,
                        successfullySetValues = false,
                        restTimestamp = null,
                        currentExerciseRest = null,
                        recovery = null,
                    )
                }

                if (exercisesState.value.tempoRomTrackingEnabled) {
                    repository.startSetTracking()
                }
                repository.cancelRestAlarm()
                repository.cancelHintAlarm()
            }
            is WorkoutEvent.ChangeWeight -> {
                val deincrement = weightIncrement(state.value.currentExerciseIndex) * event.change.toFloat()
                _state.update { it.copy(currentWeight = it.currentWeight + deincrement) }
            }
            is WorkoutEvent.FineGrainedChangeWeight -> {
                val deincrement = event.change.toFloat() * 0.5f
                _state.update { it.copy(currentWeight = it.currentWeight + deincrement) }
            }
            is WorkoutEvent.CompleteSet -> {
                // the UI does not allow these, but never record (or crash on) an invalid set:
                // the phone discards sets without reps, which would leave the watch out of sync
                if (!isValidSet(state.value.currentReps, state.value.currentWeight)) {
                    Log.w(
                        "WorkoutViewModel",
                        "Ignoring set with invalid values: reps=${state.value.currentReps}, weight=${state.value.currentWeight}"
                    )
                    return
                }
                val completedExerciseIndex = state.value.currentExerciseIndex
                val currentExercise = exercisesState.value.exercises.getOrNull(
                    completedExerciseIndex
                ) ?: return
                val setTrackingResults = repository.setTrackingTruthAndGetResults(
                    exerciseId = currentExercise.exerciseId,
                    groundTruthReps = state.value.currentReps
                )
                _state.update { it.copy(lastSetResult = setTrackingResults) }
                val completedSetIndex = exercisesState.value.exercisesSetsDone
                    .getOrNull(completedExerciseIndex) ?: -1
                val protoTrackingResults = setTrackingResults?.toProto() ?: RepAndTempoCounter.SetResult.protoNoResult

                val exerciseFinished =
                    (exercisesState.value.exercisesSetsDone.getOrNull(
                        state.value.currentExerciseIndex
                    )?.plus(1) ?: 0) == currentExercise.restCount
                // exercises may be done out of order (e.g. 1 -> 3 -> 2 should go to 4):
                // advance to the next exercise that still has sets left
                val nextUnfinishedIndex = if (exerciseFinished)
                    nextUnfinishedExerciseIndex(state.value.currentExerciseIndex)
                else null
                // if part of superset with exercise before, go back
                // if part of superset with exercise after, go forward
                val prevExercise = exercisesState.value.exercises.getOrNull(
                    state.value.currentExerciseIndex - 1
                )
                val nextExercise = exercisesState.value.exercises.getOrNull(
                    state.value.currentExerciseIndex + 1
                )
                val nextSupersetIndex = if (currentExercise.supersetExercise != 0L && currentExercise.supersetExercise == nextExercise?.programExerciseId)
                    state.value.currentExerciseIndex + 1
                else if (currentExercise.supersetExercise != 0L && currentExercise.supersetExercise == prevExercise?.programExerciseId) {
                    nextUnfinishedIndex ?: (state.value.currentExerciseIndex - 1)
                } else null
                if (nextSupersetIndex == null) {
                    if (nextUnfinishedIndex != null) {
                        _state.update {
                            it.copy(
                                currentExerciseIndex = nextUnfinishedIndex
                            )
                        }
                    }
                } else {
                    _state.update {
                        it.copy(
                            currentExerciseIndex = nextSupersetIndex
                        )
                    }
                }
                val equipment = Equipment.fromResKey(currentExercise.equipment)
                val barbellType = if (equipment == Equipment.BARBELL)
                    BarbellType.entries[state.value.tareIndex]
                else null
                val tare = if (barbellType == BarbellType.OTHER)
                    state.value.tareBarbell
                else
                    barbellType?.weight[exercisesState.value.imperialSystem] ?: 0f
                repository.cutSensorRecording(
                    sensorRecordingSetInfo(currentExercise, completedSetIndex, tare, setTrackingResults)
                )
                val protoTimestamp = state.value.restTimestamp.toProtoTimestamp()
                val queuedSetCompleted = Workout.SetCompleted.newBuilder()
                    .setWorkoutId(exercisesState.value.workoutId)
                    .setExerciseId(currentExercise.workoutExerciseId)
                    .setReps(state.value.currentReps)
                    .setWeight(state.value.currentWeight)
                    .setTare(tare)
                    .setBarbellTypeResKey(barbellType?.barbellResKey ?: "")
                    .setRest(state.value.currentExerciseRest ?: 0L)
                    .setRestTimestamp(protoTimestamp)
                    .setSetTracking(protoTrackingResults)
                    .build()
                setCompletedQueue.add(queuedSetCompleted)
                lastSentSetRequest = if (completedSetIndex >= 0) queuedSetCompleted else null
                _state.update {
                    it.copy(
                        settingSetValues = false,
                        successfullySetValues = true,
                        lastCompletedExerciseIndex = completedExerciseIndex,
                        lastSentSet = if (completedSetIndex >= 0) LastSentSet(
                            exerciseIndex = completedExerciseIndex,
                            workoutExerciseId = currentExercise.workoutExerciseId,
                            setIndex = completedSetIndex,
                            reps = queuedSetCompleted.reps,
                            weight = queuedSetCompleted.weight,
                            isDurationBased = currentExercise.isDurationBased,
                        ) else null
                    )
                }
                viewModelScope.launch {
                    try {
                        val result = workoutService.setCompleted(
                            queuedSetCompleted
                        )
                        if (!result.success) {
                            // Note, this should never happen because
                            Log.e(
                                "WorkoutViewModel",
                                "Error completing set with message: ${result.message}"
                            )
                            _effects.trySend(WorkoutEffect.RetriableError)
                            return@launch
                        }
                        setCompletedQueue.remove(queuedSetCompleted)
                        markSetConfirmed(queuedSetCompleted)
                    } catch (e: StatusException) {
                        Log.e(
                            "WorkoutViewModel",
                            "Error completing set with error: ${e.message}"
                        )
                        _effects.trySend(WorkoutEffect.RetriableError)
                    }
                }
            }
            is WorkoutEvent.ChangeTare -> {
                val totalItems = BarbellType.entries.size
                _state.update {
                    it.copy(
                        tareIndex = (it.tareIndex + event.change + totalItems) % totalItems
                    )
                }
            }
            is WorkoutEvent.StopActivity -> {
                viewModelScope.launch {
                    repository.stopWorkout()
                }
            }
            is WorkoutEvent.EndWorkout -> {
                if (state.value.recap != null) return
                val heartRates = state.value.heartRateBySecond.toList().sortedBy {
                    it.first
                }.interpolateMissingValues().map { it.second }
                Log.d("WorkoutViewModel", "Recap: ${heartRates.size} heart rate seconds " +
                        "(${state.value.heartRateBySecond.size} samples)")
                val startDate = exercisesState.value.startDate
                val endedWorkoutId = exercisesState.value.workoutId
                _state.update {
                    it.copy(
                        recap = WorkoutRecap(
                            workoutId = endedWorkoutId,
                            durationSecs = startDate?.let { start ->
                                max(0L, (System.currentTimeMillis() - start.toInstant().toEpochMilli()) / 1000L)
                            },
                            calories = it.totalCalories,
                            averageHeartRate = it.averageHeartRate,
                            maxHeartRate = it.maxHeartRate,
                            heartRates = heartRates,
                            setsDone = exercisesState.value.exercisesSetsDone.sum(),
                            exercisesDone = exercisesState.value.exercisesSetsDone.count { sets -> sets > 0 },
                            imperialSystem = exercisesState.value.imperialSystem,
                            volumeKg = exercisesState.value.volumeKg,
                        )
                    )
                }
                viewModelScope.launch {
                    // an unreachable phone only fails the call after about a minute
                    val summary = try {
                        withTimeoutOrNull(COMPLETE_WORKOUT_TIMEOUT_MILLIS) { workoutService.completeWorkout(
                            Workout.CompleteWorkout.newBuilder()
                                .setWorkoutId(endedWorkoutId)
                                .setIntensity(event.workoutIntensity * 100f) // phone expects values 0-100
                                .setAvgHeartRate(state.value.averageHeartRate ?: 0)
                                .setMaxHeartRate(state.value.maxHeartRate ?: 0)
                                .setMinHeartRate(state.value.minHeartRate ?: 0)
                                .setCalories(state.value.totalCalories?.toFloat() ?: 0f)
                                .addAllHeartRates(heartRates)
                                .setWatchExerciseStartEpochMillis(
                                    state.value.exerciseStartEpochMillis ?: 0L
                                )
                                .build()
                        ) }
                    } catch (e: StatusException) {
                        Log.e(
                            "WorkoutViewModel",
                            "Error completing workout with error: ${e.message}"
                        )
                        null
                    } ?: Workout.WorkoutSummary.getDefaultInstance()
                    _state.update { it.copy(recap = it.recap?.copy(summary = summary)) }
                    repository.stopWorkout()
                    repository.cancelRestAlarm()
                    repository.cancelHintAlarm()
                }
            }
            is WorkoutEvent.StartRest -> {
                repository.stopSetTracking()
                repository.cancelExerciseTimerAlarm()
                _state.update { state ->
                    val currentExercise = exercisesState.value.exercises.getOrNull(
                        state.currentExerciseIndex
                    )
                    if (currentExercise == null) {
                        _effects.trySend(WorkoutEffect.NonRetriableError)
                        return@update state
                    }

                    val setsDone = exercisesState.value.exercisesSetsDone.getOrNull(
                        state.currentExerciseIndex
                    ) ?: 0
                    val rest = if (setsDone < currentExercise.restCount)
                        currentExercise.getRest(setsDone)
                    else if (currentExercise.restCount > 0)
                        currentExercise.restList.last()
                    else 0

                    // check if superset
                    val nextExercise = exercisesState.value.exercises.getOrNull(
                        state.currentExerciseIndex + 1
                    )
                    if (nextExercise != null &&
                        currentExercise.supersetExercise == nextExercise.programExerciseId &&
                        currentExercise.supersetExercise != 0L
                    ) {
                        // if superset with exercise after, we should move to next page and not start rest
                        // vibrate now to hint user to start next exercise
                        repository.scheduleRestAlarm(0L)
                        state.copy(
                            recovery = null,
                            restTimestamp = null,
                            lastCompletedExerciseIndex = null,
                            settingSetValues = true,
                            currentExerciseRest = null,
                            successfullySetValues = false,
                            showHintDialog = false,
                            exercisePrepTimestamp = null,
                            ongoingExercisePrepSecs = null,
                            exerciseTimerTimestamp = null,
                            exerciseTimerTotalSecs = null,
                            ongoingExerciseTimerSecs = null,
                            ongoingExerciseTimerProgression = null,
                            ongoingExerciseStopwatchSecs = null,
                        )
                    } else {
                        repository.scheduleRestAlarm((rest.toLong() - 2L) * 1000L)
                        startRecoveryTracking(state, rest.toLong()).copy(
                            restTimestamp = ZonedDateTime
                                .now()
                                .plusSeconds(
                                    rest.toLong()
                                ),
                            lastCompletedExerciseIndex = null,
                            settingSetValues = true,
                            successfullySetValues = false,
                            currentExerciseRest = rest.toLong(),
                            showHintDialog = false,
                            exercisePrepTimestamp = null,
                            ongoingExercisePrepSecs = null,
                            exerciseTimerTimestamp = null,
                            exerciseTimerTotalSecs = null,
                            ongoingExerciseTimerSecs = null,
                            ongoingExerciseTimerProgression = null,
                            ongoingExerciseStopwatchSecs = null,
                        )
                    }
                }
                _effects.trySend(WorkoutEffect.NavigateToSelectValues)
            }
            is WorkoutEvent.StartExerciseTimer -> {
                val durationSecs = state.value.currentReps.toLong()
                if (durationSecs <= 0L ||
                    state.value.exercisePrepTimestamp != null ||
                    state.value.exerciseTimerTimestamp != null
                ) return
                _state.update {
                    it.copy(
                        exercisePrepTimestamp = ZonedDateTime.now().plusSeconds(EXERCISE_TIMER_PREP_SECS),
                        exerciseTimerTotalSecs = durationSecs,
                    )
                }
                repository.scheduleExerciseTimerAlarm(
                    (EXERCISE_TIMER_PREP_SECS + max(0L, durationSecs - 2L)) * 1000L
                )
                repository.vibrateForExercisePrep()
            }
            is WorkoutEvent.StopExerciseTimer -> {
                if ((state.value.ongoingExercisePrepSecs ?: 0L) > 0L) return
                val stopwatchSecs = state.value.ongoingExerciseStopwatchSecs ?: 0L
                val totalHeldSecs = (state.value.exerciseTimerTotalSecs ?: 0L) + stopwatchSecs - (state.value.ongoingExerciseTimerSecs ?: 0L)
                repository.cancelExerciseTimerAlarm()
                _state.update {
                    it.copy(
                        currentReps = totalHeldSecs.toInt(),
                        exercisePrepTimestamp = null,
                        ongoingExercisePrepSecs = null,
                        exerciseTimerTimestamp = null,
                        exerciseTimerTotalSecs = null,
                        ongoingExerciseTimerSecs = null,
                        ongoingExerciseTimerProgression = null,
                        ongoingExerciseStopwatchSecs = null,
                    )
                }
            }
            is WorkoutEvent.NextExercise -> {
                if (state.value.currentExerciseIndex == exercisesState.value.exercises.size - 1)
                    return
                repository.cancelExerciseTimerAlarm()
                _state.update {
                    it.copy(
                        currentExerciseIndex = it.currentExerciseIndex + 1,
                        lastCompletedExerciseIndex = null,
                        exercisePrepTimestamp = null,
                        ongoingExercisePrepSecs = null,
                        exerciseTimerTimestamp = null,
                        exerciseTimerTotalSecs = null,
                        ongoingExerciseTimerSecs = null,
                        ongoingExerciseTimerProgression = null,
                        ongoingExerciseStopwatchSecs = null,
                    )
                }
            }
            is WorkoutEvent.PreviousExercise -> {
                if (state.value.currentExerciseIndex == 0) return
                repository.cancelExerciseTimerAlarm()
                _state.update {
                    it.copy(
                        currentExerciseIndex = it.currentExerciseIndex - 1,
                        lastCompletedExerciseIndex = null,
                        exercisePrepTimestamp = null,
                        ongoingExercisePrepSecs = null,
                        exerciseTimerTimestamp = null,
                        exerciseTimerTotalSecs = null,
                        ongoingExerciseTimerSecs = null,
                        ongoingExerciseTimerProgression = null,
                        ongoingExerciseStopwatchSecs = null,
                    )
                }
            }
            is WorkoutEvent.GoToExercise -> {
                if (event.index !in exercisesState.value.exercises.indices ||
                    event.index == state.value.currentExerciseIndex
                ) return
                repository.cancelExerciseTimerAlarm()
                _state.update {
                    it.copy(
                        currentExerciseIndex = event.index,
                        lastCompletedExerciseIndex = null,
                        exercisePrepTimestamp = null,
                        ongoingExercisePrepSecs = null,
                        exerciseTimerTimestamp = null,
                        exerciseTimerTotalSecs = null,
                        ongoingExerciseTimerSecs = null,
                        ongoingExerciseTimerProgression = null,
                        ongoingExerciseStopwatchSecs = null,
                    )
                }
            }
            is WorkoutEvent.EditLastSet -> {
                val lastSet = state.value.lastSentSet ?: return
                if (!lastSet.confirmed || !isValidSet(event.reps, event.weight)) return
                if (lastSet.reps == event.reps && lastSet.weight == event.weight) return
                viewModelScope.launch {
                    val success = try {
                        workoutService.editSet(
                            Workout.EditSetRequest.newBuilder()
                                .setWorkoutId(exercisesState.value.workoutId)
                                .setExerciseId(lastSet.workoutExerciseId)
                                .setSetIndex(lastSet.setIndex)
                                .setReps(event.reps)
                                .setWeight(event.weight)
                                .build()
                        ).success
                    } catch (e: StatusException) {
                        Log.e("WorkoutViewModel", "Error editing set with error: ${e.message}")
                        false
                    }
                    if (success) {
                        _state.update {
                            // another set may have been completed in the meantime
                            if (it.lastSentSet?.workoutExerciseId == lastSet.workoutExerciseId &&
                                it.lastSentSet.setIndex == lastSet.setIndex
                            )
                                it.copy(lastSentSet = it.lastSentSet.copy(reps = event.reps, weight = event.weight))
                            else it
                        }
                        _effects.trySend(WorkoutEffect.LastSetEdited)
                    } else {
                        _effects.trySend(WorkoutEffect.NonRetriableError)
                    }
                }
            }
            is WorkoutEvent.PlayPauseMedia -> {
                viewModelScope.launch {
                    try {
                        mediaService.playPause(Empty.getDefaultInstance())
                    } catch (e: StatusException) {
                        _effects.trySend(WorkoutEffect.NonRetriableError)
                        Log.e("WorkoutViewModel", "Error playing/pausing media with error: ${e.message}")
                    }
                }
            }
            is WorkoutEvent.NextMedia -> {
                viewModelScope.launch {
                    try {
                        mediaService.next(Empty.getDefaultInstance())
                    } catch (e: StatusException) {
                        _effects.trySend(WorkoutEffect.NonRetriableError)
                        Log.e("WorkoutViewModel", "Error skipping media with error: ${e.message}")
                    }
                }
            }
            is WorkoutEvent.PreviousMedia -> {
                viewModelScope.launch {
                    try {
                        mediaService.previous(Empty.getDefaultInstance())
                    } catch (e: StatusException) {
                        _effects.trySend(WorkoutEffect.NonRetriableError)
                        Log.e("WorkoutViewModel", "Error skipping media with error: ${e.message}")
                    }
                }
            }
            is WorkoutEvent.RaiseVolume -> {
                viewModelScope.launch {
                    try {
                        mediaService.raiseVolume(Empty.getDefaultInstance())
                    } catch (e: StatusException) {
                        _effects.trySend(WorkoutEffect.NonRetriableError)
                        Log.e("WorkoutViewModel", "Error raising volume with error: ${e.message}")
                    }
                }
            }
            is WorkoutEvent.LowerVolume -> {
                viewModelScope.launch {
                    try {
                        mediaService.lowerVolume(Empty.getDefaultInstance())
                    } catch (e: StatusException) {
                        _effects.trySend(WorkoutEffect.NonRetriableError)
                        Log.e("WorkoutViewModel", "Error lowering volume with error: ${e.message}")
                    }
                }
            }
            is WorkoutEvent.RetrySendSetCompleted -> {
                if (retryJob?.isActive == true)
                    return
                retryJob = viewModelScope.launch {
                    val failedSets = mutableListOf<Workout.SetCompleted>()
                    // iterate over a copy, the queue is modified while sending
                    for (set in setCompletedQueue.toList()) {
                        try {
                            val result = workoutService.setCompleted(set)
                            if (!result.success) {
                                Log.e(
                                    "WorkoutViewModel",
                                    "Error completing set with message: ${result.message}"
                                )
                                failedSets.add(set)
                            } else {
                                markSetConfirmed(set)
                            }
                        } catch (e: StatusException) {
                            Log.e(
                                "WorkoutViewModel",
                                "Error completing set with error: ${e.message}"
                            )
                            failedSets.add(set)
                        }
                        setCompletedQueue.remove(set)
                    }
                    if (failedSets.isNotEmpty()) {
                        setCompletedQueue.addAll(failedSets)
                        _effects.trySend(WorkoutEffect.RetriableError)
                    }
                    _state.update {
                        it.copy(
                            settingSetValues = false
                        )
                    }
                }
            }
            is WorkoutEvent.DismissHint -> {
                // Immediately hide the dialog, then pop the hint after dismiss animation
                _state.update { it.copy(showHintDialog = false) }
                viewModelScope.launch {
                    delay(1000)
                    _state.update {
                        val newHints = it.inRestHints.toMutableList()
                        newHints.removeFirstOrNull()
                        it.copy(inRestHints = newHints)
                    }
                    val remainingRest = state.value.ongoingRestSecs ?: 0L
                    if (_state.value.inRestHints.isNotEmpty() && remainingRest > 10L) {
                        repository.scheduleHintAlarm()
                    }
                }
            }
            is WorkoutEvent.AcceptModification -> {
                val modification = exercisesState.value.suggestedModifications.getOrNull(event.index)
                if (modification?.type == Workout.ProtoModificationType.EXERCISE_ADDED &&
                    event.index == state.value.currentExerciseIndex
                ) {
                    // added after the current (last) exercise, move to it
                    _state.update {
                        it.copy(
                            currentExerciseIndex = event.index + 1,
                            lastCompletedExerciseIndex = null
                        )
                    }
                }
                viewModelScope.launch {
                    try {
                        workoutService.acceptModification(
                            Workout.AcceptedModification.newBuilder()
                                .setExerciseIndex(event.index)
                                .build()
                        )
                    } catch (e: StatusException) {
                        _effects.trySend(WorkoutEffect.NonRetriableError)
                        Log.e(
                            "WorkoutViewModel",
                            "Error accepting modification with error: ${e.message}"
                        )
                    }
                }
            }
            is WorkoutEvent.DismissModification -> {
                viewModelScope.launch {
                    val modification =
                        exercisesState.value.suggestedModifications.getOrNull(event.index)
                            ?: return@launch
                    _state.update {
                        it.copy(
                            modificationIsDismissed = it.modificationIsDismissed.toMutableMap()
                                .apply {
                                    this[modification] = true
                                }
                        )
                    }
                }
            }
            is WorkoutEvent.ConfirmKillOtherApp -> {
                repository.foregroundOnlyWorkoutService?.confirmKillOtherApp()
            }
            is WorkoutEvent.DismissOtherAppDialog -> {
                _state.update { it.copy(showOtherAppExerciseDialog = false) }
            }
            is WorkoutEvent.AddSetToCurrentExercise -> {
                // currentExerciseIndex was already advanced when completing the last set,
                // the set must go to the exercise that was just completed
                val targetIndex = state.value.lastCompletedExerciseIndex ?: state.value.currentExerciseIndex
                val exerciseId = exercisesState.value.exercises.getOrNull(targetIndex)?.workoutExerciseId ?: return
                _state.update {
                    it.copy(
                        currentExerciseIndex = targetIndex,
                        lastCompletedExerciseIndex = null
                    )
                }
                viewModelScope.launch {
                    try {
                        workoutService.addSet(
                            Workout.AddSetRequest.newBuilder()
                                .setWorkoutId(exercisesState.value.workoutId)
                                .setExerciseId(exerciseId)
                                .build()
                        )
                    } catch (e: StatusException) {
                        Log.e("WorkoutViewModel", "Error adding set from watch: ${e.message}")
                        _effects.trySend(WorkoutEffect.NonRetriableError)
                    }
                }
            }
            is WorkoutEvent.ExtendRest -> {
                val currentRestTimestamp = state.value.restTimestamp ?: return
                val newTimestamp = currentRestTimestamp.plusSeconds(event.additionalSeconds)
                val newRestTotal = (state.value.currentExerciseRest ?: 0L) + event.additionalSeconds
                _state.update {
                    it.copy(
                        restTimestamp = newTimestamp,
                        currentExerciseRest = newRestTotal
                    )
                }
                val restForVibration = (newTimestamp.toInstant().toEpochMilli() -
                    ZonedDateTime.now().toInstant().toEpochMilli()) / 1000L - 2L
                repository.scheduleRestAlarm(restForVibration * 1000L)
                viewModelScope.launch {
                    try {
                        workoutService.extendRest(
                            Workout.ExtendRestRequest.newBuilder()
                                .setAdditionalSeconds(event.additionalSeconds)
                                .build()
                        )
                    } catch (e: StatusException) {
                        Log.e("WorkoutViewModel", "Error extending rest from watch: ${e.message}")
                    }
                }
            }
            is WorkoutEvent.StartCalibration -> {
                viewModelScope.launch {
                    _state.update {
                        it.copy(
                            calibrationInProgress = true,
                            calibrationProgress = 0f,
                            calibrationStarted = ZonedDateTime.now()
                        )
                    }
                    repository.runCalibration(5000L)
                    _state.update {
                        it.copy(
                            calibrationInProgress = false,
                            calibrationProgress = 1f,
                            calibrationComplete = true,
                            needsCalibration = false,
                        )
                    }
                }
            }
            is WorkoutEvent.DismissRecoveryWarning -> {
                _state.update { it.copy(recovery = null) }
            }
            is WorkoutEvent.DismissCalibration -> {
                calibrationDismissedThisSession = true
                _state.update {
                    it.copy(
                        needsCalibration = false,
                        calibrationInProgress = false,
                        calibrationComplete = false,
                    )
                }
            }
        }
    }

    private fun markSetConfirmed(request: Workout.SetCompleted) {
        if (request !== lastSentSetRequest) return
        _state.update { it.copy(lastSentSet = it.lastSentSet?.copy(confirmed = true)) }
    }

    /** Weight step of the exercise's equipment, in the user's unit. */
    fun weightIncrement(exerciseIndex: Int): Float {
        val increments = exercisesState.value.defaultIncrements
        return when (Equipment.fromResKey(exercisesState.value.exercises.getOrNull(exerciseIndex)?.equipment)) {
            Equipment.BARBELL -> increments.barbell
            Equipment.BODY_WEIGHT -> increments.bodyweight
            Equipment.CABLES -> increments.cable
            Equipment.DUMBBELL -> increments.dumbbell
            Equipment.MACHINE -> increments.machine
            else -> 1f
        }
    }

    // ground truth and context of a completed set, stored alongside the raw sensor data
    /**
     * Index of the first exercise after [currentIndex] (wrapping around) that still has sets left,
     * or null if every other exercise is complete.
     */
    private fun nextUnfinishedExerciseIndex(currentIndex: Int): Int? {
        val exercises = exercisesState.value.exercises
        val setsDone = exercisesState.value.exercisesSetsDone
        return (((currentIndex + 1) until exercises.size) + (0 until currentIndex)).firstOrNull {
            (setsDone.getOrNull(it) ?: 0) < exercises[it].restCount
        }
    }

    private fun sensorRecordingSetInfo(
        exercise: Workout.Exercise,
        setIndex: Int,
        tare: Float,
        trackingResult: RepAndTempoCounter.SetResult?,
    ): JSONObject = JSONObject()
        .put("workout_id", exercisesState.value.workoutId)
        .put("workout_exercise_id", exercise.workoutExerciseId)
        .put("program_exercise_id", exercise.programExerciseId)
        .put("exercise_id", exercise.exerciseId)
        .put("exercise_name", exercise.name)
        .put("variation", exercise.variation)
        .put("equipment", exercise.equipment)
        .put("wear_rep_trackable", exercise.wearRepTrackable.name)
        .put("first_phase", exercise.firstPhase.name)
        .put("is_duration_based", exercise.isDurationBased)
        .put("set_index", setIndex)
        .put("set_type", exercise.setTypesList.getOrNull(setIndex))
        .put("reps", state.value.currentReps)
        .put("weight", state.value.currentWeight.toDouble())
        .put("tare", tare.toDouble())
        .put("imperial_system", exercisesState.value.imperialSystem)
        .put("rest_timestamp_wall_ms", state.value.restTimestamp?.toInstant()?.toEpochMilli())
        .put("superset_exercise", exercise.supersetExercise)
        // output of the current detector, as a baseline
        .put("tracking_result", trackingResult?.let { result ->
            JSONObject()
                .put("detected_reps", result.detectedReps)
                .put("avg_range_of_motion_m", result.avgRangeOfMotionM.toDouble())
                .put("avg_concentric_ms", result.avgConcentricMs)
                .put("avg_eccentric_ms", result.avgEccentricMs)
                .put("reps", JSONArray(result.reps.map { rep ->
                    JSONObject()
                        .put("index", rep.index)
                        .put("concentric_ms", rep.concentricMs)
                        .put("eccentric_ms", rep.eccentricMs)
                        .put("range_of_motion_m", rep.rangeOfMotionM.toDouble())
                        .put("peak_velocity", rep.peakVelocity.toDouble())
                }))
        })

    private fun List<Pair<Long, Int>>.interpolateMissingValues(): List<Pair<Long, Int>> {
        // Here, Long is a timestamp, Int is a heart rate value
        // We want to interpolate for missing values
        return buildList {
            if (this@interpolateMissingValues.isEmpty()) return@buildList
            var lastValue: Int = this@interpolateMissingValues.first().second
            var lastTime: Long = this@interpolateMissingValues.first().first
            for ((time, value) in this@interpolateMissingValues) {
                if (time > lastTime+1L) {
                    val timeDiff = time - lastTime
                    val valueDiff = value - lastValue
                    val increment = valueDiff.toFloat() / timeDiff.toFloat()
                    for (i in 1 until timeDiff) {
                        add(
                            lastTime + i to (lastValue + (increment * i)).toInt()
                        )
                    }
                }
                lastTime = time
                lastValue = value
                add(time to value)
            }
        }
    }

    // current time
    private fun startTimer(){
        timerJob?.cancel(CancellationException("Duplicate call"))
        timerJob = flow {
            var counter = 0
            while (true) {
                emit(counter++)
                delay(TIME_REFRESH_DELAY_MILLIS)
            }
        }.onEach {
            _state.update {
                val currentTime = ZonedDateTime.now()
                val ongoingRestMillis = if (it.restTimestamp != null) {
                    max(
                        0L,
                        it.restTimestamp.toInstant()?.toEpochMilli()?.minus(
                        currentTime.toInstant().toEpochMilli()
                        ) ?: 0L
                    )
                } else null
                val ongoingRestSecs = ongoingRestMillis?.div(1000L)
                val ongoingRestProgression = if (
                    ongoingRestMillis != null &&
                    (it.currentExerciseRest ?: 0L) > 0L
                ) {
                    ongoingRestMillis.toFloat() / it.currentExerciseRest!!.times(1000L).toFloat()
                } else null
                val ongoingExercisePrepMillis = if (it.exercisePrepTimestamp != null) {
                    max(
                        0L,
                        it.exercisePrepTimestamp.toInstant()?.toEpochMilli()?.minus(
                        currentTime.toInstant().toEpochMilli()
                        ) ?: 0L
                    )
                } else null
                // prep finished this tick: switch over to the actual hold timer
                val prepFinished = ongoingExercisePrepMillis != null && ongoingExercisePrepMillis <= 0L
                val newExercisePrepTimestamp = if (prepFinished) null else it.exercisePrepTimestamp
                val ongoingExercisePrepSecs = if (ongoingExercisePrepMillis != null && !prepFinished) {
                    // ceiling so the countdown reads 3, 2, 1 and never touches 0
                    (ongoingExercisePrepMillis + 999) / 1000
                } else null
                val newExerciseTimerTimestamp = if (prepFinished) {
                    ZonedDateTime.now().plusSeconds(it.exerciseTimerTotalSecs ?: 0L)
                } else {
                    it.exerciseTimerTimestamp
                }
                val exerciseTimerDiffMillis = newExerciseTimerTimestamp?.toInstant()?.toEpochMilli()?.minus(
                    currentTime.toInstant().toEpochMilli()
                )
                val ongoingExerciseTimerMillis = exerciseTimerDiffMillis?.let { diff -> max(0L, diff) }
                val ongoingExerciseTimerSecs = ongoingExerciseTimerMillis?.div(1000L)
                // once the hold timer reaches 0, keep counting up (stopwatch) instead of stopping
                val ongoingExerciseStopwatchSecs = if (exerciseTimerDiffMillis != null && exerciseTimerDiffMillis <= 0L) {
                    max(0L, -exerciseTimerDiffMillis) / 1000L
                } else null
                val ongoingExerciseTimerProgression = if (
                    ongoingExerciseTimerMillis != null &&
                    (it.exerciseTimerTotalSecs ?: 0L) > 0L
                ) {
                    ongoingExerciseTimerMillis.toFloat() / it.exerciseTimerTotalSecs!!.times(1000L).toFloat()
                } else null
                val workoutTime = exercisesState.value.startDate?.let {
                    val seconds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Duration.between(it, currentTime).toSeconds()
                    } else {
                        Duration.between(it, currentTime).toMillis() / 1000L
                    }
                    "%02d:%02d".format(seconds / 60, seconds % 60)
                }
                // if calibration
                val calibrationProgress = if (it.calibrationInProgress) {
                    Duration.between(it.calibrationStarted, currentTime).toMillis().toFloat() / 5000f
                } else it.calibrationProgress
                // rest just ended: record when, the warning is decided once heart rates up to that
                // moment are available (they may arrive later in a batch, e.g., screen off)
                val recovery = if (
                    it.recovery != null && it.recovery.endSecs == null && ongoingRestMillis == 0L &&
                    it.firstHRTimeSinceBootSecs != null && it.restTimestamp != null
                ) {
                    // the tick may run late, compute the actual end of the rest
                    val restEndSinceBootMillis = SystemClock.elapsedRealtime() -
                        (System.currentTimeMillis() - it.restTimestamp.toInstant().toEpochMilli())
                    it.recovery.copy(
                        endSecs = restEndSinceBootMillis / 1000L - it.firstHRTimeSinceBootSecs
                    )
                } else it.recovery
                resolveRecovery(it.copy(
                    ongoingRestSecs = ongoingRestSecs,
                    ongoingRestProgression = ongoingRestProgression,
                    exercisePrepTimestamp = newExercisePrepTimestamp,
                    ongoingExercisePrepSecs = ongoingExercisePrepSecs,
                    exerciseTimerTimestamp = newExerciseTimerTimestamp,
                    ongoingExerciseTimerSecs = ongoingExerciseTimerSecs,
                    ongoingExerciseTimerProgression = ongoingExerciseTimerProgression,
                    ongoingExerciseStopwatchSecs = ongoingExerciseStopwatchSecs,
                    workoutTime = workoutTime,
                    calibrationProgress = calibrationProgress,
                    recovery = recovery,
                ))
            }
        }.launchIn(viewModelScope)
    }
    private fun startRecoveryTracking(state: WorkoutState, restSecs: Long): WorkoutState {
        val firstHRTimeSinceBoot = state.firstHRTimeSinceBootSecs
        val heartRateRecovery = exercisesState.value.heartRateRecovery
        val baseline = heartRateRecovery.baseline(state.heartRateBySecond.values)
        if (
            // rests not longer than the settle window are too short to judge recovery: the heart
            // rate is still reacting to the set, so a warning at their end would always be noise
            !exercisesState.value.smartRestEnabled || restSecs <= 0L ||
            restSecs <= heartRateRecovery.params.settleSecs ||
            firstHRTimeSinceBoot == null || baseline == null
        ) {
            return state.copy(recovery = null)
        }
        return updateRecovery(
            state.copy(
                recovery = RecoveryState(
                    startSecs = SystemClock.elapsedRealtime() / 1000L - firstHRTimeSinceBoot,
                    baseline = baseline
                )
            )
        )
    }

    private fun updateRecovery(state: WorkoutState): WorkoutState {
        val recovery = state.recovery ?: return state
        val lastSecs = state.lastHeartRateSecs ?: return state
        val heartRateRecovery = exercisesState.value.heartRateRecovery
        val smoothedNow = heartRateRecovery.smoothed(state.heartRateBySecond, lastSecs)
        if (recovery.recovered) {
            // peak and target stay frozen, a later set must not move them
            return state.copy(recovery = recovery.copy(smoothedHeartRate = smoothedNow))
        }
        // scan the not yet evaluated seconds in order: with batched heart rates the recovery may
        // have happened in the middle of the batch, followed by the rise of a new set
        var peak = recovery.peak
        var peakSecs = recovery.peakSecs
        var target = recovery.target
        var recovered = false
        var evaluatedSecs = recovery.evaluatedSecs
        val from = recovery.evaluatedSecs?.plus(1)
            ?: (recovery.startSecs - heartRateRecovery.params.peakLookbackSecs)
        for (secs in from..lastSecs) {
            evaluatedSecs = secs
            val heartRate = state.heartRateBySecond[secs] ?: continue
            // strictly higher: a flat heart rate touching the same max again is not a new peak
            if (peak == null || heartRate > peak) {
                peak = heartRate
                peakSecs = secs
            }
            if (secs < recovery.startSecs) continue
            val currentTarget = heartRateRecovery.target(recovery.baseline, peak)
            target = currentTarget
            val smoothed = heartRateRecovery.smoothed(state.heartRateBySecond, secs)
            // first recovered second: stop here, recovered is sticky and peak/target freeze
            if (smoothed != null && heartRateRecovery.isRecovered(
                    secs = secs,
                    restStartSecs = recovery.startSecs,
                    smoothed = smoothed,
                    target = currentTarget,
                    peak = peak,
                    peakSecs = peakSecs!!,
                )
            ) {
                recovered = true
                break
            }
        }
        return state.copy(
            recovery = recovery.copy(
                peak = peak,
                peakSecs = peakSecs,
                target = target,
                smoothedHeartRate = smoothedNow,
                recovered = recovered,
                evaluatedSecs = evaluatedSecs,
            )
        )
    }

    // once the rest is over, stop tracking if heart rate recovered, otherwise show the warning as
    // soon as heart rates covering the end of the rest are available
    private fun resolveRecovery(state: WorkoutState): WorkoutState {
        val recovery = state.recovery ?: return state
        val endSecs = recovery.endSecs ?: return state
        if (recovery.recovered) return state.copy(recovery = null)
        if (recovery.showWarning || (recovery.evaluatedSecs ?: Long.MIN_VALUE) < endSecs) return state
        return state.copy(
            recovery = if (recovery.target == null) null else recovery.copy(showWarning = true)
        )
    }

    private suspend fun observeUpdateRepsWeightExercises() {
        combine(
            state.map { it.currentExerciseIndex }.distinctUntilChanged(),
            exercisesState.map { it.suggestedRepsWeight }.distinctUntilChanged(),
            exercisesState.map { it.exercisesSetsDone }.distinctUntilChanged(),
            exercisesState.map { it.suggestedTare }.distinctUntilChanged(),
            exercisesState.map { it.exercises }.distinctUntilChanged(),
            exercisesState.map { it.imperialSystem }.distinctUntilChanged(),
            state.map { it.settingSetValues }.distinctUntilChanged(),
            state.map { it.lastCompletedExerciseIndex }.distinctUntilChanged(),
            exercisesState.map { it.suggestedBarbellTypes }.distinctUntilChanged()
        ) { values ->
            val index = values[0] as Int
            val suggestedRepsWeight = values[1] as List<Workout.SuggestedRepsWeight>
            val allSetsDone = values[2] as List<Int>
            val tares = values[3] as List<Float>
            val exercises = values[4] as List<Workout.Exercise>
            val imperialSystem = values[5] as Boolean
            val settingSetValues = values[6] as Boolean
            val lastCompletedIndex = values[7] as Int?
            val barbellTypes = values[8] as List<String>
            if (settingSetValues) return@combine
            _state.update {
                val currentExercise = exercises.getOrNull(index) ?: exercises.lastOrNull()
                val repsWeight = suggestedRepsWeight.getOrNull(index)
                val setsDone = allSetsDone.getOrNull(index) ?: 0
                val suggestedTare = tares.getOrNull(index)
                // prefer the type sent by the phone, the weight alone is ambiguous (e.g., 10 kg bars)
                val suggestedTareIndex = barbellTypes.getOrNull(index)
                    ?.let { key -> BarbellType.entries.indexOfFirst { it.barbellResKey == key } }
                    ?.takeIf { it != -1 }
                    ?: suggestedTare?.let { barbellIndexFromWeight(it) }
                var suggestedWeight: String? = null
                var suggestedReps: String? = null
                if (repsWeight != null) {
                    suggestedWeight = if (repsWeight.weightCount > setsDone)
                        repsWeight.getWeight(setsDone)
                    else if (repsWeight.weightCount > 0)
                        repsWeight.getWeight(repsWeight.weightCount - 1)
                    else
                        null
                    suggestedReps = if (repsWeight.repsCount > setsDone)
                        repsWeight.getReps(setsDone)
                    else if (repsWeight.repsCount > 0)
                        repsWeight.getReps(repsWeight.repsCount - 1)
                    else
                        null
                }
                val nextSetExerciseName = if (currentExercise?.let { setsDone < it.restCount } ?: false) {
                    (currentExercise.name ?: "") + if (suggestedReps != null && suggestedWeight != null)
                        " (${suggestedReps}×${suggestedWeight}${
                        if (imperialSystem)
                            repository.stringResToString(sharedR.string.lb)
                        else
                            repository.stringResToString(sharedR.string.kg)
                    })"
                    else ""
                } else {
                    exercises.getOrNull(index + 1)?.name
                        ?: ""
                }
                it.copy(
                    currentWeight = suggestedWeight?.toFloatOrNull() ?: 0f,
                    currentReps = suggestedReps?.toIntOrNull() ?: it.currentReps,
                    // tares from the phone are in kg, the watch shows (and sends back) the user's unit
                    tareBarbell = suggestedTare?.let { tare -> maybeKgToLb(tare, imperialSystem) }
                        ?: it.tareBarbell,
                    tareIndex = suggestedTareIndex ?: it.tareIndex,
                    nextSetExerciseName = nextSetExerciseName,
                    // the rest screen refers to the set just completed, not to the (possibly advanced) current exercise
                    isLastSet = (lastCompletedIndex ?: index).let { completedIndex ->
                        exercises.getOrNull(completedIndex)?.let {
                            (allSetsDone.getOrNull(completedIndex) ?: 0) >= it.restCount
                        }
                    } ?: false,
                    currentExercise = currentExercise
                )
            }
        }.collect()
    }

    private suspend fun observeChangesForInRestHints() {
        combine(
            state.map { it.currentExerciseIndex }.distinctUntilChanged(),
            exercisesState.map { it.exercises }.distinctUntilChanged(),
            exercisesState.map { it.exercisesSetsDone },
            exercisesState.map { it.suggestedRepsWeight },
            exercisesState.map { it.imperialSystem }.distinctUntilChanged(),
            exercisesState.map { it.suggestedModifications }.distinctUntilChanged(),
            exercisesState.map { it.inRestHintsEnabled }.distinctUntilChanged(),
        ) { values ->
            val index = values[0] as Int
            val exercises = values[1] as List<Workout.Exercise>
            val exercisesSetsDone = values[2] as List<Int>
            val suggestedRepsWeight = values[3] as List<Workout.SuggestedRepsWeight>
            val imperialSystem = values[4] as Boolean
            val modifications = values[5] as List<Workout.ProtoSuggestedModification>
            val inRestHintsEnabled = values[6] as Boolean
            if (!inRestHintsEnabled) {
                _state.update { it.copy(inRestHints = emptyList(), showHintDialog = false) }
                repository.cancelHintAlarm()
                return@combine
            }

            // This try catch should be unnecessary but I keep getting Index error for Workout (grpc)
            try {
                val currentExercise = exercises.getOrNull(index) ?: return@combine

                val setsDone = exercisesSetsDone.getOrNull(index) ?: 0
                // Determine if we're continuing the same exercise or moving to a new one
                // index is not reliable because gets +1ed as soon as we start rest
                val isNextSetSameExercise = setsDone != 0  // this must be a new exercise
                val repsWeight = if (isNextSetSameExercise)
                    suggestedRepsWeight.getOrNull(index)
                else
                    suggestedRepsWeight.getOrNull(index - 1)
                if (repsWeight == null) {
                    return@combine
                }

                var nextExercise = if (!isNextSetSameExercise) {
                    exercises.getOrNull(index)
                } else null

                // new: we do not hint next exercise if a suggestion for it says either replace or skip
                // or suggestion for current says add
                if (!isNextSetSameExercise) {
                    if (modifications.getOrNull(index-1)?.type == Workout.ProtoModificationType.EXERCISE_ADDED) {
                        nextExercise = null
                    }
                    val nextModification = modifications.getOrNull(index)
                    if (nextModification?.type == Workout.ProtoModificationType.EXERCISE_REPLACED ||
                        nextModification?.type == Workout.ProtoModificationType.EXERCISE_SKIPPED
                    ) {
                        nextExercise = null
                    }
                }

                val nextExerciseRepsWeight = if (!isNextSetSameExercise) {
                    suggestedRepsWeight.getOrNull(index)
                } else null

                // Get next set weight if continuing same exercise
                val nextWeight = if (isNextSetSameExercise &&
                    repsWeight.weightCount > setsDone
                ) {
                    repsWeight.getWeight(setsDone).toFloatOrNull()
                } else if (!isNextSetSameExercise &&
                    nextExerciseRepsWeight != null &&
                    nextExerciseRepsWeight.weightCount > 0
                ) {
                    nextExerciseRepsWeight.getWeight(0).toFloatOrNull()
                } else null

                // Get next set reps if continuing same exercise
                val nextReps = if (
                    isNextSetSameExercise
                    && repsWeight.repsCount > setsDone
                ) {
                    repsWeight.getReps(setsDone).toIntOrNull()
                } else if (
                    !isNextSetSameExercise &&
                    nextExerciseRepsWeight != null &&
                    nextExerciseRepsWeight.repsCount > 0
                )
                    nextExerciseRepsWeight.getReps(0).toIntOrNull()
                else null

                val equipment = Equipment.fromResKey(currentExercise.equipment)
                val unitString =
                    repository.stringResToString(if (imperialSystem) sharedR.string.lb else sharedR.string.kg)
                val hintList: List<InRestHint> = buildList {
                    if (nextExercise != null) {
                        // Moving to a different exercise
                        add(
                            InRestHint(
                                titleResId = R.string.rest_hint_change_exercise_title,
                                descResId = R.string.rest_hint_change_exercise,
                                descVarArgs = listOf(nextExercise.name, nextReps?.toString() ?: "…", nextWeight?.toString() ?: "…", unitString)
                            )
                        )
                        // commented as we prefer to deliver all info in a single hint
//                        if (nextWeight != null) {
//                            when (equipment) {
//                                Equipment.DUMBBELL -> {
//                                    add(
//                                        InRestHint(
//                                            titleResId = R.string.rest_hint_start_weight_title,
//                                            descResId = R.string.rest_hint_start_weight_dumbbell,
//                                            descVarArgs = listOf(nextWeight, unitString)
//                                        )
//                                    )
//                                }
//
//                                Equipment.BARBELL -> {
//                                    val plates = getPlates(nextWeight)
//                                    val platesFormatted = plates.map { (plate, count) ->
//                                        "${count}x${plate}$unitString"
//                                    }.joinToString(", ")
//                                    add(
//                                        InRestHint(
//                                            titleResId = R.string.rest_hint_start_weight_title,
//                                            descResId = R.string.rest_hint_start_weight_barbell,
//                                            descVarArgs = listOf(platesFormatted)
//                                        )
//                                    )
//                                }
//
//                                else -> {
//                                    add(
//                                        InRestHint(
//                                            titleResId = R.string.rest_hint_start_weight_title,
//                                            descResId = R.string.rest_hint_start_weight_generic,
//                                            descVarArgs = listOf(nextWeight, unitString)
//                                        )
//                                    )
//                                }
//                            }
//                        }
//                        if (nextReps != null) {
//                            add(
//                                InRestHint(
//                                    titleResId = if (nextExercise.isDurationBased)
//                                        R.string.rest_hint_start_hold_title
//                                    else
//                                        R.string.rest_hint_start_reps_title,
//                                    descPluralsResId = if (nextExercise.isDurationBased)
//                                        R.plurals.rest_hint_start_hold
//                                    else
//                                        R.plurals.rest_hint_start_reps,
//                                    descVarArgs = listOf(nextReps)
//                                )
//                            )
//                        }
                    } else if (isNextSetSameExercise) {
                        // Same exercise
                        val currentWeight = if (setsDone > 0 && repsWeight.weightCount > setsDone) {
                            repsWeight.getWeight(setsDone - 1).toFloatOrNull()
                        } else null
                        val currentReps = if (setsDone > 0 && repsWeight.repsCount > setsDone) {
                            repsWeight.getReps(setsDone - 1).toIntOrNull()
                        } else null
                        if (currentWeight == null || currentReps == null) return@combine
                        if (nextWeight != null /*&& currentWeight > 0.0*/) {
                            // weight is changing
                            val weightDiff = nextWeight - currentWeight
                            when {
                                weightDiff > 0.0 -> {
                                    when (equipment) {
                                        Equipment.DUMBBELL -> {
                                            add(
                                                InRestHint(
                                                    titleResId = R.string.rest_hint_increase_weight_title,
                                                    descResId = R.string.rest_hint_increase_weight_dumbbell,
                                                    descVarArgs = listOf(nextWeight, unitString)
                                                )
                                            )
                                        }

                                        Equipment.BARBELL -> {
                                            val plates = getPlates(weightDiff)
                                            val formattedPlates = plates.map { (plate, count) ->
                                                "${count}x${plate}$unitString"
                                            }.joinToString(", ")

                                            add(
                                                InRestHint(
                                                    titleResId = R.string.rest_hint_increase_weight_title,
                                                    descResId = R.string.rest_hint_increase_weight_barbell,
                                                    descVarArgs = listOf(formattedPlates)
                                                )
                                            )
                                        }

                                        else -> {
                                            add(
                                                InRestHint(
                                                    titleResId = R.string.rest_hint_increase_weight_title,
                                                    descResId = R.string.rest_hint_increase_weight_generic,
                                                    descVarArgs = listOf(nextWeight, unitString)
                                                )
                                            )
                                        }
                                    }
                                }

                                weightDiff < 0.0 -> {
                                    when (equipment) {
                                        Equipment.DUMBBELL -> {
                                            add(
                                                InRestHint(
                                                    titleResId = R.string.rest_hint_decrease_weight_title,
                                                    descResId = R.string.rest_hint_decrease_weight_dumbbell,
                                                    descVarArgs = listOf(nextWeight, unitString)
                                                )
                                            )
                                        }

                                        Equipment.BARBELL -> {
                                            add(
                                                InRestHint(
                                                    titleResId = R.string.rest_hint_decrease_weight_title,
                                                    descResId = R.string.rest_hint_decrease_weight_barbell,
                                                    descVarArgs = listOf(nextWeight, unitString)
                                                )
                                            )
                                        }

                                        else -> {
                                            add(
                                                InRestHint(
                                                    titleResId = R.string.rest_hint_decrease_weight_title,
                                                    descResId = R.string.rest_hint_decrease_weight_generic,
                                                    descVarArgs = listOf(nextWeight, unitString)
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (nextReps != null && currentReps != nextReps) {
                            // same exercise but increase / decrease reps
                            if (currentReps < nextReps) {
                                add(
                                    InRestHint(
                                    titleResId = if (currentExercise.isDurationBased)
                                            R.string.rest_hint_increase_hold_title
                                        else
                                            R.string.rest_hint_increase_reps_title,
                                        descPluralsResId = if (currentExercise.isDurationBased)
                                            R.plurals.rest_hint_increase_hold
                                        else
                                            R.plurals.rest_hint_increase_reps,
                                        descVarArgs = listOf(nextReps)
                                    )
                                )
                            } else {
                                add(
                                    InRestHint(
                                        titleResId = if (currentExercise.isDurationBased)
                                            R.string.rest_hint_decrease_hold_title
                                        else
                                            R.string.rest_hint_decrease_reps_title,
                                        descPluralsResId = if (currentExercise.isDurationBased)
                                            R.plurals.rest_hint_decrease_hold
                                        else
                                            R.plurals.rest_hint_decrease_reps,
                                        descVarArgs = listOf(nextReps)
                                    )
                                )
                            }
                        }
                    }
                }
                _state.update {
                    it.copy(
                        inRestHints = hintList,
                        showHintDialog = false
                    )
                }
                val remainingRest = state.value.ongoingRestSecs ?: 0L
                if (hintList.isNotEmpty() && remainingRest > 10L) {
                    repository.scheduleHintAlarm()
                } else {
                    repository.cancelHintAlarm()
                }
            } catch (e: IndexOutOfBoundsException) {
                Log.e("WorkoutViewModel", "Index out of bounds when generating in rest hints", e)
            }
        }.collect()

    }


    companion object {
        const val TIME_REFRESH_DELAY_MILLIS = 500L  // how much delay before currentTime is updated
        // duration of the "get ready" countdown shown before a duration-based exercise's hold timer starts
        const val EXERCISE_TIMER_PREP_SECS = 3L
        // the phone answers within 8 s (PhoneWorkoutRepository), plus the round trip
        private const val COMPLETE_WORKOUT_TIMEOUT_MILLIS = 12_000L
    }
}