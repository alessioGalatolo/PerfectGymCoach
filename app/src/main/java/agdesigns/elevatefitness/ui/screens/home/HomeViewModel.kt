package agdesigns.elevatefitness.ui.screens.home

import agdesigns.elevatefitness.data.HealthConnectRepository
import agdesigns.elevatefitness.data.PhoneWorkoutRepository
import agdesigns.elevatefitness.data.PreferenceRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.data.db.entity.ExerciseRecordAndInfo
import agdesigns.elevatefitness.data.db.entity.ProgramExerciseAndInfo
import agdesigns.elevatefitness.data.db.entity.WorkoutProgram
import agdesigns.elevatefitness.shared.grpc.Workout
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class HomeState(
    val currentPlan: Long? = 0,
    val currentProgram: Int? = null,
    val programs: List<WorkoutProgram>? = null,
    val exercisesAndInfo: Map<Long, List<ProgramExerciseAndInfo>> = emptyMap(),
    val openAddProgramDialogue: Boolean = false,
    val currentWorkout: Long? = null,
    val planCycleCount: Int = 0,
    val showPlanChangeReminder: Boolean = false,
    val resumedWorkoutExercises: List<ExerciseRecordAndInfo> = emptyList(),
    // connected to Health Connect before weight sync existed, and never asked about it
    val offerHealthConnectWeightSync: Boolean = false
)

sealed class HomeEvent{
    data object ResetCurrentWorkout: HomeEvent()
    data object DismissPlanChangeReminder: HomeEvent()
    data object DismissHealthConnectWeightSyncOffer: HomeEvent()
    // sent before the weight permissions are requested
    data object EnableHealthConnectWeightSync: HomeEvent()
    data object HealthConnectWeightPermissionsResult: HomeEvent()
}

@OptIn(ExperimentalHorologistApi::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: Repository,
    private val preferences: PreferenceRepository,
    private val phoneWorkoutRepository: PhoneWorkoutRepository,
    private val healthConnectRepository: HealthConnectRepository
): ViewModel() {
    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state.asStateFlow()

    private var collectProgramsJob: Job? = null
    private var collectCurrentProgram: Job? = null
    private var getProgramExercisesJob: Job? = null
    private var retrieveResumeWorkoutJob: Job? = null


    init {
        viewModelScope.launch {
            // if we are in home, there is no workout. Make sure it is sent to wear
            // (this could happen if phone app is abruptly terminated)
            phoneWorkoutRepository.wearWorkoutStores()?.static?.urgentUpdateData {
                Workout.WorkoutStaticData.newBuilder()
                    .setActiveWorkout(false)
                    .build()
            }
        }
        viewModelScope.launch {
            preferences.getCurrentPlan().collect { currentPlanId ->
                _state.update { it.copy(currentPlan = currentPlanId) }
                val currentPlan = currentPlanId?.let { repository.getPlan(it).first() }
                if (currentPlanId != null && currentPlan != null) {
                    collectCurrentProgram?.cancel()
                    collectCurrentProgram = this.launch {
                        repository.getPlan(currentPlanId).collect { currentPlan ->
                            currentPlan?.let {
                                _state.update { it.copy(currentProgram = currentPlan.currentProgram) }
                            }
                        }
                    }
                    collectProgramsJob?.cancel()
                    collectProgramsJob = this.launch {
                        repository.getPrograms(currentPlanId).collect { programs ->
                            _state.update { it.copy(
                                programs = programs.sortedBy { it1 -> it1.orderInWorkoutPlan }
                            ) }
                            getProgramExercisesJob?.cancel()
                            getProgramExercisesJob = this.launch {
                                repository.getProgramExercisesAndInfo(programs.map { prg -> prg.programId })
                                    .collect { exList ->
                                        _state.update { it.copy(
                                            exercisesAndInfo = exList.groupBy { ex -> ex.extProgramId }
                                        ) }
                                    }
                            }
                            // Calculate plan cycle count and check if reminder should be shown
                            viewModelScope.launch {
                                val cycleCount = repository.getPlanCycleCount(currentPlanId)
                                val hasDiminishingReturns = repository.isPlanShowingDiminishingReturns(currentPlanId)
                                val isDismissed = preferences.isDismissedPlanChangeReminder(currentPlanId).first()
                                val shouldShowReminder = (cycleCount >= 8 || hasDiminishingReturns) && !isDismissed

                                _state.update {
                                    it.copy(
                                        planCycleCount = cycleCount,
                                        showPlanChangeReminder = shouldShowReminder
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // current plan is null, very likely means there are no plans in db
                    // however, if user restores db without preferences plans are there
                    val plans = repository.getPlans().first()
                    if (plans.isNotEmpty()) {
                        val lastPlan = plans.minByOrNull { it.creationDate }
                        if (lastPlan != null) {
                            preferences.setCurrentPlanIfNone(lastPlan.planId, overrideValue = false)
                        }
                    }
                }

            }
        }
        viewModelScope.launch {
            preferences.getHealthConnectWeightSyncOffered().collect { offered ->
                // who connects now is asked about the weight in the permissions dialog
                val offer = !offered && healthConnectRepository.isAvailable &&
                        healthConnectRepository.hasWorkoutPermissions() &&
                        !healthConnectRepository.isWeightSyncActive()
                _state.update { it.copy(offerHealthConnectWeightSync = offer) }
            }
        }
        viewModelScope.launch {
            preferences.getCurrentWorkout().flatMapLatest { id ->
                // only offer to resume workouts that exist and are not finished
                if (id == null) flowOf(null)
                else repository.getWorkoutRecord(id).map { record ->
                    id.takeIf { record?.isFinished == false }
                }
            }.distinctUntilChanged().collect { workout ->
                _state.update {
                    it.copy(
                        currentWorkout = workout
                    )
                }
                if (workout != null) {
                    retrieveResumeWorkoutJob?.cancel()
                    retrieveResumeWorkoutJob = this.launch {
                        repository.getWorkoutExerciseRecordsAndInfo(workout).collect { exs ->
                            _state.update {
                                it.copy(
                                    resumedWorkoutExercises = exs
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun onEvent(event: HomeEvent){
        when(event){
            is HomeEvent.ResetCurrentWorkout -> {
                viewModelScope.launch {
                    preferences.setCurrentWorkout(null)
                }
            }
            is HomeEvent.DismissPlanChangeReminder -> {
                viewModelScope.launch {
                    state.value.currentPlan?.let { planId ->
                        preferences.dismissPlanChangeReminder(planId)
                    }
                    _state.update { it.copy(showPlanChangeReminder = false) }
                }
            }
            is HomeEvent.DismissHealthConnectWeightSyncOffer -> {
                viewModelScope.launch {
                    preferences.setHealthConnectWeightSyncOffered()
                }
            }
            is HomeEvent.EnableHealthConnectWeightSync -> {
                viewModelScope.launch {
                    preferences.setHealthConnectWeightSync(true)
                }
            }
            is HomeEvent.HealthConnectWeightPermissionsResult -> {
                viewModelScope.launch {
                    if (healthConnectRepository.hasSomeWeightPermissions()) {
                        healthConnectRepository.importNewerWeight()
                    } else {
                        // every weight permission denied: sync stays off (it can be turned on in profile)
                        preferences.setHealthConnectWeightSync(false)
                    }
                }
            }
        }
    }

}
