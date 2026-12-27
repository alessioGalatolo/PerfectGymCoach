package agdesigns.elevatefitness.ui.screens.workout.components

import androidx.compose.ui.res.painterResource
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.ProgramExerciseAndInfo
import agdesigns.elevatefitness.data.db.entity.Theme
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.navigation.ExercisesByMuscleDestination
import agdesigns.elevatefitness.ui.common.FullScreenImageCard
import agdesigns.elevatefitness.ui.common.MediaPlayingState
import agdesigns.elevatefitness.ui.common.MediaViewModel
import agdesigns.elevatefitness.ui.common.SwipeableMediaPlaying
import agdesigns.elevatefitness.ui.common.SwipeableMediaPlayingDefaults
import agdesigns.elevatefitness.ui.screens.workout.CurrentExerciseState
import agdesigns.elevatefitness.ui.screens.workout.WorkoutEvent
import agdesigns.elevatefitness.ui.screens.workout.WorkoutPagesContent
import agdesigns.elevatefitness.ui.screens.workout.WorkoutState
import agdesigns.elevatefitness.ui.screens.workout.WorkoutViewModel
import agdesigns.elevatefitness.utils.Log
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment.Companion.CenterVertically
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SharedTransitionScope.SinglePaneWorkout(
    animatedVisibilityScope: AnimatedVisibilityScope,
    navigator: DestinationsNavigator,
    previewExercise: ProgramExerciseAndInfo?,
    workoutState: WorkoutState,
    currentExerciseState: CurrentExerciseState,
    pagesContent: WorkoutPagesContent,
    mediaState: MediaPlayingState,
    pagerState: PagerState,
    sharedStateCard: SharedTransitionScope.SharedContentState,
    sharedStateImg: SharedTransitionScope.SharedContentState,
    containerTransitionFinished: Boolean,
    previewImageShouldDisappear: Boolean,
    mediaControlsDismissed: Boolean,
    setDismissMediaControl: (Boolean) -> Unit,
    mediaSwipeState: SwipeToDismissBoxState,
    snackbarHostState: SnackbarHostState,
    scrollState: ScrollState,
    title: @Composable (Modifier) -> Unit,
    completeWorkout: () -> Unit,
    completeSet: () -> Unit,
    onClose: () -> Unit,
    viewModel: WorkoutViewModel,
    mediaVM: MediaViewModel
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    /*
     The bottom bar text fields sit at the very bottom of the screen. In the default (pan)
     soft input mode the window re-pans to the cursor on every keystroke, hiding the rest of
     the bottom bar. Use adjustResize while this screen is shown and let the bottom bar
     handle the IME insets itself.
     */
    val activity = LocalActivity.current
    DisposableEffect(activity) {
        val window = activity?.window
        val previousMode = window?.attributes?.softInputMode
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onDispose {
            if (previousMode != null) window.setSoftInputMode(previousMode)
        }
    }

    var fabHeight by remember(mediaState.canAskAccess, mediaState.needsAccess, mediaControlsDismissed) {
        val visibleFabHeight = SwipeableMediaPlayingDefaults.totalHeight +
                16.dp // fab bottom padding
        val fabVisible = (!mediaState.needsAccess || mediaState.canAskAccess) && !mediaControlsDismissed
        mutableStateOf(if (fabVisible) visibleFabHeight else 0.dp)
    }

    // if bright image (i.e., white), change status bar icons to dark
    var brightImage by remember { mutableStateOf(false) }
    var imageHeight by remember { mutableStateOf(0.dp) }
    val systemTheme = isSystemInDarkTheme()
    val useDarkTheme by remember { derivedStateOf {
        when (workoutState.userTheme) {
            Theme.SYSTEM -> systemTheme
            Theme.LIGHT -> false
            Theme.DARK -> true
        }
    }}

    // title for top app bar, do not share bounds for animation
    val titleTopBar = @Composable {
        Text(
            currentExerciseState.exerciseTitle ?: stringResource(R.string.end_of_workout),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }

    FullScreenImageCard(
        animatedVisibilityScope = animatedVisibilityScope,
        sharedState = sharedStateCard,
        topAppBarNavigationIcon = { appBarShown ->
            AnimatedVisibility(
                visible = containerTransitionFinished && !currentExerciseState.isLoading,
                enter = scaleIn(MaterialTheme.motionScheme.fastSpatialSpec()),
                exit = scaleOut(MaterialTheme.motionScheme.fastSpatialSpec())
            ) {
                IconButton(
                    shapes = IconButtonDefaults.shapes(),
                    onClick = onClose,
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                ) {
                    Icon(
                        painter = painterResource(sharedR.drawable.ic_close),
                        contentDescription = stringResource(R.string.close_icon),
                    )
                }
            }
        },
        topAppBarActions = { appBarShown ->
            AnimatedVisibility(
                visible = containerTransitionFinished
                        && !currentExerciseState.isLoading
                        && workoutState.workoutStarted,
                enter = EnterTransition.None,
                exit = ExitTransition.None
            ) {
                Row(verticalAlignment = CenterVertically) {
                    val needsDarkColor = (brightImage && !appBarShown) ||
                            (appBarShown && !useDarkTheme)
                    Text(
                        currentExerciseState.workoutTimeFormatted,
                        style = MaterialTheme.typography.titleLarge,
                        color = if (needsDarkColor)
                            Color.Black
                        else
                            Color.White,
                        modifier = Modifier.animateEnterExit(
                            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
                        )
                    )
                    Spacer(Modifier.width(4.dp))
                    FilledIconButton(
                        onClick = {
                            completeWorkout()
                        }, shapes = IconButtonDefaults.shapes(
                            MaterialTheme.shapes.small,
                            MaterialTheme.shapes.extraLarge
                        ),
                        modifier = Modifier.animateEnterExit(
                            enter = scaleIn(MaterialTheme.motionScheme.fastSpatialSpec()),
                            exit = scaleOut(MaterialTheme.motionScheme.fastSpatialSpec())
                        )
                    ) {
                        Icon(
                            painterResource(sharedR.drawable.ic_done_all),
                            stringResource(R.string.complete_workout),
                        )
                    }
                }
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = containerTransitionFinished && !pagerState.isScrollInProgress,
                enter = slideInVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(), initialOffsetY = { it / 2 }) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = slideOutVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(), targetOffsetY = { it / 2 }) + fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())
            ) {
                WorkoutBottomBar(
                    workoutState = workoutState,
                    currentExerciseState = currentExerciseState,
                    contentPadding = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues() +
                            PaddingValues(horizontal = 16.dp),
                    containerColor = NavigationBarDefaults.containerColor,
                    hideMainAction = false,
                    completeSet = completeSet,
                    startWorkout = {
                        scope.launch {
                            haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                        }
                        viewModel.onEvent(WorkoutEvent.StartWorkout)
                    },
                    completeWorkout = completeWorkout,
                    startExerciseTimer = {
                        viewModel.onEvent(WorkoutEvent.StartExerciseTimer)
                    },
                    stopExerciseTimer = {
                        viewModel.onEvent(WorkoutEvent.StopExerciseTimer)
                    },
                    resetExerciseTimer = {
                        viewModel.onEvent(WorkoutEvent.ResetExerciseTimer)
                    },
                    addSet = {
                        scope.launch {
                            haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                        }
                        viewModel.onEvent(WorkoutEvent.AddSetToCurrentExercise)
                    },
                    goToNextExercise = {
                        viewModel.onEvent(WorkoutEvent.GoToNextExercise)
                    },
                    updateReps = { value ->
                        viewModel.onEvent(WorkoutEvent.UpdateReps(value))
                    },
                    updateWeight = { value ->
                        viewModel.onEvent(
                            WorkoutEvent.UpdateWeight(
                                value
                            )
                        )
                    },
                    autoStepWeight = { newValue, equipment, decrement ->
                        viewModel.onEvent(
                            WorkoutEvent.AutoStepWeight(newValue, equipment, decrement)
                        )
                    }
                )
            }
        },
        title = titleTopBar,
        image = {
            val imageCorners = MaterialTheme.shapes.extraLarge.copy(
                topStart = ZeroCornerSize,
                topEnd = ZeroCornerSize
            )
            WorkoutExerciseImage(
                animatedVisibilityScope = animatedVisibilityScope,
                imageId = if (pagerState.currentPage == pagesContent.exercises.size)
                    R.drawable.finish_workout
                else currentExerciseState.currentExercise?.image  ?: R.drawable.finish_workout,
                sharedStateImg = sharedStateImg,
                imageCorners = imageCorners,
                previewImage = previewExercise?.image,
                previewImageShouldDisappear = previewImageShouldDisappear,
                canShowActualImage = containerTransitionFinished && !currentExerciseState.isLoading,
                showPagerIndicator = true,
                pagerState = pagerState,
                setImageIsBright = {
                    brightImage = it
                },
                setImageHeight = {
                    imageHeight = it
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        cardShape = MaterialTheme.shapes.extraLarge as RoundedCornerShape,
        floatingActionButton = {
            if (!mediaState.needsAccess || mediaState.canAskAccess) {
                AnimatedVisibility(
                    visible = containerTransitionFinished && !pagerState.isScrollInProgress && !mediaControlsDismissed,
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())
                ) {
                    SwipeableMediaPlaying(
                        onDismiss = { setDismissMediaControl(true) },
                        mediaState = mediaState,
                        swipeState = mediaSwipeState,
                        togglePlayPause = { mediaVM.togglePlayPause() },
                        playNext = { mediaVM.playNext() },
                        modifier = Modifier.padding(start = 32.dp), // weird padding as it pretends to be a fab
                        openPermissionDialog = {
                            viewModel.onEvent(WorkoutEvent.ToggleRequestNotificationAccessDialog)
                        }
                    )
                }
            }
        },
        imageHeight = imageHeight,
        brightImage = brightImage,
        darkTheme = useDarkTheme,
        scrollState = scrollState,
    ) { currentBottomPadding ->
        /*
        Bottom padding can become 0.dp when scrolling pager as it makes bottomBar disappear
        This would cause some content to shift abruptly and that is not desirable
        We thus only update currentBottomPadding is not basePadding (which should not happen normally as
        we always have a bottom bar in Workout)
         */
        var bottomPadding by remember { mutableStateOf(0.dp) }
        val basePadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LaunchedEffect(
            currentBottomPadding,
        ) {
            if (currentBottomPadding != basePadding) {
                bottomPadding = currentBottomPadding
            }
        }

        val currentWorkoutString = stringResource(R.string.current_workout)
        ExercisePages(
            navigator = navigator,
            horizontalPagerState = pagerState,
            currentExerciseState = currentExerciseState,
            pagesContent = pagesContent,
            previewExercise = previewExercise,
            workoutState = workoutState,
            bottomPadding = bottomPadding,
            fabHeight = fabHeight,
            restCounterProgress = currentExerciseState.restProgress,
            exerciseTimerCounterProgress = currentExerciseState.exerciseTimerProgress,
            showTitle = true,
            title = title,
            addSet = { viewModel.onEvent(WorkoutEvent.AddSetToCurrentExercise) },
            updateBottomBar = { rep, weight ->
                if (rep != null)
                    viewModel.onEvent(WorkoutEvent.UpdateReps(rep.toString()))
                else
                // this should never happen. Log it
                    Log.e("Workout", "updateBottomBar called with null rep")
                if (weight != null)
                    viewModel.onEvent(WorkoutEvent.UpdateWeight(weight.toString()))
            },
            updateValues = { a, b, c, d ->
                viewModel.onEvent(
                    WorkoutEvent.EditSetRecord(
                        reps = a,
                        weight = b,
                        exerciseInWorkout = c,
                        set = d
                    )
                )
            },
            deleteSet = { exerciseInWorkout, set ->
                viewModel.onEvent(
                    WorkoutEvent.DeleteSetRecord(
                        exerciseInWorkout,
                        set
                    )
                )
            },
            updateTare = { barbellType ->
                viewModel.onEvent(WorkoutEvent.UpdateTare(
                    barbellType.tareKg(workoutState.imperialSystem),
                    barbellType
                ))
            },
            toggleOtherEquipment = { viewModel.onEvent(WorkoutEvent.ToggleOtherEquipmentDialog) },
            addExercise = { exerciseInWorkout, originalSize ->
                viewModel.onEvent(WorkoutEvent.AddExercise(exerciseInWorkout, originalSize))
                navigator.navigate(
                    ExercisesByMuscleDestination(
                        programName = currentWorkoutString,
                        workoutId = workoutState.workoutId,
                        returnAfterAdding = true,
                        insertAtPosition = exerciseInWorkout+1
                    )
                )
            },
            changeExercise = { exerciseInWorkout, originalSize ->
                viewModel.onEvent(
                    WorkoutEvent.ReplaceExercise(
                        exerciseInWorkout,
                        originalSize
                    )
                )
                navigator.navigate(
                    ExercisesByMuscleDestination(
                        programName = currentWorkoutString,
                        workoutId = workoutState.workoutId,
                        returnAfterAdding = true
                    )
                )
            },
            removeExercise = { viewModel.onEvent(WorkoutEvent.RemoveExercise(it)) },
            mediaControlsDismissed = !mediaState.canAskAccess || mediaControlsDismissed,
            resetMediaControlVisibility = {
                scope.launch {
                    mediaSwipeState.reset()
                    setDismissMediaControl(false)
                    mediaVM.resetCanRequestAccess()

                }
            },
            dontRequestOngoingWorkoutNotification = {
                viewModel.onEvent(
                    WorkoutEvent.DontRequestOngoingWorkoutNotification
                )
            },
            refreshPromotedNotificationAccess = {
                viewModel.onEvent(
                    WorkoutEvent.RefreshHasPromptedNotificationsAccess
                )
            },
            onAcceptSuggestion = {
                viewModel.onEvent(
                    WorkoutEvent.AcceptSuggestedModification(it)
                )
            },
            updateSetType = { page, set, type ->
                viewModel.onEvent(
                    WorkoutEvent.UpdateSetType(
                        page,
                        set,
                        type
                    )
                )
            },
            finishWorkout = completeWorkout,
            openGymPicker = { viewModel.onEvent(WorkoutEvent.ToggleGymDialog) },
            dismissGymCard = { viewModel.onEvent(WorkoutEvent.DismissGymCard) },
            updateUserWeight = {
                viewModel.onEvent(
                    WorkoutEvent.UpdateUserWeight(
                        it
                    )
                )
            }
        )
    }
}