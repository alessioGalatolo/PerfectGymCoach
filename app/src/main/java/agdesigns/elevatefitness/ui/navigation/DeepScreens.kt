package agdesigns.elevatefitness.ui.navigation

import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.Exercise
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanDifficulty
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanGoal
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanSplit
import agdesigns.elevatefitness.shared.Equipment
import agdesigns.elevatefitness.ui.common.EmptyScreenInfo
import agdesigns.elevatefitness.ui.screens.add_exercise.AddExerciseDialog
import agdesigns.elevatefitness.ui.screens.create_exercise.CreateExerciseDialog
import agdesigns.elevatefitness.ui.screens.gym.EditGym
import agdesigns.elevatefitness.ui.screens.gym.GymsMap
import agdesigns.elevatefitness.ui.screens.gym.PickGymLocation
import agdesigns.elevatefitness.ui.screens.plans.AddWorkoutPlan
import agdesigns.elevatefitness.ui.screens.plans.ReceivePlanScreen
import agdesigns.elevatefitness.ui.screens.plans.ArchivedPlans
import agdesigns.elevatefitness.ui.screens.plans.CustomSplitEditorScreen
import agdesigns.elevatefitness.ui.screens.plans.CustomizePlanGeneration
import agdesigns.elevatefitness.ui.screens.plans.CustomizePlanViewModel
import agdesigns.elevatefitness.ui.screens.plans.ExcludeExercisesScreen
import agdesigns.elevatefitness.ui.screens.plans.ViewGeneratedPlan
import agdesigns.elevatefitness.ui.screens.profile.ProfilePage
import agdesigns.elevatefitness.ui.screens.profile.ProfilePageScreen
import agdesigns.elevatefitness.ui.screens.program_exercises.AddProgramExercise
import agdesigns.elevatefitness.ui.screens.programs.AddProgram
import agdesigns.elevatefitness.ui.screens.statistics.ExerciseStats
import agdesigns.elevatefitness.ui.screens.view_exercises.ExercisesByMuscle
import agdesigns.elevatefitness.ui.screens.view_exercises.ViewExercises
import agdesigns.elevatefitness.ui.screens.workout_recap.WorkoutRecap
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.ui.unit.Dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import kotlinx.serialization.Serializable

// dummy destination for deep links that don't actually navigate anywhere,
// but just bring the app to the foreground
data object NoDestination: Route

@Serializable
data class AddProgramDestination(
    val planId: Long,
    val openDialogNow: Boolean = false
): TopLevelRoute, SavedRoute

@Serializable
data class AddWorkoutPlanDestination(
    val openDialogNow: Boolean = false,
): SavedRoute


data object CustomizePlanGenerationDestination: Route

data class CustomSplitEditorDestination(
    val viewModel: CustomizePlanViewModel
): Route

data class ExcludeExercisesDestination(
    val excludedIds: List<Long> = emptyList()
): Route

@Serializable
data class AddProgramExerciseDestination(
    val programName: String,
    val programId: Long
): TopLevelRoute, SavedRoute

/** Where [ExerciseStatsDestination] is shown on wide layouts, depends on where it's opened from */
enum class ExerciseStatsPane {
    /** Full screen */
    None,
    /** Detail pane next to Statistics */
    StatisticsDetail,
    /** Extra pane next to a workout recap (itself the History detail pane) */
    HistoryExtra,
}

@Serializable
data class ExerciseStatsDestination(
    val exerciseId: Long,
    val pane: ExerciseStatsPane = ExerciseStatsPane.None,
): SavedRoute

@Serializable
data class ViewExercisesDestination(
    val programId: Long = 0L,
    val workoutId: Long = 0L,
    val insertAtPosition: Int? = null,
    val muscleOrdinal: Int,
    val focusSearch: Boolean = false,
    val programName: String = "",
    val returnAfterAdding: Boolean = false
): SavedRoute

data class AddExerciseDialogDestination(
    val previewExercise: Exercise,
    val programId: Long = 0L, // programId != 0L means we are adding an exercise to a program (and maybe a current workout)
    val workoutId: Long = 0L, // workoutId != 0L we're adding to a ongoing workout (and maybe a program)
    val insertAtPosition: Int? = null,
    val programExerciseId: Long? = null,  // != 0L if we are changing an existing exercise
    val returnAfterAdding: Boolean = false,  // if adding a single exercise to workout, return to workout instead of program
    val continueAdding: Boolean = true,
): Route {
    companion object {
        val ADDITION_OUTCOME_KEY = ResultKey<Boolean>("additionOutcome")
    }
}

data class CreateExerciseDialogDestination(
    val muscleOrdinal: Int = 0,
    val filterEquipment: Equipment? = null,
): Route

/**
 * Creates (gymId 0, optionally pre-filled with [name]) or edits a gym. With [resultOwner] the id of
 * the saved gym is set in [savedGymKey] of that owner, e.g., to select it for a workout.
 */
