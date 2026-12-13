package agdesigns.elevatefitness.presentation.screens.workout.components

import agdesigns.elevatefitness.R
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Timer
import kotlin.math.roundToInt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Dialog
import androidx.wear.compose.material3.CircularProgressIndicatorDefaults
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.Text
import agdesigns.elevatefitness.presentation.screens.common.rememberAccumulatedRotaryBehavior
import agdesigns.elevatefitness.presentation.screens.common.ControlButtonRow
import agdesigns.elevatefitness.presentation.screens.common.PlayerLayout
import agdesigns.elevatefitness.presentation.screens.common.OneHandedActionIndicator
import agdesigns.elevatefitness.presentation.screens.common.oneHandedAction
import agdesigns.elevatefitness.presentation.screens.common.rememberOneHandedAction
import androidx.compose.foundation.interaction.MutableInteractionSource

@Composable
fun EndWorkoutPage(
    contentPadding: PaddingValues,
    ambientMode: AmbientMode,
    workoutTime: String?,
    heartRate: Int?,
    calories: Double?,
    endWorkout: () -> Unit,
    terminate: () -> Unit
) {
    PlayerLayout(
        mediaDisplay = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (workoutTime != null) {
                    val tabularTextStyle = MaterialTheme.typography.labelSmall.copy(
                        fontFeatureSettings = "tnum"
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 4.dp)
                    ) {
                        Icon(
                            Icons.Filled.Timer,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            if (ambientMode is AmbientMode.Interactive)
                                workoutTime // this is "mm:ss"
                            else
                                "${workoutTime.split(":").getOrNull(0) ?: "--"}:--",
                            style = tabularTextStyle
                        )
                    }
                }

                if (heartRate != null || calories != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 4.dp)
                    ) {
                        HeartRate(
                            heartRate,
                            ambientMode
                        )
                        if (calories != null) {
                            Text(
                                "🔥 ${stringResource(R.string.kcal_value, calories.roundToInt())}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        },
        controlButtons = {
            Text(
                stringResource(R.string.end_workout),
                style = MaterialTheme.typography.numeralExtraSmall,
                color = MaterialTheme.colorScheme.primary,
                fontStyle = FontStyle.Italic,
                textAlign = TextAlign.Center,
            )
        },
        buttons = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = terminate) {
                    Icon(
                        Icons.Default.Close,
                        stringResource(R.string.close)
                    )
//                        Spacer(Modifier.width(4.dp))
//                        Text(stringResource(R.string.close))
                }
                FilledTonalIconButton(
                    shapes = IconButtonDefaults.animatedShapes(
                        shape = MaterialTheme.shapes.small,
                        pressedShape = MaterialTheme.shapes.extraLarge
                    ),
                    onClick = endWorkout,
                    modifier = Modifier
                        .height(IconButtonDefaults.DefaultButtonSize)
                        .width(IconButtonDefaults.DefaultButtonSize.times(1.5f))
                ) {
                    Row {
                        Icon(
                            Icons.Default.Done,
                            stringResource(R.string.end_workout)
                        )
                    }
                }
            }
        }
    )

}

/**
 * Asks how intense the workout was (rotary input on the outer ring) before ending it.
 * Swiping the dialog away cancels the end of the workout.
 */
