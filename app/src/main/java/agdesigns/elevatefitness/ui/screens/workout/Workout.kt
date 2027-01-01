package agdesigns.elevatefitness.ui.screens.workout

import androidx.compose.ui.graphics.Color
import agdesigns.elevatefitness.ui.common.NavigateUpButton
import agdesigns.elevatefitness.ui.common.OnShortcut
import agdesigns.elevatefitness.ui.common.onShortcutPreview
import agdesigns.elevatefitness.ui.common.Shortcut
import agdesigns.elevatefitness.ui.common.isInPictureInPicture
import agdesigns.elevatefitness.ui.screens.workout.components.WorkoutMainAction
import agdesigns.elevatefitness.ui.screens.workout.components.WorkoutPictureInPicture
import agdesigns.elevatefitness.ui.screens.workout.components.tabletopHinge
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.annotation.DrawableRes
import androidx.compose.ui.res.painterResource
import agdesigns.elevatefitness.shared.R as sharedR
import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.shared.BarbellType
import agdesigns.elevatefitness.shared.maybeLbToKg
import androidx.compose.foundation.pager.rememberPagerState
import agdesigns.elevatefitness.data.db.entity.ProgramExerciseAndInfo
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.navigation.ExercisesByMuscleDestination
import agdesigns.elevatefitness.ui.navigation.HistoryDestination
import agdesigns.elevatefitness.ui.navigation.WorkoutRecapDestination
import agdesigns.elevatefitness.ui.common.CancelWorkoutDialog
import agdesigns.elevatefitness.ui.common.EmptyScreenInfo
import agdesigns.elevatefitness.ui.common.InputOtherEquipmentDialog
import agdesigns.elevatefitness.ui.common.GymPickerDialog
import agdesigns.elevatefitness.ui.navigation.EditGymDestination
import kotlinx.coroutines.flow.filterNotNull
import agdesigns.elevatefitness.ui.common.MediaViewModel
import agdesigns.elevatefitness.ui.common.RequestNotificationAccessDialog
import agdesigns.elevatefitness.ui.common.workoutKey
import agdesigns.elevatefitness.ui.common.SharedElementType
import agdesigns.elevatefitness.ui.screens.workout.components.DoublePaneWorkout
import agdesigns.elevatefitness.ui.screens.workout.components.EnterIntensityAndFinishDialog
import agdesigns.elevatefitness.ui.screens.workout.components.SinglePaneWorkout
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_MEDIUM_LOWER_BOUND
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import dev.zacsweers.metrox.viewmodel.metroViewModel

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun SharedTransitionScope.Workout(
    animatedVisibilityScope: AnimatedVisibilityScope,
    navigator: DestinationsNavigator,
    programId: Long? = 0L, // 0L means auto infer, null means start a new (empty) program
    previewExercise: ProgramExerciseAndInfo? = null, // preview of the first exercise, used for transition
    quickStart: Boolean = false,
    resumeWorkout: Boolean = false,
    viewModel: WorkoutViewModel = metroViewModel(),
    mediaVM: MediaViewModel = metroViewModel()
) {
    val workoutState by viewModel.workoutState.collectAsState()
    val pagesContent by viewModel.pagesContent.collectAsState()
    val currentExerciseState by viewModel.currentExerciseState.collectAsState()
    val mediaState by mediaVM.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        // This should execute every time this screen is navigated to
        // including and especially coming back from adding exercise
        viewModel.onEvent(WorkoutEvent.ResetWaitingForExerciseAdd)
    }

    // Init VM
    LaunchedEffect(programId, resumeWorkout, quickStart) {
        viewModel.onEvent(
            WorkoutEvent.InitWorkout(
                programId,
                resumeWorkout,
                quickStart
            )
        )
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val haptics = LocalHapticFeedback.current

    // for container transform animation
    val sharedStateCard = rememberSharedContentState(
        workoutKey(SharedElementType.Bounds, programId, resumeWorkout)
    )
    val sharedStateImg = rememberSharedContentState(
        workoutKey(SharedElementType.Image, programId, resumeWorkout)
    )
    val sharedStateTitle = rememberSharedContentState(
        workoutKey(SharedElementType.Title, programId, resumeWorkout)
    )

    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val onClose: () -> Unit = {
        backDispatcher?.onBackPressed()
    }
    // used to animate dialog alpha for predictive back
    var cancelWorkoutDialogProgress by rememberSaveable { mutableFloatStateOf(0f) }
    PredictiveBackHandler(
        enabled = (workoutState.startDate != null) && cancelWorkoutDialogProgress < 0.5f,
    ) { backFlow ->
        try {
            backFlow.collect { back ->
                cancelWorkoutDialogProgress = back.progress
            }
            cancelWorkoutDialogProgress = 1f
        } catch (_: CancellationException) {
            cancelWorkoutDialogProgress = 0f
        }
    }

    RequestNotificationAccessDialog(
        dialogIsOpen = workoutState.requestNotificationAccessDialogOpen,
        toggleDialog = { viewModel.onEvent(WorkoutEvent.ToggleRequestNotificationAccessDialog) },
        openPermissionRequest = {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            context.startActivity(intent)
        },
        dontAskAgain = {
            viewModel.onEvent(WorkoutEvent.DontRequestNotificationAgain)
        }
    )
    CancelWorkoutDialog(
        dialogueOpenProgress = cancelWorkoutDialogProgress,
        dismissDialog = { cancelWorkoutDialogProgress = 0f },
        cancelWorkout = {
            viewModel.onEvent(WorkoutEvent.CancelWorkout)
            navigator.navigateUp()
        },
        deleteData = { viewModel.onEvent(WorkoutEvent.DeleteCurrentRecords) },
        hasRecords = workoutState.hasRecordedExercise
    )
    GymPickerDialog(
        dialogIsOpen = workoutState.gymDialogOpen,
        gyms = workoutState.gyms,
        selectedGymId = workoutState.gymId,
        onSelect = { viewModel.onEvent(WorkoutEvent.SelectGym(it)) },
        onAddGym = {
            viewModel.onEvent(WorkoutEvent.ToggleGymDialog)
            navigator.navigate(EditGymDestination(resultOwner = GYM_RESULT_OWNER))
        },
        onEditGym = { gym ->
            viewModel.onEvent(WorkoutEvent.ToggleGymDialog)
            navigator.navigate(EditGymDestination(gymId = gym.gymId, resultOwner = GYM_RESULT_OWNER))
        },
        onDismiss = { viewModel.onEvent(WorkoutEvent.ToggleGymDialog) }
    )
    // a gym created (or edited) from the picker becomes the gym of the workout
    LaunchedEffect(Unit) {
        val savedGym = navigator.observeResult(EditGymDestination.savedGymKey(GYM_RESULT_OWNER))
        savedGym.filterNotNull().collect { gymId ->
            savedGym.value = null
            viewModel.onEvent(WorkoutEvent.SelectGym(gymId))
        }
    }
    InputOtherEquipmentDialog(
        dialogIsOpen = workoutState.otherEquipmentDialogOpen,
        toggleDialog = { viewModel.onEvent(WorkoutEvent.ToggleOtherEquipmentDialog) },
        weightUnit = if (workoutState.imperialSystem) stringResource(R.string.lb) else stringResource(
            R.string.kg
        ),
        updateTare = { tare ->
            viewModel.onEvent(
                WorkoutEvent.UpdateTare(
                    maybeLbToKg(
                        tare,
                        workoutState.imperialSystem
                    ),
                    BarbellType.OTHER
                )
            )
        }
    )

    val pagerState = rememberPagerState(
        initialPage = previewExercise?.orderInProgram ?: 0,
        pageCount = {
            if (workoutState.startDate != null)
                pagesContent.exercises.size+1
            else
                pagesContent.exercises.size
        }
    )

    // Collect viewModel's one-off effects without causing recomposition loops
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is WorkoutEffect.NavigateBack -> navigator.navigateUp()
                is WorkoutEffect.ShowMessage -> snackbarHostState.showSnackbar(context.getString(effect.message.textRes))
                is WorkoutEffect.ShowErrorAndBack -> {
                    snackbarHostState.showSnackbar(context.getString(effect.message.textRes))
                    navigator.navigateUp()
                }
                is WorkoutEffect.AdvancePage -> {
                    pagerState.animateScrollToPage(effect.page)
                }
                is WorkoutEffect.ShutDown -> {
                    navigator.popAndNavigateToBottomBar(HistoryDestination)
                    navigator.navigate(
                        WorkoutRecapDestination(workoutId = workoutState.workoutId)
                    )
                }
            }
        }
    }

    /*
    If pager is scrolled to the top, topappbar is opaque. If pager is scrolled to a new page where
    the topappbar should be transparent, we need to manually reset the scroll.
    Otherwise the topappbar will stay opaque
     */
    val scrollState = rememberScrollState()
    // communicate with viewModel so that it know current exercise
    LaunchedEffect(pagerState.currentPage) {
        viewModel.onEvent(WorkoutEvent.UpdateCurrentPage(pagerState.currentPage))
        scrollState.animateScrollTo(0)
    }

    // title below image, share bounds for animation
    // The title is shared only while entering. Keep it (and the preview name) until the enter
    // transition is over: the exercise usually finishes loading mid-animation, and dropping the
    // modifier or swapping the text then makes the title snap into place.
    val enterTransition = animatedVisibilityScope.transition
    val shareTitle = previewExercise != null &&
            enterTransition.targetState == EnterExitState.Visible &&
            (currentExerciseState.isLoading || enterTransition.currentState != EnterExitState.Visible)

    // bounds, not element: the source is a smaller line that may include the variation or sets
    val titleModifier = if (shareTitle)
        Modifier.sharedBounds(
            sharedStateTitle,
            animatedVisibilityScope,
            boundsTransform = { _, _ ->
                MotionScheme.expressive().slowSpatialSpec()
            },
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
            // the exercise image is in the overlay too and would cover the title
            zIndexInOverlay = 1f
        )
    else Modifier

    val title = @Composable { modifier: Modifier ->
        // The caller may stretch the title (e.g. weight(1f) next to the arrows). The shared
        // bounds must wrap the text itself, otherwise the transform targets the whole row and
        // the source text is scaled up to fill it.
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(
                if (shareTitle && previewExercise != null)
                    previewExercise.name
                else
                    currentExerciseState.exerciseTitle ?: stringResource(R.string.end_of_workout),
                overflow = TextOverflow.Ellipsis,
                maxLines = 3,
                modifier = titleModifier
            )
        }
    }

    EnterIntensityAndFinishDialog(
        dialogIsOpen = workoutState.enterIntensityDialogOpen,
        lastIntensity = workoutState.lastWorkoutIntensity,
        dismissDialog = { viewModel.onEvent(WorkoutEvent.ToggleEnterIntensityDialog) },
        completeWorkout = {
            scope.launch {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            viewModel.onEvent(WorkoutEvent.FinishWorkout(it))
        }
    )
    val completeWorkout: () -> Unit = {
        scope.launch {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(200)
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        viewModel.onEvent(WorkoutEvent.ToggleEnterIntensityDialog)
    }
    val completeSet: () -> Unit = {
        scope.launch {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        }
        viewModel.onEvent(WorkoutEvent.CompleteSet)
    }


    val startWorkout: () -> Unit = {
        scope.launch { haptics.performHapticFeedback(HapticFeedbackType.ToggleOn) }
        viewModel.onEvent(WorkoutEvent.StartWorkout)
    }
    val currentExercise = currentExerciseState.currentExercise
    val mainAction = when {
        !workoutState.workoutStarted -> WorkoutMainAction(
            sharedR.drawable.ic_play_arrow_filled, stringResource(R.string.start_workout), startWorkout
        )
        currentExercise == null -> WorkoutMainAction(
            sharedR.drawable.ic_done_all, stringResource(R.string.complete_workout), completeWorkout
        )
        currentExerciseState.setsDone >= currentExercise.reps.size -> WorkoutMainAction(
            sharedR.drawable.ic_skip_next_filled, stringResource(R.string.next_exercise)
        ) { viewModel.onEvent(WorkoutEvent.GoToNextExercise) }
        else -> WorkoutMainAction(
            sharedR.drawable.ic_check, stringResource(R.string.complete_set), completeSet
        )
    }
    OnShortcut(Shortcut.PREVIOUS_EXERCISE, enabled = pagerState.currentPage > 0) {
        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
    }
    OnShortcut(Shortcut.NEXT_EXERCISE, enabled = pagerState.currentPage < pagerState.pageCount - 1) {
        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
    }

    var mediaControlsDismissed by rememberSaveable { mutableStateOf(false) }
    val mediaSwipeState = rememberSwipeToDismissBoxState()

    // should only show preview when transitioning *into* the workout
    var containerTransitionFinished by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(this.isTransitionActive) {
        if (!this@Workout.isTransitionActive) {
            containerTransitionFinished = true
        }
    }
    // wait a bit, then disappear preview
    var previewImageShouldDisappear by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(containerTransitionFinished) {
        if (containerTransitionFinished) {
            delay(500)
            previewImageShouldDisappear = true
        }
    }
    if (isInPictureInPicture()) {
        WorkoutPictureInPicture(
            currentExerciseState = currentExerciseState,
            weightUnit = stringResource(if (workoutState.imperialSystem) R.string.lb else R.string.kg),
            mainAction = mainAction
        )
    } else if (pagesContent.exercises.isNotEmpty() || (currentExerciseState.isLoading && previewExercise != null)) {
        val windowInfo = currentWindowAdaptiveInfoV2()
        val tabletopHinge = windowInfo.windowPosture.tabletopHinge()
        val isWide = windowInfo.windowSizeClass.isWidthAtLeastBreakpoint(WIDTH_DP_MEDIUM_LOWER_BOUND)
        // otherwise the first key pressed on a keyboard gives the focus to the close button, and
        // space would press it instead of controlling the music
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
        Box(
            Modifier
                .onShortcutPreview(Shortcut.COMPLETE_SET) {
                    if (!currentExerciseState.isLoading) mainAction.onClick()
                }
                .focusRequester(focusRequester)
                .focusTarget()
        ) {
            if (isWide || tabletopHinge != null) {
                DoublePaneWorkout(
                    tabletopHinge = tabletopHinge,
                    isWide = isWide,
                    animatedVisibilityScope = animatedVisibilityScope,
                    navigator = navigator,
                    previewExercise = previewExercise,
                    workoutState = workoutState,
                    currentExerciseState = currentExerciseState,
                    pagesContent = pagesContent,
                    mediaState = mediaState,
                    pagerState = pagerState,
                    sharedStateCard = sharedStateCard,
                    sharedStateImg = sharedStateImg,
                    containerTransitionFinished = containerTransitionFinished,
                    previewImageShouldDisappear = previewImageShouldDisappear,
                    mediaControlsDismissed = mediaControlsDismissed,
                    setDismissMediaControl = { mediaControlsDismissed = it },
                    mediaSwipeState = mediaSwipeState,
                    snackbarHostState = snackbarHostState,
                    scrollState = scrollState,
                    title = title,
                    completeWorkout = completeWorkout,
                    completeSet = completeSet,
                    onClose = onClose,
                    viewModel = viewModel,
                    mediaVM = mediaVM
                )
            } else {
                SinglePaneWorkout(
                    animatedVisibilityScope = animatedVisibilityScope,
                    navigator = navigator,
                    previewExercise = previewExercise,
                    workoutState = workoutState,
                    currentExerciseState = currentExerciseState,
                    pagesContent = pagesContent,
                    mediaState = mediaState,
                    pagerState = pagerState,
                    sharedStateCard = sharedStateCard,
                    sharedStateImg = sharedStateImg,
                    containerTransitionFinished = containerTransitionFinished,
                    previewImageShouldDisappear = previewImageShouldDisappear,
                    mediaControlsDismissed = mediaControlsDismissed,
                    setDismissMediaControl = { mediaControlsDismissed = it },
                    mediaSwipeState = mediaSwipeState,
                    snackbarHostState = snackbarHostState,
                    scrollState = scrollState,
                    title = title,
                    completeWorkout = completeWorkout,
                    completeSet = completeSet,
                    onClose = onClose,
                    viewModel = viewModel,
                    mediaVM = mediaVM
                )
            }
        }
    } else if (workoutState.workoutId != 0L){
        // program is empty, prompt to add an exercise
        val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    title = {},
                    navigationIcon = {
                        NavigateUpButton(containerColor = Color.Unspecified) { navigator.navigateUp() }
                    },
                    scrollBehavior = scrollBehavior
                )
            },
            floatingActionButton = {
                val items =
                    listOf(
                        FabItemData(
                            sharedR.drawable.ic_add,
                            R.string.empty_workout_add_text,
                        ) {
                            navigator.navigate(
                                ExercisesByMuscleDestination(
                                    programName = context.getString(R.string.current_workout),
                                    workoutId = workoutState.workoutId,
                                )
                            )
                        },
                        FabItemData(
                            sharedR.drawable.ic_edit,
                            R.string.empty_workout_edit_text,
                        ) {
                            navigator.navigate(
                                ExercisesByMuscleDestination(
                                    programName = context.getString(R.string.current_and_future_workouts),  // FIXME: all workouts?
                                    workoutId = workoutState.workoutId,
                                    programId = workoutState.programId
                                )
                            )
                        }
                    )

                var fabMenuExpanded by rememberSaveable { mutableStateOf(false) }

                BackHandler(fabMenuExpanded) { fabMenuExpanded = false }

                FloatingActionButtonMenu(
                    expanded = fabMenuExpanded,
                    button = {
                        if (fabMenuExpanded) {
                            ToggleFloatingActionButton(
                                modifier =
                                    Modifier
                                        .semantics {
                                            traversalIndex = -1f
                                            stateDescription =
                                                if (fabMenuExpanded)
                                                    context.getString(R.string.expanded)
                                                else
                                                    context.getString(R.string.collapsed)
                                            contentDescription =
                                                context.getString(R.string.toggle_menu)
                                        }
                                        .animateFloatingActionButton(
                                            visible = fabMenuExpanded,
                                            alignment = Alignment.BottomEnd,
                                        ),
                                checked = fabMenuExpanded,
                                onCheckedChange = { fabMenuExpanded = !fabMenuExpanded },
                            ) {
                                val iconRes by remember {
                                    derivedStateOf {
                                        if (checkedProgress > 0.5f) sharedR.drawable.ic_close else sharedR.drawable.ic_add
                                    }
                                }
                                Icon(
                                    painter = painterResource(iconRes),
                                    contentDescription = null,
                                    tint = if (fabMenuExpanded)
                                        MaterialTheme.colorScheme.onPrimary
                                    else
                                        MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.animateIcon({ checkedProgress }),
                                )
                            }
                        } else {
                            // TODO: currently official API has a bug and doesn't show a button
                            //  when not expanded, this is temporary fix
                            FloatingActionButton({
                                fabMenuExpanded = true
                            }) {
                                Icon(
                                    painterResource(sharedR.drawable.ic_add),
                                    stringResource(R.string.add_an_exercise_to_current_workout),
                                )
                            }
                        }
                    },
                ) {
                    items.forEachIndexed { i, item ->
                        FloatingActionButtonMenuItem(
                            modifier =
                                Modifier.semantics {
                                    isTraversalGroup = true
                                    // Add a custom a11y action to allow closing the menu when focusing
                                    // the last menu item, since the close button comes before the first
                                    // menu item in the traversal order.
                                    if (i == items.size - 1) {
                                        customActions =
                                            listOf(
                                                CustomAccessibilityAction(
                                                    label = context.getString(R.string.close_menu),
                                                    action = {
                                                        fabMenuExpanded = false
                                                        true
                                                    },
                                                )
                                            )
                                    }
                                },
                            onClick = {
                                fabMenuExpanded = false
                                item.onClick()
                            },
                            icon = { Icon(painterResource(item.icon), contentDescription = null) },
                            text = { Text(text = stringResource(item.textResId)) },
                        )
                    }
                }
            })
        { innerPadding ->
            EmptyScreenInfo(
                sharedR.drawable.ic_fitness_center,
                R.string.empty_exercises,
                R.string.workout_empty_exercises,
                modifier = Modifier.padding(innerPadding)
            )
        }
    } else {
        // couldn't init workout, have a scaffold to show error then go back
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) {}
    }
}

data class FabItemData(
    @DrawableRes val icon: Int,
    val textResId: Int,
    val onClick: () -> Unit
)

private const val GYM_RESULT_OWNER = "workout"

private val WorkoutMessage.textRes: Int
    get() = when (this) {
        WorkoutMessage.NO_PROGRAM_TO_START -> R.string.autostart_workout_failed
        WorkoutMessage.NO_WORKOUT_TO_RESUME -> R.string.resume_workout_fail
        WorkoutMessage.INVALID_SET -> R.string.complete_set_fail
        WorkoutMessage.COMPLETE_SET_ERROR -> R.string.complete_set_generic_error
        WorkoutMessage.COMPLETE_SET_UNKNOWN_EXERCISE -> R.string.complete_set_from_watch_fail
        WorkoutMessage.ADD_SET_UNKNOWN_EXERCISE -> R.string.add_set_fail
    }
