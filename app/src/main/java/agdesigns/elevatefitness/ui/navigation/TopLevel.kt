package agdesigns.elevatefitness.ui.navigation

import agdesigns.elevatefitness.data.db.entity.ProgramExerciseAndInfo
import agdesigns.elevatefitness.ui.screens.workout.Workout
import androidx.compose.animation.SharedTransitionScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import kotlinx.serialization.Serializable
import dev.zacsweers.metrox.viewmodel.metroViewModel

sealed interface Route

sealed interface TopLevelRoute: Route

/**
 * Routes that are open again after Android closes the app (to free memory, or because a permission
 * was removed), see [DestinationsNavigator.saveState]. They only hold ids and other small values,
 * and their screen can be opened again from those alone: no unsaved input, no results for the
 * previous screen, and nothing that runs again on open (e.g. starting a workout).
 */
@Serializable
sealed interface SavedRoute: Route

data class WorkoutDestination (
    val programId: Long?,
    val previewExercise: ProgramExerciseAndInfo? = null,
    val quickStart: Boolean = false,
    val resumeWorkout: Boolean = false
): TopLevelRoute

context(sharedTransitionScope: SharedTransitionScope)
fun EntryProviderScope<Any>.workoutScreenEntryBuilder(
    navigator: DestinationsNavigator
) {
    with (sharedTransitionScope) {
        entry<WorkoutDestination>(metadata = ContainerTransformTransition) {
            // TODO: this is the suggested approach but doesn't seem necessary?
//            val viewModel = metroViewModel<WorkoutViewModel, WorkoutViewModel.Factory>(
//                // Note: We need a new ViewModel for every new RouteB instance. Usually
//                // we would need to supply a `key` String that is unique to the
//                // instance, however, the ViewModelStoreNavEntryDecorator (supplied
//                // above) does this for us, using `NavEntry.contentKey` to uniquely
//                // identify the viewModel.
//                //
//                // tl;dr: Make sure you use rememberViewModelStoreNavEntryDecorator()
//                // if you want a new ViewModel for each new navigation key instance.
//                creationCallback = { factory ->
//                    factory.create(it)
//                }
//            )
            Workout(
                animatedVisibilityScope = LocalNavAnimatedContentScope.current,
                navigator = navigator,
                programId = it.programId,
                previewExercise = it.previewExercise,
                quickStart = it.quickStart,
                resumeWorkout = it.resumeWorkout,
//                viewModel = viewModel
            )
        }
    }
}
