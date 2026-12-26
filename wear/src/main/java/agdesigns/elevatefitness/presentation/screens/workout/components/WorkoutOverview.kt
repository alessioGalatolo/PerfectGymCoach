package agdesigns.elevatefitness.presentation.screens.workout.components

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.presentation.screens.select_values.SelectSingleValue
import agdesigns.elevatefitness.presentation.screens.workout.LastSentSet
import agdesigns.elevatefitness.presentation.screens.workout.isValidSet
import agdesigns.elevatefitness.shared.grpc.Workout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.hierarchicalFocusGroup
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Dialog
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.foundation.AmbientMode
import agdesigns.elevatefitness.shared.R as sharedR
import kotlin.math.abs
import kotlin.math.roundToInt

/** Weight without useless decimals, e.g. 60 instead of 60.0 and 22.5 instead of 22.50. */
fun formatWeight(weight: Float): String {
    val rounded = (weight * 100).roundToInt() / 100f
    return if (abs(rounded % 1f) < 0.001f) rounded.toInt().toString()
    else rounded.toString().trimEnd('0').trimEnd('.')
}

/** "8 × 60 kg" ("8 × 60" without [showUnit]), "45s" or "8" (body weight with no added weight). */
@Composable
fun formatSet(
    reps: Int,
    weight: Float,
    isDurationBased: Boolean,
    imperialSystem: Boolean,
    showUnit: Boolean = true,
): String {
    val repsText = if (isDurationBased) "${reps}s" else reps.toString()
    if (weight == 0f) return repsText
    if (!showUnit) return "$repsText × ${formatWeight(weight)}"
    val unit = stringResource(if (imperialSystem) sharedR.string.lb else sharedR.string.kg)
    return "$repsText × ${formatWeight(weight)} $unit"
}

/**
 * Every exercise of the workout with its progress, tapping one makes it the current exercise.
 */
@Composable
fun WorkoutOverviewDialog(
    visible: Boolean,
    exercises: List<Workout.Exercise>,
    setsDone: List<Int>,
    currentExerciseIndex: Int,
    onSelectExercise: (Int) -> Unit,
    onDismissRequest: () -> Unit,
) {
    Dialog(visible = visible, onDismissRequest = onDismissRequest) {
        // item 0 is the header: start with the current exercise in the middle of the screen
        val listState = rememberScalingLazyListState(initialCenterItemIndex = currentExerciseIndex + 1)
        ScreenScaffold(scrollState = listState) { contentPadding ->
            ScalingLazyColumn(
                state = listState,
                contentPadding = contentPadding,
                modifier = Modifier.fillMaxSize(),
            ) {
                item {
                    ListHeader { Text(stringResource(R.string.workout_overview)) }
                }
                items(exercises.size) { index ->
                    val exercise = exercises[index]
                    val done = setsDone.getOrNull(index) ?: 0
                    val total = exercise.restCount
                    val completed = total in 1..done
                    val isCurrent = index == currentExerciseIndex
                    val isSuperset = exercise.supersetExercise != 0L && exercises.any {
                        it.programExerciseId == exercise.supersetExercise
                    }
                    Button(
                        onClick = { onSelectExercise(index) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = when {
                            isCurrent -> ButtonDefaults.buttonColors()
                            completed -> ButtonDefaults.outlinedButtonColors()
                            else -> ButtonDefaults.filledTonalButtonColors()
                        },
                        border = if (completed && !isCurrent)
                            ButtonDefaults.outlinedButtonBorder(true)
                        else null,
                        icon = {
                            Icon(
                                painterResource(
                                    when {
                                        completed -> sharedR.drawable.ic_check_circle_filled
                                        isSuperset -> sharedR.drawable.ic_link
                                        else -> sharedR.drawable.ic_circle_filled
                                    }
                                ),
                                // the secondary label says it
                                contentDescription = null,
                            )
                        },
                        secondaryLabel = {
                            Text(
                                when {
                                    isCurrent -> stringResource(R.string.current_exercise) + " · " +
                                            pluralStringResource(R.plurals.sets_progress, total, done, total)
                                    completed -> stringResource(R.string.exercise_completed)
                                    else -> pluralStringResource(R.plurals.sets_progress, total, done, total)
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        label = {
                            Text(exercise.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        },
                    )
                }
            }
        }
    }
}

/**
 * Reps then weight of the last set completed from the watch, with the same controls used to
 * complete a set. Swiping it away discards the changes.
 */
@Composable
fun EditLastSetDialog(
    visible: Boolean,
    lastSet: LastSentSet?,
    weightIncrement: Float,
    imperialSystem: Boolean,
    ambientMode: AmbientMode,
    onConfirm: (reps: Int, weight: Float) -> Unit,
    onDismissRequest: () -> Unit,
) {
    Dialog(visible = visible && lastSet != null, onDismissRequest = onDismissRequest) {
        if (lastSet == null) return@Dialog
        // only composed while shown: starts from the recorded values every time
        var reps by remember { mutableIntStateOf(lastSet.reps) }
        var weight by remember { mutableFloatStateOf(lastSet.weight) }
        var page by remember { mutableIntStateOf(0) }
        val unit = stringResource(if (imperialSystem) sharedR.string.lb else sharedR.string.kg)
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                (fadeIn(animationSpec = tween(300, delayMillis = 150)) +
                        scaleIn(initialScale = 0.5f, animationSpec = tween(300, delayMillis = 150)))
                    .togetherWith(fadeOut(animationSpec = tween(150)))
            },
        ) { animatedPage ->
            // during the transition both pages are composed: only the target one may get focus
            Box(Modifier.fillMaxSize().hierarchicalFocusGroup(active = animatedPage == page)) {
                when (animatedPage) {
                    0 -> SelectSingleValue(
                        title = stringResource(if (lastSet.isDurationBased) R.string.hold else R.string.reps),
                        subtitle = stringResource(R.string.edit_last_set),
                        value = reps.toString(),
                        subValue = "",
                        nextButtonText = stringResource(R.string.complete_set_next),
                        useArrowButtons = false,
                        ambientMode = ambientMode,
                        changeValue = { reps = (reps + it).coerceAtLeast(0) },
                        gesturesEnabled = animatedPage == page,
                        nextEnabled = reps > 0,
                        onNext = { page = 1 },
                    )
                    else -> SelectSingleValue(
                        title = stringResource(R.string.weight),
                        subtitle = stringResource(R.string.edit_last_set),
                        value = "${weight.toInt()}",
                        subValue = if ("%.2f".format(weight % 1) != "0.00")
                            "%.2f".format(weight % 1).substring(1) + unit
                        else unit,
                        nextButtonText = stringResource(R.string.done_icon),
                        useArrowButtons = false,
                        ambientMode = ambientMode,
                        changeValue = { weight += weightIncrement * it },
                        // same fine step as when completing a set
                        fineGrainedChangeValue = { weight += 0.5f * it },
                        gesturesEnabled = animatedPage == page,
                        nextEnabled = isValidSet(reps, weight),
                        onNext = { onConfirm(reps, weight) },
                    )
                }
            }
        }
    }
}
