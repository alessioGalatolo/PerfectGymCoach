package agdesigns.elevatefitness.ui.screens.workout.components

import agdesigns.elevatefitness.ui.common.LabelTooltip
import androidx.compose.ui.res.painterResource
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import agdesigns.elevatefitness.ui.screens.workout.WorkoutState
import agdesigns.elevatefitness.ui.screens.workout.CurrentExerciseState
import androidx.compose.foundation.background
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import agdesigns.elevatefitness.shared.Equipment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow

@Composable
fun WorkoutBottomBar(
    workoutState: WorkoutState,
    currentExerciseState: CurrentExerciseState,
    contentPadding: PaddingValues,
    containerColor: Color,
    hideMainAction: Boolean,
    startWorkout: () -> Unit,
    completeWorkout: () -> Unit,
    completeSet: () -> Unit,
    startExerciseTimer: () -> Unit,
    stopExerciseTimer: () -> Unit,
    resetExerciseTimer: () -> Unit,
    addSet: () -> Unit,
    goToNextExercise: () -> Unit,
    updateReps: (String) -> Unit,
    updateWeight: (String) -> Unit,
    autoStepWeight: (String, Equipment, Boolean) -> Unit
) {
    val isDurationBased = currentExerciseState.currentExercise?.overriddenDurationBased == true
    val isPreparing = currentExerciseState.exercisePrepSecs != null
    val timerStarted = currentExerciseState.exerciseTimerSecs != null
    val timerRunning = (currentExerciseState.exerciseTimerSecs ?: 0L) > 0L
    val stopwatchActive = currentExerciseState.exerciseStopwatchSecs != null
    Column(
        Modifier
            .background(containerColor)
            .padding(contentPadding)
    ) {
        if (!workoutState.workoutStarted) {
            if (!hideMainAction) {
                // workout has not started
                Button(
                    onClick = startWorkout,
                    Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.start_workout))
                }
            }
        } else if (currentExerciseState.currentExercise == null) {
            // workout has started and it is on the end page
            if (!hideMainAction) {
                Button(
                    onClick = completeWorkout,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.complete_workout))
                }
            }
        } else if (currentExerciseState.setsDone >= currentExerciseState.currentExercise.reps.size) {
            // workout started and the user has done all the sets in the page
            OutlinedButton(
                onClick = addSet,
                Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.add_set))
            }
            if (!hideMainAction) {
                Button(
                    onClick = goToNextExercise,
                    Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.next_exercise))
                }
            }

        } else {
            // normal case
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                TextFieldWithButtons(
                    if (isDurationBased)
                        stringResource(R.string.exercise_hold)
                    else
                        stringResource(R.string.reps),
                    hapticsEnabled = true,
                    text = { currentExerciseState.repsBottomBar },
                    onNewText = { new -> updateReps(new) },
                    onIncrement = { updateReps(((currentExerciseState.repsBottomBar.toIntOrNull() ?: 0) + 1).toString()) },
                    onDecrement = { updateReps(((currentExerciseState.repsBottomBar.toIntOrNull() ?: 0) - 1).toString()) },
                    contentDescription =
                        if (isDurationBased)
                            stringResource(R.string.exercise_hold)
                        else
                            stringResource(R.string.reps),
                    textIsValid = { currentExerciseState.repsIsValid }
                )
                Spacer(Modifier.width(8.dp))
                TextFieldWithButtons(
                    stringResource(R.string.weight),
                    hapticsEnabled = true,
                    text = { currentExerciseState.weightBottomBar },
                    onNewText = { new -> updateWeight(new) },
                    onIncrement = { autoStepWeight(
                        currentExerciseState.weightBottomBar,
                        currentExerciseState.currentExercise.equipment,
                        false
                    )},
                    onDecrement = { autoStepWeight(
                        currentExerciseState.weightBottomBar,
                        currentExerciseState.currentExercise.equipment,
                        true
                    )},
                    contentDescription = stringResource(R.string.weight),
                    textIsValid = { currentExerciseState.weightIsValid }
                )
            }

            // control exercise timer (for e.g., plank)
            if (isDurationBased) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.exercise_timer),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    LabelTooltip(stringResource(R.string.start_exercise_timer)) {
                        IconButton(
                            onClick = startExerciseTimer,
                            enabled = !isPreparing && !timerStarted
                        ) {
                            Icon(
                                painterResource(sharedR.drawable.ic_play_arrow_filled),
                                stringResource(R.string.start_exercise_timer)
                            )
                        }
                    }
                    LabelTooltip(stringResource(R.string.stop_exercise_timer)) {
                        IconButton(
                            onClick = stopExerciseTimer,
                            enabled = timerRunning || stopwatchActive
                        ) {
                            Icon(
                                painterResource(sharedR.drawable.ic_stop_filled),
                                stringResource(R.string.stop_exercise_timer)
                            )
                        }
                    }
                    LabelTooltip(stringResource(R.string.reset_exercise_timer)) {
                        IconButton(
                            onClick = resetExerciseTimer,
                            enabled = isPreparing || timerStarted || stopwatchActive
                        ) {
                            Icon(
                                painterResource(sharedR.drawable.ic_replay),
                                stringResource(R.string.reset_exercise_timer)
                            )
                        }
                    }
                }
            }

            if (!hideMainAction) {
                Row(Modifier.fillMaxWidth()) {
                    Button(
                        enabled = currentExerciseState.repsIsValid && currentExerciseState.weightIsValid,
                        onClick = completeSet,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.complete_set))
                    }
                }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RowScope.TextFieldWithButtons(
    prompt: String,
    hapticsEnabled: Boolean = false,
    text: () -> String,
    onNewText: (String) -> Unit,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    textIsValid: (String) -> Boolean = { true },
    contentDescription: String = ""
) {
    val haptics = LocalHapticFeedback.current
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f, true)
    ) {
        IconButton(onClick = {
            if (hapticsEnabled)
                haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
            onDecrement()
        }, modifier = Modifier
            .weight(0.3f)
            .minimumInteractiveComponentSize()) {
            Icon(
                painterResource(sharedR.drawable.ic_remove),
                stringResource(
                    R.string.decrease_i, contentDescription
                ))
        }
        OutlinedTextField(
            shape = MaterialTheme.shapes.large,
            value = text(),
            onValueChange = onNewText,
            singleLine = true,
            label = { Text(prompt, overflow = TextOverflow.Ellipsis, maxLines = 1) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = !textIsValid(text()),
            modifier = Modifier
                .widthIn(1.dp, Dp.Infinity)
                .heightIn(1.dp, Dp.Infinity)
                .weight(0.5f)
        )
        IconButton(onClick = {
            if (hapticsEnabled)
                haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
            onIncrement()
        }, modifier = Modifier
            .weight(0.3f)
            .minimumInteractiveComponentSize()) {
            Icon(painterResource(sharedR.drawable.ic_add), stringResource(R.string.increase_i, contentDescription))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TextFieldWithButtons(
    prompt: String,
    hapticsEnabled: Boolean = false,
    text: () -> String,
    onNewText: (String) -> Unit,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    textIsValid: (String) -> Boolean = { true },
    contentDescription: String = ""
) {
    val haptics = LocalHapticFeedback.current
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
    ) {
        IconButton(onClick = {
            if (hapticsEnabled)
                haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
            onDecrement()
        }, modifier = Modifier
            .weight(0.2f)
            .minimumInteractiveComponentSize()) {
            Icon(
                painterResource(sharedR.drawable.ic_remove),
                stringResource(
                    R.string.decrease_i, contentDescription
                ))
        }
        OutlinedTextField(
            shape = MaterialTheme.shapes.large,
            value = text(),
            onValueChange = onNewText,
            singleLine = true,
            label = { Text(prompt, overflow = TextOverflow.Ellipsis, maxLines = 1) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = !textIsValid(text()),
            modifier = Modifier
                .weight(0.6f)
        )
        IconButton(onClick = {
            if (hapticsEnabled)
                haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
            onIncrement()
        }, modifier = Modifier
            .weight(0.2f)
            .minimumInteractiveComponentSize()) {
            Icon(painterResource(sharedR.drawable.ic_add), stringResource(R.string.increase_i, contentDescription))
        }
    }
}