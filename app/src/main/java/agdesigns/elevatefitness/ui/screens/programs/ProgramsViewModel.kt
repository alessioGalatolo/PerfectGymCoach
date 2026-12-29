package agdesigns.elevatefitness.ui.screens.programs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import agdesigns.elevatefitness.data.AI_PERSONALITY_DEFAULT
import agdesigns.elevatefitness.data.OnDeviceAiMissingModel
import agdesigns.elevatefitness.data.OnDeviceAiRepository
import agdesigns.elevatefitness.utils.PlanAiSummary
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.utils.parsePlanAiSummary
import agdesigns.elevatefitness.utils.partialPlanSummary
import agdesigns.elevatefitness.data.db.entity.ProgramExerciseAndInfo
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanUpdateProgram
import agdesigns.elevatefitness.data.db.entity.WorkoutProgram
import agdesigns.elevatefitness.data.db.entity.WorkoutProgramRename
import agdesigns.elevatefitness.data.db.entity.WorkoutProgramReorder
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelKey

data class ProgramsState(
    val programs: List<WorkoutProgram> = emptyList(),
    val planName: String = "",
    val aiSummary: PlanAiSummary? = null,
    val isGeneratingAiSummary: Boolean = false,
    // the summary being written, null until the model starts
    val partialAiSummary: String? = null,
    // why the summary is not there, null if it is not because of the model
    val missingAiModel: OnDeviceAiMissingModel? = null,
    val aiPersonality: Int = AI_PERSONALITY_DEFAULT,
    val exercisesAndInfo: Map<Long, List<ProgramExerciseAndInfo>> = emptyMap(),
    val openAddProgramDialog: Boolean = false,
    val openChangeNameDialog: Boolean = false,
    val programToBeChanged: Long = 0
)

sealed class ProgramsEvent{
    data object ToggleAddProgramDialog : ProgramsEvent()

    data class ToggleChangeNameDialog(val programId: Long = 0) : ProgramsEvent()

    data class InitProgramView(val planId: Long): ProgramsEvent()

    // writes the summary of a recently generated plan if it is missing
    data class EnsureAiSummary(val planId: Long): ProgramsEvent()

    data class AddProgram(val workoutProgram: WorkoutProgram): ProgramsEvent()

    data class RenameProgram(val workoutProgramRename: WorkoutProgramRename): ProgramsEvent()

    data class ReorderProgram(val workoutProgramReorders: List<WorkoutProgramReorder>): ProgramsEvent()

    data class DeleteProgram(val programId: Long): ProgramsEvent()

    data class DuplicateProgram(val programId: Long): ProgramsEvent()

    data object RegenerateAiSummary: ProgramsEvent()

    /** Only after the user confirmed the download. */
    data object DownloadAiModel: ProgramsEvent()

    data class SetAiPersonality(val personality: Int): ProgramsEvent()