data class EditGymDestination(
    val gymId: Long = 0L,
    val name: String = "",
    val resultOwner: String? = null,
): Route {
    companion object {
        fun savedGymKey(owner: String) = ResultKey<Long>("savedGym:$owner")
    }
}

/** Map of the gyms with a saved location. */
@Serializable
data object GymsMapDestination: SavedRoute

/** Picks a gym's location on a map, starting from the given one (if any). */
data class PickGymLocationDestination(
    val latitude: Double? = null,
    val longitude: Double? = null,
): Route {
    companion object {
        val PICKED_LOCATION_KEY = ResultKey<Pair<Double, Double>>("pickedGymLocation")
    }
}

@Serializable
data class ExercisesByMuscleDestination(
    val programName: String = "",
    val programId: Long = 0,
    val workoutId: Long = 0,
    val returnAfterAdding: Boolean = false,
    val insertAtPosition: Int? = null,
): SavedRoute

data class ViewGeneratedPlanDestination(
    val goalChoice: WorkoutPlanGoal,
    val expertiseLevel: WorkoutPlanDifficulty,
    val workoutSplit: WorkoutPlanSplit,
    val excludedExerciseIds: List<Long> = emptyList(),
    val customMuscleDays: List<List<Int>> = emptyList(),
): Route

@Serializable
data object ArchivedPlansDestination: SavedRoute

data class ReceivePlanDestination(
    val sharedText: String
): Route

/** A page of the "You" tab, shares the view model of the tab */
@Serializable
data class ProfilePageDestination(
    val page: ProfilePage
): SavedRoute

@Serializable
data class WorkoutRecapDestination(
    val workoutId: Long
): SavedRoute

// Scene key objects that separate different list-detail flows, preventing the strategy from
// grouping entries from unrelated flows when multiple top-level stacks are active.
internal object HistoryDetailSceneKey
internal object ProgramDetailSceneKey
internal object StatisticsDetailSceneKey
internal object ProfileDetailSceneKey