@Composable
fun WorkoutIntensityDialog(
    visible: Boolean,
    ambientMode: AmbientMode,
    lastIntensity: Float?,
    onDismissRequest: () -> Unit,
    onConfirm: (Float) -> Unit,
) {
    Dialog(
        visible = visible,
        onDismissRequest = onDismissRequest,
    ) {
        // the dialog content is only composed while shown, so this restarts from 0.5 every time
        var workoutIntensity by remember { mutableFloatStateOf(0.5f) }
        val haptics = LocalHapticFeedback.current
        // Focus is handled by the hierarchical focus groups, see requestFocusOnHierarchyActive
        // below: no manual requestFocus() calls
        val focusRequester = remember { FocusRequester() }
        val confirmAction = rememberOneHandedAction()
        val confirmInteractionSource = remember { MutableInteractionSource() }
        val confirmLabel = stringResource(R.string.end_workout)
        val onConfirmClick = { onConfirm(workoutIntensity) }
        CircularProgressIndicator(
            progress = { workoutIntensity },
            startAngle = 100f,
            endAngle = 80f,
            strokeWidth = CircularProgressIndicatorDefaults.smallStrokeWidth,
            modifier = Modifier
                .requestFocusOnHierarchyActive()
                .rotaryScrollable(  // TODO: what about devices without rotary?
                    rememberAccumulatedRotaryBehavior { value ->
                        val delta = if (value > 0) 1 else -1
                        workoutIntensity += (delta * 2.5f) / 100f
                        // clip workoutIntensity to 0..1
                        if (workoutIntensity in 0f..1f) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                        workoutIntensity = workoutIntensity.coerceIn(0f, 1f)
                    },
                    focusRequester = focusRequester
                )
        )
        if (lastIntensity != null) {
            CircularProgressIndicator(
                progress = { lastIntensity },
                startAngle = 100f,
                endAngle = 80f,
                strokeWidth = CircularProgressIndicatorDefaults.smallStrokeWidth,
                colors = ProgressIndicatorDefaults.colors(
                    trackColor = Color.Transparent,
                    indicatorColor = MaterialTheme.colorScheme.secondary
                ),
                modifier = Modifier.alpha(0.5f)
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            PlayerLayout(
                mediaDisplay = {
                },
                controlButtons = {
                    Box(Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.how_intense_was_this_workout),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.align(Alignment.Center),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                },
                buttons = {
                    ControlButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 10.dp),
                        leftButton = {},
                        middleButton = {
                            IconButton(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .height(IconButtonDefaults.DefaultButtonSize * 1.2f)
                                    .width(IconButtonDefaults.DefaultButtonSize)
                                    .oneHandedAction(
                                        confirmAction,
                                        label = confirmLabel,
                                        interactionSource = confirmInteractionSource,
                                        onGesture = onConfirmClick
                                    ),
                                shapes = IconButtonDefaults.animatedShapes(),
                                colors = if (ambientMode is AmbientMode.Ambient)
                                    IconButtonDefaults.outlinedIconButtonColors()
                                else
                                    IconButtonDefaults.iconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                                    ),
                                interactionSource = confirmInteractionSource,
                                onClick = onConfirmClick,
                            ) {
                                OneHandedActionIndicator(confirmAction) {
                                    Icon(Icons.Default.Done, confirmLabel)
                                }
                            }
                        },
                        rightButton = {}
                    )
                }
            )
        }
    }
}

@Composable
fun HeartRate(
    heartRate: Int?,
    ambientMode: AmbientMode,
    recovered: Boolean = false,
) {
    if (heartRate == null) {
        return
    }
    val animation = rememberInfiniteTransition()
    val size by animation.animateFloat(
        initialValue = 12.dp.value,
        targetValue = 16.dp.value,
        animationSpec = infiniteRepeatable(
            tween(1000),
            RepeatMode.Reverse
        )
    )
    Column (
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(16.dp)
            ) {
                Icon(
                    Icons.Filled.Favorite,
                    contentDescription = null,
                    modifier = Modifier.size(if (ambientMode is AmbientMode.Interactive) size.dp else 12.dp),
                    tint = MaterialTheme.colorScheme.error
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                stringResource(
                    R.string.bpm_value,
                    if (ambientMode is AmbientMode.Interactive) heartRate.toString() else "--"
                ),
                style = MaterialTheme.typography.labelSmall,
                color = if (recovered) MaterialTheme.colorScheme.tertiary else Color.Unspecified
            )
        }
        if (recovered) {
            Text(
                stringResource(R.string.bpm_recovered),
                style = MaterialTheme.typography.labelSmall,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
    }
}