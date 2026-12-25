package agdesigns.elevatefitness.presentation.screens.workout

import agdesigns.elevatefitness.presentation.screens.workout.components.EditLastSetDialog
import agdesigns.elevatefitness.presentation.screens.workout.components.ExerciseHistoryPage
import agdesigns.elevatefitness.presentation.screens.workout.components.WorkoutOverviewDialog
import agdesigns.elevatefitness.presentation.screens.workout.components.WorkoutRecapScreen

import androidx.compose.ui.res.painterResource
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.BuildConfig

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.presentation.screens.common.OneHandedActionIndicator
import agdesigns.elevatefitness.presentation.screens.common.oneHandedAction
import agdesigns.elevatefitness.presentation.screens.common.rememberOneHandedAction
import agdesigns.elevatefitness.presentation.screens.workout.components.CalibrationScreen
import agdesigns.elevatefitness.presentation.screens.workout.components.EndWorkoutPage
import agdesigns.elevatefitness.presentation.screens.workout.components.WorkoutIntensityDialog
import agdesigns.elevatefitness.presentation.screens.workout.components.LoadingWorkoutScreen
import agdesigns.elevatefitness.presentation.screens.workout.components.MediaPlayingPage
import agdesigns.elevatefitness.presentation.screens.workout.components.RecoveryWarningScreen
import agdesigns.elevatefitness.presentation.screens.workout.components.RepsTempoPage
import agdesigns.elevatefitness.presentation.screens.workout.components.WorkoutPage
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.wear.compose.material3.VerticalPageIndicator
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.VerticalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ConfirmationDialogDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FailureConfirmationDialog
import androidx.wear.compose.material3.SuccessConfirmationDialog
import androidx.wear.compose.material3.HorizontalPageIndicator
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.OpenOnPhoneDialog
import androidx.wear.compose.material3.OpenOnPhoneDialogDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.confirmationDialogCurvedText
import androidx.wear.compose.material3.onehandedgesture.LocalOneHandedGestureEnabled
import androidx.wear.compose.material3.onehandedgesture.OneHandedGestureAction
import androidx.wear.compose.material3.openOnPhoneDialogCurvedText
import androidx.wear.remote.interactions.RemoteActivityHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