    data object DisableAi: ProgramsEvent()

}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class ProgramsViewModel(
    private val repository: Repository,
    private val onDeviceAi: OnDeviceAiRepository
): ViewModel() {
    private val _state = MutableStateFlow(ProgramsState())
    val state: StateFlow<ProgramsState> = _state.asStateFlow()

    private var getProgramsJob: Job? = null
    private var getProgramExercisesJob: Job? = null
    private var getAiSummaryJob: Job? = null
    private var planId: Long = 0L

    val reorderCompleted = Channel<Boolean>()

    fun onEvent(event: ProgramsEvent){
        when (event) {
            is ProgramsEvent.InitProgramView -> {
                planId = event.planId
                getAiSummaryJob?.cancel()
                getAiSummaryJob = viewModelScope.launch {
                    launch {
                        combine(repository.getPlan(event.planId), onDeviceAi.missingModel) { plan, missingModel ->
                            missingModel?.takeIf { plan != null && onDeviceAi.lacksSummary(plan) }
                        }.collect { missingModel -> _state.update { it.copy(missingAiModel = missingModel) } }
                    }
                    launch { onDeviceAi.modelArrived.collect { onDeviceAi.ensurePlanSummary(event.planId) } }
                    combine(
                        repository.getPlan(event.planId),
                        onDeviceAi.generatingPlanIds,
                        onDeviceAi.enabled,
                        onDeviceAi.personality,
                        onDeviceAi.partialPlanSummaries
                    ) { plan, generatingIds, aiEnabled, personality, partialSummaries ->
                        // hidden once the user turns the feature off
                        _state.update { it.copy(
                            aiSummary = plan?.aiSummary
                                ?.takeIf { aiEnabled }
                                ?.let { summary -> parsePlanAiSummary(summary) },
                            isGeneratingAiSummary = aiEnabled && event.planId in generatingIds,
                            partialAiSummary = partialSummaries[event.planId]?.let(::partialPlanSummary),
                            aiPersonality = personality
                        ) }
                    }.collect()
                }
                getProgramsJob?.cancel()
                getProgramsJob = viewModelScope.launch {
                    combine(
                        repository.getPlan(event.planId),
                        repository.getPrograms(event.planId)
                    ) { plan, programs ->
                        _state.update { it.copy(
                            programs = programs.sortedBy { prog -> prog.orderInWorkoutPlan },
                            planName = plan?.name ?: ""
                        ) }
                        reorderCompleted.trySend(true)
                        getProgramExercisesJob?.cancel()
                        getProgramExercisesJob = this.launch {
                            repository.getProgramExercisesAndInfo(programs.map { prg -> prg.programId }).collect{ exList ->
                                _state.update { it.copy(
                                    exercisesAndInfo = exList.groupBy { ex -> ex.extProgramId }
                                        .mapValues { entry -> entry.value.sortedBy { ex -> ex.orderInProgram } }
                                ) }
                            }
                        }

                    }.collect()
                }
            }
            is ProgramsEvent.EnsureAiSummary -> {
                viewModelScope.launch { onDeviceAi.ensurePlanSummary(event.planId) }
            }
            is ProgramsEvent.RegenerateAiSummary -> {
                onDeviceAi.generatePlanSummary(planId, regenerate = true)
            }
            is ProgramsEvent.DownloadAiModel -> onDeviceAi.downloadModel()
            is ProgramsEvent.SetAiPersonality -> {
                viewModelScope.launch { onDeviceAi.setPersonality(event.personality) }
            }
            is ProgramsEvent.DisableAi -> {
                viewModelScope.launch { onDeviceAi.disable() }
            }
            is ProgramsEvent.AddProgram -> {
                viewModelScope.launch {
                    repository.addProgram(event.workoutProgram)
                }
            }
            is ProgramsEvent.ToggleAddProgramDialog -> {
                _state.update { it.copy(
                    openAddProgramDialog = !state.value.openAddProgramDialog
                ) }
            }
            is ProgramsEvent.ToggleChangeNameDialog -> {
                _state.update { it.copy(
                    openChangeNameDialog = !state.value.openChangeNameDialog,
                    programToBeChanged = event.programId
                ) }

            }
            is ProgramsEvent.RenameProgram -> {
                viewModelScope.launch {
                    repository.renameProgram(event.workoutProgramRename)
                }
            }
            is ProgramsEvent.ReorderProgram -> {
                viewModelScope.launch {
                    repository.reorderPrograms(event.workoutProgramReorders)
                }
            }
            is ProgramsEvent.DeleteProgram -> {
                viewModelScope.launch {
                    // keep currentProgram pointing to the same program (or to the one following
                    // the deleted one), as the programs after the deleted one shift back by one
                    val plan = repository.getPlan(state.value.programs[0].extPlanId!!).first()
                    val program = state.value.programs.first { it.programId == event.programId }
                    val deletedOrder = program.orderInWorkoutPlan
                    val remainingPrograms = state.value.programs.size - 1
                    if (plan != null) {
                        val newCurrentProgram = when {
                            remainingPrograms <= 0 -> 0
                            plan.currentProgram > deletedOrder -> plan.currentProgram - 1
                            // the following program takes the deleted one's place, wrap if it was last
                            plan.currentProgram == deletedOrder -> deletedOrder % remainingPrograms
                            else -> plan.currentProgram
                        }
                        if (newCurrentProgram != plan.currentProgram) {
                            repository.updateCurrentPlan(WorkoutPlanUpdateProgram(
                                planId = plan.planId,
                                currentProgram = newCurrentProgram
                            ))
                        }
                    }
                    repository.removeProgramFromPlan(event.programId)
                    // reorder programs after this one
                    val programs2reorder = state.value.programs.filter { it.orderInWorkoutPlan > program.orderInWorkoutPlan }
                    repository.reorderPrograms(
                        programs2reorder.map {
                            WorkoutProgramReorder(it.programId, it.orderInWorkoutPlan-1)
                        }
                    )
                }
            }
            is ProgramsEvent.DuplicateProgram -> {
                viewModelScope.launch {
                    repository.duplicateProgram(event.programId)
                }
            }
        }
    }

}