// Custom metadata key added to every detailPane entry. The SceneStrategy wrapper in RootGraph
// reads this to decide whether to activate the two-pane layout at all, so that a listPane shown
// alone never splits the screen with an empty pane on the right.
internal const val DETAIL_PANE_METADATA_KEY = "detail_pane_present"

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
context(sharedTransitionScope: SharedTransitionScope)
fun EntryProviderScope<Any>.deepScreensEntryBuilder(
    navigator: DestinationsNavigator,
    setPrimaryAction: (origin: Route, PrimaryActionContent) -> Unit,
    fabOverlapHeight: () -> Dp,
) {
    with (sharedTransitionScope) {
        entry<AddProgramDestination>(metadata = SlideTransition + ListDetailSceneStrategy.listPane(
            sceneKey = ProgramDetailSceneKey,
            detailPlaceholder = {
                EmptyScreenInfo(
                    sharedR.drawable.ic_description,
                    titleRes = R.string.no_programs_selected,
                    subtitleRes = R.string.no_programs_selected_info
                )
            }
            // This is not a detail pane, but will make this render with an empty screen on the right
            // Which I prefer in this case
        ) + mapOf(DETAIL_PANE_METADATA_KEY to true)) {
            AddProgram(
                animatedVisibilityScope = LocalNavAnimatedContentScope.current,
                navigator = navigator,
                planId = it.planId,
                openDialogNow = it.openDialogNow
            )
        }
        entry<AddWorkoutPlanDestination>(metadata = SlideTransition) {
            AddWorkoutPlan(
                navigator = navigator,
                openDialogNow = it.openDialogNow,
                changePrimaryActionContent = { newFab ->
                    setPrimaryAction(it, newFab)
                },
                fabHeight = fabOverlapHeight,
            )
        }
        entry<CustomizePlanGenerationDestination>(metadata = FullscreenDialogTransition + FullscreenDialog) {
            CustomizePlanGeneration(
                navigator = navigator
            )
        }
        entry<ExcludeExercisesDestination>(metadata = FullscreenDialogTransition + FullscreenDialog) {
            ExcludeExercisesScreen(
                navigator = navigator,
                excludedIds = it.excludedIds
            )
        }
        entry<CustomSplitEditorDestination>(metadata = FullscreenDialogTransition + FullscreenDialog) {
            CustomSplitEditorScreen(
                navigator = navigator,
                viewModel = it.viewModel
            )
        }
        entry<AddProgramExerciseDestination>(
            metadata = SlideTransition
                    // when opened from Home on multi-pane layouts, AddProgram is pushed below
                    + ListDetailSceneStrategy.detailPane(sceneKey = ProgramDetailSceneKey)
                    + mapOf(DETAIL_PANE_METADATA_KEY to true)
        ) {
            AddProgramExercise(
                navigator = navigator,
                animatedVisibilityScope = LocalNavAnimatedContentScope.current,
                programName = it.programName,
                programId = it.programId
            )
        }
        entry<ExerciseStatsDestination>(
            metadata = { key ->
                SlideTransition + when (key.pane) {
                    ExerciseStatsPane.None -> emptyMap()
                    ExerciseStatsPane.StatisticsDetail ->
                        ListDetailSceneStrategy.detailPane(sceneKey = StatisticsDetailSceneKey) +
                                mapOf(DETAIL_PANE_METADATA_KEY to true)
                    ExerciseStatsPane.HistoryExtra ->
                        ListDetailSceneStrategy.extraPane(sceneKey = HistoryDetailSceneKey)
                }
            }
        ) {
            ExerciseStats(
                navigator = navigator,
                exerciseId = it.exerciseId
            )
        }
        entry<ViewExercisesDestination>(
            metadata = SlideTransition + ListDetailSceneStrategy.extraPane(sceneKey = ProgramDetailSceneKey)
        ) {
            ViewExercises(
                animatedVisibilityScope = LocalNavAnimatedContentScope.current,
                navigator = navigator,
                programId = it.programId,
                workoutId = it.workoutId,
                muscleOrdinal = it.muscleOrdinal,
                focusSearch = it.focusSearch,
                programName = it.programName,
                returnAfterAdding = it.returnAfterAdding,
                insertAtPosition = it.insertAtPosition
            )
        }
        entry<AddExerciseDialogDestination>(
            metadata = ContainerTransformTransition + ListDetailSceneStrategy.extraPane(sceneKey = ProgramDetailSceneKey)
        ) {
            AddExerciseDialog(
                animatedVisibilityScope = LocalNavAnimatedContentScope.current,
                navigator = navigator,
                previewExercise = it.previewExercise,
                programId = it.programId,
                workoutId = it.workoutId,
                programExerciseId = it.programExerciseId,
                returnAfterAdding = it.returnAfterAdding,
                insertAtPosition = it.insertAtPosition,
                continueAdding = it.continueAdding
            )
        }
        entry<CreateExerciseDialogDestination>(
            metadata = FullscreenDialogTransition + FullscreenDialog
                    + ListDetailSceneStrategy.extraPane(sceneKey = ProgramDetailSceneKey)
        ) {
            CreateExerciseDialog(
                navigator = navigator,
                muscleOrdinal = it.muscleOrdinal,
                filterEquipment = it.filterEquipment
            )
        }
        entry<EditGymDestination>(metadata = FullscreenDialogTransition + FullscreenDialog) {
            EditGym(
                navigator = navigator,
                gymId = it.gymId,
                initialName = it.name,
                resultOwner = it.resultOwner
            )
        }
        entry<GymsMapDestination>(metadata = SlideTransition) {
            GymsMap(navigator = navigator)
        }
        entry<PickGymLocationDestination>(metadata = FullscreenDialogTransition + FullscreenDialog) {
            PickGymLocation(
                navigator = navigator,
                latitude = it.latitude,
                longitude = it.longitude
            )
        }
        entry<ExercisesByMuscleDestination>(
            // Opened from the AddProgramExercise FAB through a container transform
            metadata = ContainerTransformTransition + ListDetailSceneStrategy.extraPane(sceneKey = ProgramDetailSceneKey)
        ) {
            ExercisesByMuscle(
                animatedVisibilityScope = LocalNavAnimatedContentScope.current,
                navigator = navigator,
                programName = it.programName,
                programId = it.programId,
                workoutId = it.workoutId,
                returnAfterAdding = it.returnAfterAdding,
                insertAtPosition = it.insertAtPosition
            )
        }
        entry<ViewGeneratedPlanDestination>(metadata = SlideTransition) {
            ViewGeneratedPlan(
                navigator = navigator,
                goalChoice = it.goalChoice,
                expertiseLevel = it.expertiseLevel,
                workoutSplit = it.workoutSplit,
                excludedExerciseIds = it.excludedExerciseIds,
                customMuscleDays = it.customMuscleDays
            )
        }
        entry<ArchivedPlansDestination>(metadata = SlideTransition) {
            ArchivedPlans(
                navigator = navigator
            )
        }
        entry<ReceivePlanDestination>(metadata = SlideTransition) {
            ReceivePlanScreen(
                navigator = navigator,
                sharedText = it.sharedText
            )
        }
        entry<ProfilePageDestination>(
            metadata = SlideTransition
                    + ListDetailSceneStrategy.detailPane(sceneKey = ProfileDetailSceneKey)
                    + mapOf(DETAIL_PANE_METADATA_KEY to true)
        ) {
            ProfilePageScreen(
                page = it.page,
                navigator = navigator
            )
        }
        entry<WorkoutRecapDestination>(
            metadata = SlideTransition
                    + ListDetailSceneStrategy.detailPane(sceneKey = HistoryDetailSceneKey)
                    + mapOf(DETAIL_PANE_METADATA_KEY to true)
        ) {
            WorkoutRecap(
                navigator = navigator,
                workoutId = it.workoutId
            )
        }
    }
}