@Composable
fun Workout(
    onBack: () -> Unit,
    navigateToSelectValues: () -> Unit,
    terminate: () -> Unit,
    viewModel: WorkoutViewModel = hiltViewModel()
) {
    val listState = rememberScalingLazyListState()
    val exercisesState by viewModel.exercisesState.collectAsState()
    val state by viewModel.state.collectAsState()
    val mediaState by viewModel.mediaState.collectAsState()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val view = LocalView.current

    DisposableEffect(exercisesState.keepScreenOn) {
        view.keepScreenOn = exercisesState.keepScreenOn
        onDispose {
            view.keepScreenOn = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // leaving the workout (e.g., swiping back) closes the app, so that the next workout
            // starts with a new view model. No coroutine here: the scope is being cancelled too
            if (!state.settingSetValues) {
                viewModel.onEvent(WorkoutEvent.StopActivity)
                terminate()
            }
        }
    }
    var nonRetriableErrorDialogShown by rememberSaveable { mutableStateOf(false) }
    var retriableErrorDialogShown by rememberSaveable { mutableStateOf(false) }
    var overviewShown by rememberSaveable { mutableStateOf(false) }
    var editLastSetShown by rememberSaveable { mutableStateOf(false) }
    var lastSetEditedShown by remember { mutableStateOf(false) }

    val confirmLabel = stringResource(R.string.gesture_confirm)
    val closeLabel = stringResource(R.string.close)
    val curvedTextStyle = ConfirmationDialogDefaults.curvedTextStyle
    val text = stringResource(R.string.non_retriable_error_with_phone)
    val lastSetUpdatedText = stringResource(R.string.last_set_updated)
    SuccessConfirmationDialog(
        visible = lastSetEditedShown,
        onDismissRequest = { lastSetEditedShown = false },
        curvedText = { confirmationDialogCurvedText(
            text = lastSetUpdatedText,
            style = curvedTextStyle
        )},
    )
    FailureConfirmationDialog(
        visible = nonRetriableErrorDialogShown,
        onDismissRequest = { nonRetriableErrorDialogShown = false },
        curvedText = { confirmationDialogCurvedText(
            text = text,
            style = curvedTextStyle
        )},
    )
    AlertDialog(
        visible = retriableErrorDialogShown,
        onDismissRequest = { retriableErrorDialogShown = false },
        icon = {
            ConfirmationDialogDefaults.ConnectionFailureIcon()
        },
        title = { Text(stringResource(R.string.retriable_error_title)) },
        text = { Text(stringResource(R.string.retriable_error_info)) },
        edgeButton = {
            val onRetry = {
                viewModel.onEvent(WorkoutEvent.RetrySendSetCompleted)
                retriableErrorDialogShown = false
            }
            val retryAction = rememberOneHandedAction()
            val dismissAction = rememberOneHandedAction(OneHandedGestureAction.Dismiss)
            val retryLabel = stringResource(R.string.retriable_error_retry)
            AlertDialogDefaults.EdgeButton(
                onClick = onRetry,
                modifier = Modifier
                    .oneHandedAction(retryAction, label = retryLabel, onGesture = onRetry)
                    .oneHandedAction(dismissAction, label = closeLabel) {
                        retriableErrorDialogShown = false
                    },
                content = {
                    OneHandedActionIndicator(retryAction) {
                        Text(retryLabel)
                    }
                }
            )
        },
    )
    AlertDialog(
        visible = state.showOtherAppExerciseDialog,
        onDismissRequest = { viewModel.onEvent(WorkoutEvent.DismissOtherAppDialog) },
        title = { Text(stringResource(R.string.other_app_exercise_title)) },
        text = { Text(stringResource(R.string.other_app_exercise_info)) },
        confirmButton = {
            val confirmAction = rememberOneHandedAction()
            AlertDialogDefaults.ConfirmButton(
                onClick = { viewModel.onEvent(WorkoutEvent.ConfirmKillOtherApp) },
                modifier = Modifier.oneHandedAction(confirmAction, label = confirmLabel) {
                    viewModel.onEvent(WorkoutEvent.ConfirmKillOtherApp)
                },
            ) {
                Icon(
                    painterResource(sharedR.drawable.ic_check),
                    stringResource(R.string.other_app_exercise_confirm)
                )
            }
        },
        dismissButton = {
            val dismissAction = rememberOneHandedAction(OneHandedGestureAction.Dismiss)
            AlertDialogDefaults.DismissButton(
                onClick = { viewModel.onEvent(WorkoutEvent.DismissOtherAppDialog) },
                modifier = Modifier.oneHandedAction(dismissAction, label = closeLabel) {
                    viewModel.onEvent(WorkoutEvent.DismissOtherAppDialog)
                },
            ) {
                Icon(
                    painterResource(sharedR.drawable.ic_close),
                    stringResource(R.string.close)
                )
            }
        }
    )

    // listen for VM effects
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is WorkoutEffect.RetriableError -> {
                    retriableErrorDialogShown = true
                }
                is WorkoutEffect.NonRetriableError -> {
                    nonRetriableErrorDialogShown = true
                }
                is WorkoutEffect.NavigateToSelectValues -> {
                    navigateToSelectValues()
                }
                is WorkoutEffect.HeartRateRecovered -> {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                }
                is WorkoutEffect.LastSetEdited -> {
                    lastSetEditedShown = true
                }
            }
        }
    }
    val recap = state.recap
    LaunchedEffect(exercisesState.activeWorkout, recap == null) {
        // ending the workout from the watch stops it on the phone too: keep showing the recap
        if (!exercisesState.activeWorkout && recap == null) {
            terminate()
        }
    }
    if (recap != null) {
        var recapOpenOnPhone by remember { mutableStateOf(false) }
        val openOnPhoneText = OpenOnPhoneDialogDefaults.text
        val openOnPhoneStyle = OpenOnPhoneDialogDefaults.curvedTextStyle
        // the dialog sits on top of the recap: its gestures must not scroll or close it
        CompositionLocalProvider(LocalOneHandedGestureEnabled provides !recapOpenOnPhone) {
        WorkoutRecapScreen(
            recap = recap,
            ambientMode = LocalAmbientModeManager.current?.currentAmbientMode ?: AmbientMode.Interactive,
            onViewOnPhone = {
                val openAppIntent = Intent(Intent.ACTION_VIEW).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    data = "${BuildConfig.PHONE_SCHEME}://bringtoforeground".toUri()
                }
                RemoteActivityHelper(context).startRemoteActivity(openAppIntent)
                recapOpenOnPhone = true
            },
            onDone = terminate,
        )
        }
        OpenOnPhoneDialog(
            visible = recapOpenOnPhone,
            onDismissRequest = { recapOpenOnPhone = false },
            curvedText = {
                openOnPhoneDialogCurvedText(text = openOnPhoneText, style = openOnPhoneStyle)
            }
        )
        return
    }
    val showCalibrationOverlay = state.needsCalibration || state.calibrationInProgress || state.calibrationComplete
    val recovery = state.recovery
    val showRecoveryWarning = recovery?.showWarning == true && recovery.target != null
    if (exercisesState.exercises.isNotEmpty()) {
        LaunchedEffect(Unit) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        val mainPagerState = rememberPagerState(initialPage = 1) { 3 }
        // vertical pages: set tracking (if enabled) above the workout, exercise history below
        val trackingEnabled = exercisesState.tempoRomTrackingEnabled
        val workoutVerticalPage = if (trackingEnabled) 1 else 0
        val setTrackingPagerState = key(trackingEnabled) {
            rememberPagerState(initialPage = workoutVerticalPage) { workoutVerticalPage + 2 }
        }

        // hint at user that we have a set tracking page, but only once
        var hasHintedAtSetTrackingPager by rememberSaveable {
            mutableStateOf(false)
        }
        val isInRest = state.ongoingRestSecs?.let { it > 0L } ?: false
        LaunchedEffect(isInRest, hasHintedAtSetTrackingPager) {
            if (!hasHintedAtSetTrackingPager && trackingEnabled) {
                if (isInRest) {
                    delay(2000)
                    setTrackingPagerState.animateScrollToPage(0, 0.5f)
                    setTrackingPagerState.animateScrollToPage(workoutVerticalPage)
                    hasHintedAtSetTrackingPager = true
                }
            }
        }
        val ambientModeManager = LocalAmbientModeManager.current
        val ambientMode = ambientModeManager?.currentAmbientMode ?: AmbientMode.Interactive
        var showIntensityDialog by rememberSaveable { mutableStateOf(false) }
        WorkoutIntensityDialog(
            visible = showIntensityDialog,
            ambientMode = ambientMode,
            lastIntensity = exercisesState.lastIntensity,
            onDismissRequest = { showIntensityDialog = false },
            onConfirm = { intensity ->
                showIntensityDialog = false
                // the recap replaces the workout pages
                viewModel.onEvent(WorkoutEvent.EndWorkout(workoutIntensity = intensity))
            }
        )
        WorkoutOverviewDialog(
            visible = overviewShown,
            exercises = exercisesState.exercises,
            setsDone = exercisesState.exercisesSetsDone,
            currentExerciseIndex = state.currentExerciseIndex,
            onSelectExercise = { index ->
                overviewShown = false
                viewModel.onEvent(WorkoutEvent.GoToExercise(index))
            },
            onDismissRequest = { overviewShown = false },
        )
        val lastSentSet = state.lastSentSet
        EditLastSetDialog(
            visible = editLastSetShown,
            lastSet = lastSentSet,
            weightIncrement = lastSentSet?.let { viewModel.weightIncrement(it.exerciseIndex) } ?: 1f,
            imperialSystem = exercisesState.imperialSystem,
            ambientMode = ambientMode,
            onConfirm = { reps, weight ->
                editLastSetShown = false
                viewModel.onEvent(WorkoutEvent.EditLastSet(reps, weight))
            },
            onDismissRequest = { editLastSetShown = false },
        )
        // the rest is over or another set was completed: nothing to edit anymore
        LaunchedEffect(isInRest, lastSentSet?.confirmed) {
            if (!isInRest || lastSentSet?.confirmed != true) editLastSetShown = false
        }

        val hint = state.inRestHints.firstOrNull()

        AlertDialog(
            visible = state.showHintDialog && hint != null,
            onDismissRequest = {
                viewModel.onEvent(WorkoutEvent.DismissHint)
            },
            icon = {

            },
            title = {
                if (hint != null) {
                    Text(stringResource(hint.titleResId))
                }
            },
            text = {
                if (hint != null) {
                    Text(
                        if (hint.descPluralsResId != null)
                            pluralStringResource(
                                hint.descPluralsResId,
                                hint.descVarArgs.first() as Int,
                                *hint.descVarArgs.toTypedArray()
                            )
                        else
                            stringResource(hint.descResId, *hint.descVarArgs.toTypedArray())
                    )
                }
            },
            edgeButton = {
                val onDismissHint = { viewModel.onEvent(WorkoutEvent.DismissHint) }
                val doneAction = rememberOneHandedAction()
                val dismissAction = rememberOneHandedAction(OneHandedGestureAction.Dismiss)
                val doneLabel = stringResource(R.string.done_icon)
                EdgeButton(
                    colors = if (ambientMode is AmbientMode.Interactive)
                        ButtonDefaults.buttonColors()
                    else
                        ButtonDefaults.outlinedButtonColors(),
                    onClick = onDismissHint,
                    modifier = Modifier
                        .oneHandedAction(doneAction, label = doneLabel, onGesture = onDismissHint)
                        .oneHandedAction(dismissAction, label = doneLabel, onGesture = onDismissHint),
                    buttonSize = EdgeButtonSize.Medium,
                    border = if (ambientMode is AmbientMode.Interactive)
                        null
                    else
                        ButtonDefaults.outlinedButtonBorder(true)
                ) {
                    OneHandedActionIndicator(doneAction) {
                        Icon(
                            painterResource(sharedR.drawable.ic_check),
                            contentDescription = doneLabel
                        )
                    }
                }

            }
        )
        // dialogs and the recovery/calibration overlays take the one-handed gestures,
        // the workout pages below them must not react to the same gesture
        val pagesCoveredByDialog = nonRetriableErrorDialogShown || retriableErrorDialogShown ||
                state.showOtherAppExerciseDialog || (state.showHintDialog && hint != null) ||
                showIntensityDialog || showCalibrationOverlay || showRecoveryWarning ||
                overviewShown || editLastSetShown || lastSetEditedShown
        CompositionLocalProvider(LocalOneHandedGestureEnabled provides !pagesCoveredByDialog) {
        ScreenScaffold(
            modifier = Modifier.background(Color.Transparent),
            scrollState = listState,
            timeText = {
                if (mainPagerState.currentPage != 0) {
                    TimeText()
                }
            },
        ) { contentPadding ->
            HorizontalPagerScaffold(
                pagerState = mainPagerState,
                pageIndicator = { HorizontalPageIndicator(pagerState = mainPagerState) },
            ) {
                HorizontalPager(
                    mainPagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    when (page) {
                        0 -> EndWorkoutPage(
                            contentPadding,
                            ambientMode = ambientMode,
                            workoutTime = state.workoutTime,
                            heartRate = state.currentHeartRate,
                            calories = state.totalCalories,
                            endWorkout = { showIntensityDialog = true },
                            terminate = {
                                scope.launch {
                                    viewModel.onEvent(WorkoutEvent.StopActivity)
                                    delay(500L)
                                    terminate()
                                }
                            }
                        )

                        1 -> Box(Modifier.fillMaxSize()) {
                        VerticalPager(
                            state = setTrackingPagerState,
                        ) { verticalPage ->
                            when {
                                verticalPage > workoutVerticalPage -> ExerciseHistoryPage(
                                    exercise = state.currentExercise,
                                    history = exercisesState.exerciseHistory
                                        .getOrNull(state.currentExerciseIndex),
                                    setsDone = exercisesState.exercisesSetsDone
                                        .getOrNull(state.currentExerciseIndex) ?: 0,
                                    imperialSystem = exercisesState.imperialSystem,
                                    ambientMode = ambientMode,
                                )

                                verticalPage < workoutVerticalPage -> RepsTempoPage(
                                    state,
                                    setTrackingPagerState,
                                    setResult = state.lastSetResult,
                                    imperialSystem = exercisesState.imperialSystem
                                )

                                else -> WorkoutPage(
                                    contentPadding,
                                    workoutState = state,
                                    exercisesState = exercisesState,
                                    listState = listState,
                                    ambientMode = ambientMode,
                                    acceptModification = {
                                        viewModel.onEvent(WorkoutEvent.AcceptModification(it))
                                    },
                                    dismissModification = {
                                        viewModel.onEvent(WorkoutEvent.DismissModification(it))
                                    },
                                    resetRest = {
                                        viewModel.onEvent(WorkoutEvent.ResetRest)
                                    },
                                    startRest = {
                                        viewModel.onEvent(WorkoutEvent.StartRest)
                                    },
                                    startExerciseTimer = {
                                        viewModel.onEvent(WorkoutEvent.StartExerciseTimer)
                                    },
                                    stopExerciseTimer = {
                                        viewModel.onEvent(WorkoutEvent.StopExerciseTimer)
                                    },
                                    onNextExercise = {
                                        viewModel.onEvent(WorkoutEvent.NextExercise)
                                    },
                                    onPreviousExercise = {
                                        viewModel.onEvent(WorkoutEvent.PreviousExercise)
                                    },
                                    onDismissHint = {
                                        viewModel.onEvent(WorkoutEvent.DismissHint)
                                    },
                                    onAddSet = {
                                        viewModel.onEvent(WorkoutEvent.AddSetToCurrentExercise)
                                    },
                                    onExtendRest = {
                                        viewModel.onEvent(WorkoutEvent.ExtendRest())
                                    },
                                    onOpenOverview = { overviewShown = true },
                                    onEditLastSet = { editLastSetShown = true },
                                )
                            }
                        }
                        if (ambientMode is AmbientMode.Interactive) {
                            VerticalPageIndicator(
                                pagerState = setTrackingPagerState,
                                modifier = Modifier.align(Alignment.CenterEnd)
                            )
                        }
                        }

                        2 -> MediaPlayingPage(
                            mediaState,
                            ambientMode = ambientMode,
                            onPlayPause = {
                                viewModel.onEvent(WorkoutEvent.PlayPauseMedia)
                            }, onNext = {
                                viewModel.onEvent(WorkoutEvent.NextMedia)
                            }, onPrevious = {
                                viewModel.onEvent(WorkoutEvent.PreviousMedia)
                            }, raiseVolume = {
                                viewModel.onEvent(WorkoutEvent.RaiseVolume)
                            }, lowerVolume = {
                                viewModel.onEvent(WorkoutEvent.LowerVolume)
                            }
                        )
                    }
                }
            }
        }
        }
    } else {
        LoadingWorkoutScreen(
            onBack
        )
    }
    if (recovery?.showWarning == true && recovery.target != null && exercisesState.exercises.isNotEmpty()) {
        RecoveryWarningScreen(
            heartRate = state.currentHeartRate,
            targetHeartRate = recovery.target,
            recoveryProgress = recovery.progress ?: 0f,
            ambientMode = LocalAmbientModeManager.current?.currentAmbientMode ?: AmbientMode.Interactive,
            onDismiss = { viewModel.onEvent(WorkoutEvent.DismissRecoveryWarning) },
        )
    }
    if (showCalibrationOverlay) {
        CalibrationScreen(
            isCalibrating = state.calibrationInProgress,
            progress = state.calibrationProgress,
            isComplete = state.calibrationComplete,
            onStart = { viewModel.onEvent(WorkoutEvent.StartCalibration) },
            onDismiss = { viewModel.onEvent(WorkoutEvent.DismissCalibration) },
        )
    }
}